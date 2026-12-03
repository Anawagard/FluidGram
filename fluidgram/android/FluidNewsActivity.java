package org.telegram.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.ContextThemeWrapper;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.R;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.Set;

/** A client-side, read-only feed of channels the current Telegram account has joined. */
public final class FluidNewsActivity extends BaseFragment {
    static final int CHATS_MENU_ID = 71_025;
    private static final int MANAGE = 1;
    private static final int CHANNEL_LIMIT = 12;
    private static final int POSTS_PER_CHANNEL = 10;
    private static final String SELECTION = "fluidgram_news_channels_v1";
    private final ArrayList<Post> posts = new ArrayList<>();
    private final ArrayList<TLRPC.Chat> queue = new ArrayList<>();
    private final Set<String> loadedKeys = new HashSet<>();
    private final DateFormat dates = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
    private FeedAdapter adapter;
    private TextView status;
    private TextView refresh;
    private int requestId;
    private int generation;
    private int nextChannel;
    private int failed;
    private boolean loading;
    private boolean started;

    FluidNewsActivity(int account) {
        super();
        setCurrentAccount(account);
    }

    @Override public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle("Новости");
        actionBar.setAllowOverlayTitle(true);
        actionBar.createMenu().addItem(MANAGE, "Каналы");
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
                else if (id == MANAGE) pickChannels();
            }
        });

        LinearLayout screen = new LinearLayout(context);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundWhite));
        header.setPaddingRelative(dp(18), dp(10), dp(18), dp(4));
        status = label(context, 14, Theme.key_windowBackgroundWhiteGrayText2);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        header.addView(status, new LinearLayout.LayoutParams(-1, -2));
        refresh = label(context, 15, Theme.key_windowBackgroundWhiteBlueText);
        refresh.setText("Обновить ленту");
        refresh.setMinHeight(dp(48));
        refresh.setGravity(android.view.Gravity.CENTER_VERTICAL);
        refresh.setBackground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
        refresh.setFocusable(true);
        refresh.setOnClickListener(v -> load());
        header.addView(refresh, new LinearLayout.LayoutParams(-1, -2));
        screen.addView(header, new LinearLayout.LayoutParams(-1, -2));

        RecyclerView list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setClipToPadding(false);
        list.setPadding(dp(12), dp(8), dp(12), dp(12));
        adapter = new FeedAdapter();
        list.setAdapter(adapter);
        screen.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        fragmentView = screen;
        renderStatus();
        return screen;
    }

    @Override public void onResume() {
        super.onResume();
        if (status != null && !started) {
            started = true;
            load();
        } else if (adapter != null) {
            boolean removed = posts.removeIf(p -> !isMember(getMessagesController().getChat(p.channel)));
            if (removed) adapter.notifyDataSetChanged();
            renderStatus();
        }
    }

    @Override public void onPause() {
        super.onPause();
        if (loading) {
            cancel();
            renderStatus();
        }
    }

    @Override public void onFragmentDestroy() {
        cancel();
        posts.clear();
        super.onFragmentDestroy();
    }

    private void cancel() {
        generation++;
        if (requestId != 0) getConnectionsManager().cancelRequest(requestId, true);
        requestId = 0;
        loading = false;
    }

    private static boolean isMember(TLRPC.Chat chat) {
        return ChatObject.isChannel(chat) && chat.broadcast && !chat.megagroup
                && !chat.restricted && !ChatObject.isNotInChat(chat)
                && chat.access_hash != 0;
    }

    private ArrayList<TLRPC.Chat> subscriptions() {
        ArrayList<TLRPC.Dialog> dialogs = new ArrayList<>(getMessagesController().getAllDialogs());
        dialogs.sort(Comparator.comparingInt((TLRPC.Dialog d) -> d.last_message_date).reversed());
        ArrayList<TLRPC.Chat> found = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        for (TLRPC.Dialog dialog : dialogs) {
            if (dialog.id >= 0 || dialog instanceof TLRPC.TL_dialogFolder) continue;
            TLRPC.Chat chat = getMessagesController().getChat(-dialog.id);
            if (isMember(chat) && ids.add(chat.id)) found.add(chat);
        }
        return found;
    }

    private Set<String> savedChannels() {
        return getMessagesController().getMainSettings().getStringSet(SELECTION, null);
    }

    private void pickChannels() {
        ArrayList<TLRPC.Chat> available = subscriptions();
        if (available.isEmpty() || getParentActivity() == null) {
            if (status != null) status.setText("Нет доступных каналов из списка чатов.");
            return;
        }
        Set<String> saved = savedChannels();
        boolean[] selected = new boolean[available.size()];
        CharSequence[] names = new CharSequence[available.size()];
        for (int i = 0; i < available.size(); i++) {
            TLRPC.Chat chat = available.get(i);
            names[i] = chat.title;
            selected[i] = saved == null ? i < CHANNEL_LIMIT : saved.contains(Long.toString(chat.id));
        }
        Context context = new ContextThemeWrapper(getParentActivity(), Theme.isCurrentThemeDark()
                ? android.R.style.Theme_Material_Dialog_Alert : android.R.style.Theme_Material_Light_Dialog_Alert);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("Каналы ленты · до " + CHANNEL_LIMIT)
                .setMultiChoiceItems(names, selected, (d, n, checked) -> {
                    if (checked) {
                        int count = 0;
                        for (int i = 0; i < selected.length; ++i) {
                            if (i != n && selected[i]) count++;
                        }
                        if (count >= CHANNEL_LIMIT) {
                            selected[n] = false;
                            ((AlertDialog) d).getListView().setItemChecked(n, false);
                            Toast.makeText(context, "Сними отметку с другого канала", Toast.LENGTH_SHORT).show();
                            return;
                        }
                    }
                    selected[n] = checked;
                })
                .setPositiveButton("Готово", (d, n) -> {
                    HashSet<String> ids = new HashSet<>();
                    for (int i = 0; i < selected.length; i++) {
                        if (selected[i]) ids.add(Long.toString(available.get(i).id));
                    }
                    getMessagesController().getMainSettings().edit().putStringSet(SELECTION, ids).apply();
                    load();
                })
                .setNegativeButton("Отмена", null)
                .create();
        showDialog(dialog);
    }

    private void load() {
        if (isFinished || status == null || isPaused()) return;
        cancel();
        posts.clear();
        loadedKeys.clear();
        queue.clear();
        failed = 0;
        nextChannel = 0;
        Set<String> saved = savedChannels();
        for (TLRPC.Chat chat : subscriptions()) {
            if (saved == null || saved.contains(Long.toString(chat.id))) queue.add(chat);
            if (queue.size() == CHANNEL_LIMIT) break;
        }
        loading = !queue.isEmpty();
        adapter.notifyDataSetChanged();
        renderStatus();
        if (loading) next(generation);
    }

    private void next(int activeGeneration) {
        if (activeGeneration != generation || isFinished || isPaused()) return;
        while (nextChannel < queue.size()
                && !isMember(getMessagesController().getChat(queue.get(nextChannel).id))) {
            nextChannel++;
            failed++;
        }
        if (nextChannel >= queue.size()) {
            loading = false;
            renderStatus();
            return;
        }
        TLRPC.Chat channel = queue.get(nextChannel++);
        TLRPC.TL_messages_getHistory request = new TLRPC.TL_messages_getHistory();
        request.peer = getMessagesController().getInputPeer(-channel.id);
        request.limit = POSTS_PER_CHANNEL;
        requestId = getConnectionsManager().sendRequest(request, (response, error) -> {
            ArrayList<Post> batch = new ArrayList<>();
            boolean failedRequest = !(response instanceof TLRPC.messages_Messages) || error != null;
            boolean flood = error != null && error.text != null && error.text.startsWith("FLOOD");
            if (!failedRequest) {
                for (TLRPC.Message message : ((TLRPC.messages_Messages) response).messages) {
                    if (!(message instanceof TLRPC.TL_message) || message.id <= 0
                            || message.peer_id == null || message.peer_id.channel_id != channel.id) continue;
                    String preview = channel.noforwards || message.noforwards
                            || !message.restriction_reason.isEmpty()
                            || message.media instanceof TLRPC.TL_messageMediaPaidMedia
                            ? "Откройте публикацию в канале"
                            : TextUtils.isEmpty(message.message) ? "Публикация с вложением" : message.message;
                    if (preview.length() > 1200) {
                        int end = Character.isHighSurrogate(preview.charAt(1199)) ? 1199 : 1200;
                        preview = preview.substring(0, end) + "…";
                    }
                    batch.add(new Post(channel.id, channel.title, message.id, message.date, preview));
                }
            }
            AndroidUtilities.runOnUIThread(() -> {
                if (activeGeneration != generation || isFinished || isPaused()) return;
                requestId = 0;
                if (failedRequest || !isMember(getMessagesController().getChat(channel.id))) {
                    failed++;
                } else {
                    for (Post p : batch) {
                        if (loadedKeys.add(p.channel + ":" + p.id)) posts.add(p);
                    }
                    posts.sort(Comparator.comparingInt((Post p) -> p.date).reversed()
                            .thenComparingLong(p -> p.channel).thenComparingInt(p -> -p.id));
                    adapter.notifyDataSetChanged();
                }
                if (flood) {
                    failed += queue.size() - nextChannel;
                    nextChannel = queue.size();
                    loading = false;
                    renderStatus();
                    status.setText("Telegram ограничил частоту запросов. Обновите позже.");
                } else {
                    renderStatus();
                    next(activeGeneration);
                }
            });
        }, ConnectionsManager.RequestFlagFailOnServerErrors | ConnectionsManager.RequestFlagDoNotWaitFloodWait);
        getConnectionsManager().bindRequestToGuid(requestId, classGuid);
    }

    private void renderStatus() {
        if (status == null || refresh == null) return;
        if (loading) {
            status.setText("Загружаю публикации · " + nextChannel + " из " + queue.size());
        } else if (queue.isEmpty()) {
            status.setText("Выберите свои подписки через «Каналы». В ленте до " + CHANNEL_LIMIT + " каналов.");
        } else if (failed > 0) {
            status.setText("Не удалось загрузить часть каналов (" + failed + "). Можно повторить.");
        } else if (posts.isEmpty()) {
            status.setText("Публикаций пока нет. Нажмите «Обновить ленту».");
        } else {
            status.setText("Твои подписки · последние публикации · " + queue.size() + " каналов");
        }
        refresh.setEnabled(!loading);
        refresh.setAlpha(loading ? .55f : 1f);
    }

    private void open(Post p) {
        if (!isMember(getMessagesController().getChat(p.channel))) {
            Toast.makeText(getParentActivity(), "Канал больше не доступен в ленте", Toast.LENGTH_SHORT).show();
            return;
        }
        Bundle args = new Bundle();
        args.putLong("chat_id", p.channel);
        args.putInt("message_id", p.id);
        if (getMessagesController().checkCanOpenChat(args, this)) {
            ChatActivity chat = new ChatActivity(args);
            chat.setCurrentAccount(getCurrentAccount());
            presentFragment(chat);
        }
    }

    private TextView label(Context context, int size, int colorKey) {
        TextView view = new TextView(context);
        view.setTextSize(size);
        view.setTextColor(getThemedColor(colorKey));
        return view;
    }

    private final class FeedAdapter extends RecyclerView.Adapter<FeedHolder> {
        @Override public FeedHolder onCreateViewHolder(ViewGroup parent, int type) {
            Context context = parent.getContext();
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
            card.setBackground(Theme.createRoundRectDrawable(dp(16), getThemedColor(Theme.key_windowBackgroundWhite)));
            card.setClipToOutline(true);
            card.setForeground(Theme.createSelectorDrawable(getThemedColor(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
            card.setFocusable(true);
            RecyclerView.LayoutParams size = new RecyclerView.LayoutParams(-1, -2);
            size.bottomMargin = dp(8);
            card.setLayoutParams(size);
            TextView title = label(context, 15, Theme.key_windowBackgroundWhiteBlueText);
            title.setTypeface(AndroidUtilities.bold());
            TextView date = label(context, 12, Theme.key_windowBackgroundWhiteGrayText2);
            TextView body = label(context, 16, Theme.key_windowBackgroundWhiteBlackText);
            body.setPadding(0, dp(8), 0, 0);
            body.setMaxLines(6);
            body.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(title);
            card.addView(date);
            card.addView(body);
            FeedHolder h = new FeedHolder(card, title, date, body);
            card.setOnClickListener(v -> {
                int pos = h.getAdapterPosition();
                if (pos != RecyclerView.NO_POSITION && pos < posts.size()) open(posts.get(pos));
            });
            return h;
        }

        @Override public void onBindViewHolder(FeedHolder h, int pos) {
            Post p = posts.get(pos);
            h.title.setText(p.title);
            h.date.setText(dates.format(new Date(p.date * 1000L)));
            h.body.setText(p.text);
        }

        @Override public int getItemCount() { return posts.size(); }
    }

    private static final class FeedHolder extends RecyclerView.ViewHolder {
        final TextView title, date, body;
        FeedHolder(View view, TextView title, TextView date, TextView body) {
            super(view);
            this.title = title;
            this.date = date;
            this.body = body;
        }
    }

    private static final class Post {
        final long channel;
        final String title, text;
        final int id, date;
        Post(long channel, String title, int id, int date, String text) {
            this.channel = channel;
            this.title = title;
            this.id = id;
            this.date = date;
            this.text = text;
        }
    }

    private static int dp(float value) { return AndroidUtilities.dp(value); }
}
