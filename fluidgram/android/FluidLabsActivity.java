package org.telegram.ui;
import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.ContextThemeWrapper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.View;
import android.view.Display;
import android.widget.ScrollView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import android.view.HapticFeedbackConstants;

import androidx.core.graphics.ColorUtils;

import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.Switch;

/** FluidGram settings using the same palette and controls as Telegram. */
public final class FluidLabsActivity extends Activity implements NotificationCenter.NotificationCenterDelegate {
    private LinearLayout root;
    private LinearLayout group;
    private ScrollView labsScroll;
    private static final String STATE_LABS_SCROLL_Y = "fluidgram_labs_scroll_y";
    private final java.util.Map<String, View> sectionAnchors = new java.util.HashMap<>();
    private FluidGlass.Backdrop glassBackdrop;
    private SharedPreferences preferences;
    private static final int VPN_IMPORT_REQUEST = 17011;
    private static final int VPN_PERMISSION_REQUEST = 17012;
    // Imported profile exists in RAM only; never saved in preferences or a Bundle.
    private com.wireguard.config.Config pendingVpnConfig;
    private String vpnImportSummary = "Профиль ещё не проверен";
    private String vlessSummary = "VLESS пока не подключается: движок не установлен";
    // Cached only while visible; shared with FluidRefresh's single power receiver.
    private int cachedBatteryPercent = -1;
    private static final int SECTION_MENU = 1;
    private static final String APPEARANCE = "Оформление";
    private static final String DISPLAY = "Экран";
    private static final String PRIVACY = "Приватность";
    private static final String NOTIFICATIONS = "Уведомления";
    private static final String BATTERY = "Энергосбережение";
    private static final String ENERGY = "Измерение заряда";
    private static final String VLESS = "VLESS";
    private static final String WIREGUARD = "WireGuard";
    private static final String DIAGNOSTICS = "Диагностика экрана";
    private static final String[] SECTIONS = {
        APPEARANCE, DISPLAY, PRIVACY, NOTIFICATIONS, BATTERY, ENERGY, VLESS, WIREGUARD, DIAGNOSTICS
    };
    private static final String[] GHOST_INDICATOR_KEYS = {
        "ghost_hide_typing", "ghost_hide_recording_audio",
        "ghost_hide_audio_upload_indicator", "ghost_hide_recording_video",
        "ghost_hide_recording_round", "ghost_hide_photo_upload_indicator",
        "ghost_hide_video_upload_indicator", "ghost_hide_document_upload_indicator",
        "ghost_hide_choosing_sticker"
    };
    private static final String[] MODE_NAMES = {
        "ColorOS · Автоматически", "Adaptive+ · Высокая плавность",
        "Максимум · совместимый режим", "Умный · экономия при 20%",
        "Adaptive · прокрутка / покой"
    };
    private int dp(float n) { return (int) (n * getResources().getDisplayMetrics().density + .5f); }
    @Override public void onCreate(Bundle savedInstance) {
        super.onCreate(savedInstance);
        preferences = FluidRefresh.prefs(this);
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.didSetNewTheme);
        render();
        if (savedInstance != null) {
            restoreScrollAfterRecreation(savedInstance.getInt(STATE_LABS_SCROLL_Y, 0));
        }
    }
    @Override protected void onSaveInstanceState(Bundle outState) {
        // Keep the current Labs section visible after a rotation or Activity recreation.
        // UI-only state: never persist VPN profiles or chat data.
        outState.putInt(STATE_LABS_SCROLL_Y, labsScroll == null ? 0 : labsScroll.getScrollY());
        super.onSaveInstanceState(outState);
    }
    private void restoreScrollAfterRecreation(int savedY) {
        final ScrollView target = labsScroll;
        if (target == null || savedY <= 0) return;
        target.post(() -> {
            // Do not restore into a stale view after a theme change or Activity finish.
            if (target != labsScroll || isFinishing() || isDestroyed()) return;
            int maxY = Math.max(0, root.getHeight() - target.getHeight());
            target.scrollTo(0, Math.min(savedY, maxY));
        });
    }
    @Override protected void onResume() {
        super.onResume();
        FluidRefresh.resume(this);
        updateGlassPowerPolicy(-1);
    }
    @Override protected void onPause() {
        if (glassBackdrop != null) FluidGlass.setAmbientBlur(glassBackdrop, false);
        cachedBatteryPercent = -1;
        FluidRefresh.pause(this);
        super.onPause();
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_PERMISSION_REQUEST) {
            if (resultCode == RESULT_OK) connectApprovedVpn();
            else Toast.makeText(this, "Разрешение Android на VPN не предоставлено", Toast.LENGTH_LONG).show();
            return;
        }
        if (requestCode != VPN_IMPORT_REQUEST || resultCode != RESULT_OK
                || data == null || data.getData() == null) return;
        // User-selected URI is read once. No persistable permission or secret storage.
        try (java.io.InputStream input = getContentResolver().openInputStream(data.getData())) {
            FluidVpnTunnel.Imported imported = FluidVpnTunnel.importProfile(input, getPackageName());
            pendingVpnConfig = imported.config;
            FluidVpnProfile.Info info = imported.info;
            String coverage = info.fullTunnel ? "IPv4 и IPv6 · оба маршрута /0"
                    : info.ipv4Default ? "только IPv4 /0 · IPv6 вне полного маршрута"
                    : info.ipv6Default ? "только IPv6 /0 · IPv4 вне полного маршрута"
                    : "только выборочные маршруты";
            vpnImportSummary = "Формат проверен: " + info.peers + " peer · " + coverage
                    + (info.hasDns ? " · DNS указан" : " · DNS не указан")
                    + (info.dualStackConfigured ? " · адреса IPv4+IPv6 есть"
                       : info.fullTunnel ? " · ВНИМАНИЕ: отсутствует адрес одного из IP-семейств"
                       : " · выборочная маршрутизация")
                    + ". Это НЕ проверка подключения или защиты от утечек.";
            Toast.makeText(this, "Профиль проверен. Для подключения нужно согласие Android.", Toast.LENGTH_LONG).show();
        } catch (FluidVpnProfile.InvalidProfile invalid) {
            pendingVpnConfig = null;
            // These messages are fixed parser strings and never contain private keys.
            vpnImportSummary = "Проверка не пройдена: " + invalid.getMessage();
        } catch (Exception ignored) {
            // Never log file contents, paths, provider errors or credentials.
            pendingVpnConfig = null;
            vpnImportSummary = "Не удалось прочитать или проверить конфигурацию";
        }
        render();
    }

    private void openVpnFile() {
        if (FluidVpnTunnel.isConnected() || FluidVpnTunnel.isBusy()
                || FluidVpnTunnel.requiresCleanup()) {
            Toast.makeText(this, "Сначала отключите текущий VPN", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("*/*");
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(pick, VPN_IMPORT_REQUEST);
        } catch (android.content.ActivityNotFoundException ignored) {
            Toast.makeText(this, "Системный выбор файлов недоступен", Toast.LENGTH_LONG).show();
        }
    }

    private void requestVpnConnect() {
        if (pendingVpnConfig == null) {
            Toast.makeText(this, "Сначала импортируйте профиль WireGuard", Toast.LENGTH_LONG).show();
            return;
        }
        if (FluidVpnTunnel.isBusy() || FluidVpnTunnel.isConnected()) return;
        Intent consent;
        try {
            consent = android.net.VpnService.prepare(this);
        } catch (SecurityException ignored) {
            Toast.makeText(this, "Android запретил запуск VPN", Toast.LENGTH_LONG).show();
            return;
        }
        if (consent != null) {
            try {
                startActivityForResult(consent, VPN_PERMISSION_REQUEST);
            } catch (android.content.ActivityNotFoundException ignored) {
                Toast.makeText(this, "Системное разрешение VPN недоступно", Toast.LENGTH_LONG).show();
            }
        } else {
            connectApprovedVpn();
        }
    }

    private void connectApprovedVpn() {
        if (pendingVpnConfig == null) return;
        if (FluidVpnTunnel.connect(this, pendingVpnConfig, success -> {
            if (success) pendingVpnConfig = null; // Do not retain duplicate key references.
            if (!isFinishing() && !isDestroyed()) render();
            Toast.makeText(getApplicationContext(),
                    success ? "VPN запущен · только FluidGram" : "Не удалось запустить VPN",
                    Toast.LENGTH_LONG).show();
        })) render();
    }

    private void stopVpn() {
        if (FluidVpnTunnel.disconnect(success -> {
            if (!isFinishing() && !isDestroyed()) render();
            Toast.makeText(getApplicationContext(),
                    success ? "VPN отключён" : "Не удалось отключить VPN",
                    Toast.LENGTH_LONG).show();
        })) render();
    }

    @Override public void onUserInteraction() {
        super.onUserInteraction();
        FluidRefresh.onInteraction(this);
    }

    @Override protected void onDestroy() {
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
        pendingVpnConfig = null;
        super.onDestroy();
    }

    /** Reuse FluidRefresh's foreground power receiver instead of registering a second one. */
    void updateGlassPowerPolicy(int batteryPercent) {
        if (batteryPercent >= 0 && batteryPercent <= 100) cachedBatteryPercent = batteryPercent;
        if (glassBackdrop != null) FluidGlass.setAmbientBlur(glassBackdrop, allowGlassBlur());
    }

    // Called only when Android reports a thermal threshold transition.
    void updateGlassThermalPolicy() {
        if (glassBackdrop != null) FluidGlass.setAmbientBlur(glassBackdrop, allowGlassBlur());
    }

    private boolean allowGlassBlur() {
        android.os.PowerManager power = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        return !preferences.getBoolean("reduce_glass_transparency", false)
                && (cachedBatteryPercent >= 0 ? cachedBatteryPercent
                : FluidRefresh.batteryPercent(this)) > 20
                && (power == null || !power.isPowerSaveMode())
                && !FluidRefresh.isThermallyConstrained(this);
    }
    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.didSetNewTheme && !isFinishing() && !isDestroyed()) render();
    }

    private int color(int key) {
        return Theme.getColor(key);
    }

    private TextView text(String content, int sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(content);
        v.setTextSize(sp);
        v.setTextColor(color);
        if (bold) v.setTypeface(null, Typeface.BOLD);
        return v;
    }
    private LinearLayout.LayoutParams spacingBelow(int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(bottom);
        return p;
    }
    /**
     * On-demand Android notification health snapshot. No network calls, polling,
     * wake locks, background services, or persisted chat/notification metadata.
     * FCM delivery latency cannot be measured from these OS settings.
     */
    private String notificationHealthReport() {
        StringBuilder report = new StringBuilder();
        android.app.NotificationManager manager =
                (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            boolean allowed = checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
            report.append("Разрешение Android 13+: ")
                    .append(allowed ? "выдано" : "НЕ выдано").append("\n");
        }
        if (manager == null) {
            report.append("Служба уведомлений Android недоступна.\n");
        } else {
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                report.append("Уведомления приложения: ")
                        .append(manager.areNotificationsEnabled() ? "разрешены" : "ОТКЛЮЧЕНЫ")
                        .append("\n");
            }
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                java.util.List<android.app.NotificationChannel> channels =
                        manager.getNotificationChannels();
                int blocked = 0;
                int quiet = 0;
                for (android.app.NotificationChannel channel : channels) {
                    int importance = channel.getImportance();
                    if (importance == android.app.NotificationManager.IMPORTANCE_NONE) blocked++;
                    else if (importance <= android.app.NotificationManager.IMPORTANCE_LOW) quiet++;
                }
                report.append("Каналов: ").append(channels.size())
                        .append("; отключено: ").append(blocked)
                        .append("; с низким приоритетом: ").append(quiet).append("\n");
                report.append("Отключённые каналы могут быть намеренно заглушёнными чатами.\n");
            }
        }
        android.os.PowerManager power =
                (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        if (power != null) {
            boolean optimized = !power.isIgnoringBatteryOptimizations(getPackageName());
            boolean powerSave = power.isPowerSaveMode();
            report.append("Оптимизация батареи: ")
                    .append(optimized ? "действует" : "для приложения исключена")
                    .append("\n");
            report.append("Энергосбережение Android: ")
                    .append(powerSave ? "включено" : "выключено")
                    .append("\n");
            // Advice is conditional and read-only; never silently change OS settings.
            if (optimized || powerSave) {
                report.append("Для проверки задержек push: ");
                if (powerSave) report.append("временно отключите общее энергосбережение; ");
                if (optimized) report.append("проверьте разрешение фоновой работы FluidGram в ColorOS; ");
                report.append("затем сравните уведомления при заблокированном экране.\n");
            }
        }
        // App Standby is independent of battery optimization. Read only on demand.
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            android.app.usage.UsageStatsManager usage =
                    (android.app.usage.UsageStatsManager) getSystemService(Context.USAGE_STATS_SERVICE);
            if (usage != null) {
                try {
                    int bucket = usage.getAppStandbyBucket();
                    String standby = bucket <= android.app.usage.UsageStatsManager.STANDBY_BUCKET_ACTIVE
                            ? "активный"
                            : bucket <= android.app.usage.UsageStatsManager.STANDBY_BUCKET_WORKING_SET
                            ? "часто используемый"
                            : bucket <= android.app.usage.UsageStatsManager.STANDBY_BUCKET_FREQUENT
                            ? "периодический"
                            : bucket <= android.app.usage.UsageStatsManager.STANDBY_BUCKET_RARE
                            ? "редкий"
                            : bucket <= android.app.usage.UsageStatsManager.STANDBY_BUCKET_RESTRICTED
                            ? "ограниченный" : "неизвестный";
                    report.append("Режим ожидания приложения: ").append(standby)
                            .append(" (").append(bucket).append(")\n");
                } catch (SecurityException ignored) {
                    report.append("Режим ожидания приложения: недоступен\n");
                }
            }
        }
        // App-only WireGuard cannot route Google Play Services FCM traffic.
        // Warn without claiming that delivery is actually broken.
        if (FluidVpnTunnel.isConnected()) {
            report.append("Встроенный WireGuard: подключён, только FluidGram.\n");
            report.append("FCM обрабатывают Google Play Services вне VPN FluidGram. "
                    + "Если сеть блокирует push, сравните доставку с системным VPN.\n");
        } else {
            report.append("Встроенный WireGuard: не подключён.\n");
            report.append("Если сеть блокирует Telegram, без доступного прокси/VPN "
                    + "сообщения и уведомления могут не доставляться.\n");
        }
        report.append("\nЭто проверка настроек, НЕ тест доставки push. ")
                .append("Задержку FCM, соединения Telegram и ограничения автозапуска ColorOS ")
                .append("Android не раскрывает через эти API. Сравните получение сообщения ")
                .append("с обычным Telegram при заблокированном экране.");
        return report.toString();
    }

    private void render() {
        // Rebuilding glass surfaces must not throw the user back to the top.
        final ScrollView previousScroll = labsScroll;
        final int previousY = previousScroll == null ? 0 : previousScroll.getScrollY();
        final int surface = color(Theme.key_windowBackgroundWhite);
        final int page = color(Theme.key_windowBackgroundGray);
        updateSystemBars(surface, page);
        sectionAnchors.clear();
        glassBackdrop = null;
        group = null;

        ActionBar bar = new ActionBar(this);
        bar.setOccupyStatusBar(false);
        bar.setBackgroundColor(surface);
        int ink = color(Theme.key_windowBackgroundWhiteBlackText);
        bar.setTitleColor(ink);
        bar.setItemsColor(ink, false);
        bar.setItemsBackgroundColor(color(Theme.key_listSelector), false);
        bar.setBackButtonImage(R.drawable.ic_ab_back);
        bar.setBackButtonContentDescription("Назад");
        bar.setTitle("FluidGram");
        bar.createMenu().addItem(SECTION_MENU, R.drawable.ic_ab_other).setContentDescription("Разделы");
        bar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finish();
                else if (id == SECTION_MENU) showSections();
            }
        });

        ScrollView scroll = new ScrollView(this);
        labsScroll = scroll;
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(page);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, dp(16));
        scroll.addView(root);

        LinearLayout scene = new LinearLayout(this);
        scene.setOrientation(LinearLayout.VERTICAL);
        scene.setBackgroundColor(page);
        scene.addView(bar, new LinearLayout.LayoutParams(-1, -2));
        View barDivider = new View(this);
        barDivider.setBackgroundColor(color(Theme.key_divider));
        scene.addView(barDivider, new LinearLayout.LayoutParams(-1, 1));
        scene.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(scene);
        if (previousScroll != null) {
            scroll.post(() -> {
                // Ignore stale restoration after a second render or Activity finish.
                if (labsScroll != scroll || isFinishing() || isDestroyed()) return;
                int limit = Math.max(0, root.getHeight() - scroll.getHeight());
                scroll.scrollTo(0, Math.min(previousY, limit));
            });
        }
        section(APPEARANCE);
        toggle("Световые блики", "Добавляет отражения и подсветку в предпросмотре стекла.",
               "neon_labs", true);
        toggle("Непрозрачные карточки", "Убирает прозрачность и размытие в предпросмотре.",
               "reduce_glass_transparency", false);
        toggle("Спокойная навигация", "Переходит к разделам без анимации прокрутки.",
               "reduce_motion_labs", false);
        toggle("Стеклянные сообщения · эксперимент",
               "Дополнительно уменьшает непрозрачность входящих и исходящих пузырей в 2 раза "
               + "в реальных чатах Telegram, включая светлую и тёмную темы. "
               + "Это прозрачность без оптического преломления и без размытия фона. "
               + "Для применения полностью закройте и снова откройте FluidGram.",
               "experimental_glass_bubbles", false);
        toggle("Тактильное переключение", "Короткий виброотклик при смене камеры видеокружка.",
               "camera_haptic", true);
        addGlassPreview();

        section(DISPLAY);
        int mode = FluidRefresh.selectedMode(this);
        card("Частота обновления", MODE_NAMES[Math.max(0, Math.min(mode, MODE_NAMES.length - 1))],
            "Рекомендуется ColorOS · Автоматически: без запросов частоты от FluidGram. Дополнительные режимы ограничены 120 Гц, но могут мешать снижению LTPO в покое.", () -> {
                Context dialogContext = new ContextThemeWrapper(this, Theme.isCurrentThemeDark()
                        ? android.R.style.Theme_Material_Dialog_Alert
                        : android.R.style.Theme_Material_Light_Dialog_Alert);
                new android.app.AlertDialog.Builder(dialogContext).setTitle("Частота обновления")
                    .setSingleChoiceItems(MODE_NAMES, mode, (dlg, which) -> {
                        preferences.edit().putInt("refresh_mode", which).apply();
                        dlg.dismiss();
                        FluidRefresh.refresh(this);
                        render();
                    }).setNegativeButton("Отмена", null).show();
            });
        Display d = getWindowManager().getDefaultDisplay();
        card("Экран устройства",
             Math.round(d.getRefreshRate()) + " Гц сейчас  /  до " +
                     Math.round(FluidRefresh.maxSupportedHz(this)) + " Гц доступно",
             "Android сообщает режимы дисплея, а не реальную частоту LTPO. ColorOS Auto не гарантирует 1 Гц.", null);
        toggle("Экран · частота HUD", "Показывает частоту дисплея по событиям Android, без постоянной отрисовки. Не измеряет FPS приложения.",
               "show_vsync", false);
        toggle("Экран без сна", "Не выключать экран, пока FluidGram открыт. Может повышать расход энергии.",
               "keep_screen_on", false);
        section(PRIVACY);
        toggle("Не показывать «печатает…»",
               "Опционально блокирует исходящие Telegram messages.setTyping с действием typing "
               + "до отправки в сеть. Не скрывает прочтение, онлайн, запись, загрузку "
               + "или действия в секретных чатах. Другие устройства могут показывать статус.",
               "ghost_hide_typing", false);
        toggle("Не показывать «записывает голосовое…»",
               "Блокирует только исходящий индикатор записи аудио через messages.setTyping "
               + "с действием recordAudio. Не блокирует загрузку или отправку голосового, "
               + "не скрывает видеозапись, онлайн, прочтение и действия других клиентов. "
               + "Работу проверьте с другим аккаунтом.",
               "ghost_hide_recording_audio", false);
        toggle("Не показывать «загружает аудио…»",
               "Отдельно скрывает только исходящий индикатор загрузки аудио "
               + "(messages.setTyping: uploadAudio). Сам файл и сообщение "
               + "продолжают отправляться. Не скрывает статус онлайн, прочтение, "
               + "секретные чаты и активность других устройств. Проверьте с другим аккаунтом.",
               "ghost_hide_audio_upload_indicator", false);
        toggle("Не показывать «записывает видео…»",
               "Блокирует только исходящий индикатор записи обычного видео "
               + "(messages.setTyping: recordVideo). Не блокирует "
               + "отправку видео, загрузки, звонки, прочтение или статус онлайн. "
               + "Другие клиенты Telegram продолжат передавать свои индикаторы. "
               + "Проверьте работу с другим аккаунтом.",
               "ghost_hide_recording_video", false);
        toggle("Не показывать «записывает видеокружок…»",
               "Отдельно блокирует только исходящий индикатор записи видеокружка "
               + "(messages.setTyping: recordRound). Не блокирует запись, загрузку "
               + "или отправку кружков, уведомления и сообщения. Не скрывает "
               + "онлайн, прочтение и активность других устройств.",
               "ghost_hide_recording_round", false);
        toggle("Не показывать «отправляет фото…»",
               "Блокирует только исходящий индикатор загрузки фотографии "
               + "(messages.setTyping: uploadPhoto), но не саму загрузку, отправку "
               + "или получение фото. Не скрывает онлайн, прочтение и действия "
               + "других клиентов Telegram. Проверьте с другим аккаунтом.",
               "ghost_hide_photo_upload_indicator", false);
        toggle("Не показывать «отправляет видео…»",
               "По отдельному согласию блокирует только исходящие индикаторы "
               + "загрузки видео и видеокружков (messages.setTyping: uploadVideo / "
               + "uploadRound). Сами файлы и сообщения продолжают отправляться. "
               + "Не скрывает статус онлайн, прочтение или активность других "
               + "клиентов Telegram. Проверьте с другим аккаунтом.",
               "ghost_hide_video_upload_indicator", false);
        toggle("Не показывать «отправляет файл…»",
               "Отдельно блокирует только исходящий индикатор загрузки документа "
               + "(messages.setTyping: uploadDocument). Передача файлов и сообщений "
               + "не блокируется. Статус онлайн, прочтение, секретные чаты и "
               + "активность других устройств не скрываются. Проверьте с другим аккаунтом.",
               "ghost_hide_document_upload_indicator", false);
        toggle("Не показывать «выбирает стикер…»",
               "Отдельно блокирует только исходящий индикатор выбора стикера "
               + "(messages.setTyping: chooseSticker). Сами стикеры и сообщения "
               + "отправляются как обычно. Не скрывает онлайн, прочтение, действия "
               + "других устройств и секретных чатов. Проверьте с другим аккаунтом.",
               "ghost_hide_choosing_sticker", false);
        card("Сброс индикаторов Ghost", "Вернуть стандартное поведение Telegram",
            "Отключает только девять отдельных ограничений исходящих индикаторов "
                + "набора, записи и загрузки. Сообщения, уведомления и настройки "
                + "приватности Telegram не изменяются.",
            () -> new AlertDialog.Builder(this)
                    .setTitle("Сбросить ограничения индикаторов?")
                    .setMessage("После подтверждения FluidGram снова будет передавать "
                            + "поддерживаемые индикаторы действий Telegram обычным способом. "
                            + "Настройки других устройств не изменятся.")
                    .setPositiveButton("Сбросить", (dialog, which) -> {
                        SharedPreferences.Editor editor = preferences.edit();
                        for (String key : GHOST_INDICATOR_KEYS) editor.putBoolean(key, false);
                        editor.apply();
                        Toast.makeText(this, "Ограничения индикаторов отключены", Toast.LENGTH_SHORT).show();
                        render();
                    })
                    .setNegativeButton("Отмена", null).show());
        section(NOTIFICATIONS);
        android.app.NotificationManager notificationManager =
                (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        boolean notificationsEnabled = notificationManager != null
                && notificationManager.areNotificationsEnabled();
        android.os.PowerManager notificationPower =
                (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean batteryExempt = notificationPower != null
                && notificationPower.isIgnoringBatteryOptimizations(getPackageName());
        card("Доставка уведомлений", notificationsEnabled ? "Разрешены Android" : "Отключены Android",
            "FluidGram использует оригинальный механизм push Telegram. "
                + "Для своевременной доставки разрешите уведомления и фоновую работу "
                + "в ColorOS. Скорость зависит также от сети, FCM и серверов Telegram.",
            () -> {
                Intent intent = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                intent.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                try { startActivity(intent); }
                catch (Exception error) {
                    Toast.makeText(this, "Откройте системные настройки уведомлений FluidGram", Toast.LENGTH_LONG).show();
                }
            });
        card("Фоновая работа ColorOS", batteryExempt ? "Исключение из оптимизации включено" : "Оптимизация батареи включена",
            "Откройте настройки питания и разрешите FluidGram работу в фоне, если сообщения "
                + "приходят с задержкой. Это увеличит расход батареи. Автоматического обхода ограничений нет.",
            () -> {
                try { startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
                catch (Exception error) {
                    Toast.makeText(this, "Настройки энергосбережения недоступны", Toast.LENGTH_LONG).show();
                }
            });
        card("Проверка push · Android", "Диагностика по запросу",
            "Проверяет разрешение Android 13+, каналы уведомлений и энергосбережение. "
                + "Не отправляет тестовые сообщения и не измеряет задержку серверов Telegram.",
            () -> {
                // Copy exactly the report displayed in this dialog.
                final String reportSnapshot = notificationHealthReport();
                new AlertDialog.Builder(this)
                    .setTitle("FluidGram · диагностика уведомлений")
                    .forceVerticalButtons()
                    .setMessage(reportSnapshot)
                    .setNeutralButton("Настройки уведомлений", (dialog, which) -> {
                        Intent settings = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                        settings.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
                        try { startActivity(settings); }
                        catch (Exception ignored) {
                            Toast.makeText(this, "Откройте настройки уведомлений FluidGram вручную", Toast.LENGTH_LONG).show();
                        }
                    })
                    .setNegativeButton("Скопировать отчёт", (dialog, which) -> {
                        ClipboardManager clipboard = (ClipboardManager)
                                getSystemService(Context.CLIPBOARD_SERVICE);
                        if (clipboard == null) {
                            Toast.makeText(this, "Буфер обмена недоступен", Toast.LENGTH_SHORT).show();
                            return;
                        }
                        clipboard.setPrimaryClip(ClipData.newPlainText(
                                "FluidGram notification diagnostics", reportSnapshot));
                        Toast.makeText(this, "Отчёт уведомлений скопирован", Toast.LENGTH_SHORT).show();
                    })
                    .setPositiveButton("Закрыть", null)
                    .show();
            });
        section(BATTERY);
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean saver = pm != null && pm.isPowerSaveMode();
        int charge = cachedBatteryPercent >= 0 ? cachedBatteryPercent
                : FluidRefresh.batteryPercent(this);
        boolean hot = FluidRefresh.isThermallyConstrained(this);
        card("Энергетический профиль", charge + "% · " +
                (saver ? "энергосбережение Android" : "обычный режим")
                + (hot ? " · ТЕРМОЗАЩИТА" : ""),
            "При ≤20%, системном энергосбережении или сильном нагреве Android (severe+) отключаются запросы повышенной частоты и размытие в предпросмотре стекла. Возврат автоматический; экономия требует измерений.", null);
        section(ENERGY);
        card("Измерение заряда устройства", "Снимок по запросу",
            "Сравнивай показания до и после использования. Датчик учитывает весь телефон, а не только FluidGram. Никаких таймеров и фонового мониторинга.",
            () -> new AlertDialog.Builder(this)
                    .setTitle("Energy Lab · измерение")
                    .setMessage(FluidEnergy.report(this))
                    .setPositiveButton("Скопировать", (dialog, which) -> {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText(
                                    "FluidGram energy report", FluidEnergy.report(this)));
                            Toast.makeText(this, "Энергетический отчёт скопирован", Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton("Закрыть", null).show());
        card("Новая точка отсчёта", "Сбросить измерение",
            "Обнуляет накопленное время и изменение заряда. Не меняет системные настройки батареи.",
            () -> {
                FluidEnergy.reset(this);
                Toast.makeText(this, "Новая точка отсчёта сохранена", Toast.LENGTH_SHORT).show();
            });
        section(VLESS);
        card("Проверить VLESS-ссылку", vlessSummary,
            "Проверка формата vless://, UUID, TLS/REALITY и транспорта. " +
            "Подключение и импорт ключей пока НЕ реализованы; ссылка не сохраняется.",
            () -> {
                final android.widget.EditText field = new android.widget.EditText(this);
                field.setSingleLine(true);
                field.setHint("vless://UUID@server:443?security=reality...");
                field.setTextColor(color(Theme.key_dialogTextBlack));
                field.setHintTextColor(color(Theme.key_dialogTextHint));
                field.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                        color(Theme.key_dialogInputField)));
                LinearLayout input = new LinearLayout(this);
                input.setPaddingRelative(dp(24), dp(4), dp(24), dp(4));
                input.addView(field, new LinearLayout.LayoutParams(-1, -2));
                new AlertDialog.Builder(this).setTitle("Проверка VLESS")
                    .setView(input)
                    .setPositiveButton("Проверить", (dialog, which) -> {
                        try {
                            FluidVlessProfile.Info info = FluidVlessProfile.inspect(field.getText().toString().trim());
                            vlessSummary = "Формат: " + info.transport + " / " + info.security +
                                    ". Подключение недоступно до интеграции движка.";
                        } catch (IllegalArgumentException error) {
                            vlessSummary = error.getMessage();
                        } finally {
                            field.getText().clear();
                        }
                        render();
                    }).setNegativeButton("Отмена", null).show();
            });
        section(WIREGUARD);
        card("Состояние VPN", FluidVpnTunnel.statusLabel(),
            "Встроенный WireGuard (официальный движок). Только трафик FluidGram; другие приложения не маршрутизируются. "
            + "Состояние туннеля не доказывает доступность сервера или отсутствие утечек.", null);
        card("Импорт WireGuard .conf", vpnImportSummary,
            "Один пользовательский профиль, до 64 КиБ. Ключи хранятся только в оперативной памяти до отключения. "
            + "Никаких встроенных серверов, фоновых проверок или сохранения конфигураций.",
            this::openVpnFile);
        card("Подключить VPN", pendingVpnConfig != null ? "Профиль загружен · требуется согласие Android"
                : "Импортируйте профиль для подключения",
            "Android запросит системное разрешение на VPN. Для работы нужен ваш действующий WireGuard-сервер. "
            + "Подключение выполняется по запросу, без автозапуска.",
            this::requestVpnConnect);
        card("Отключить VPN", "Остановить активный туннель",
            "При отключении VPN-трафик FluidGram возвращается в обычную сеть. "
            + "Системная блокировка без VPN может затронуть другие приложения в режиме «только FluidGram».",
            this::stopVpn);
        card("VPN-настройки Android", "Открыть системные настройки",
            "Для управления уже установленными VPN-приложениями на телефоне.",
            () -> {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_VPN_SETTINGS));
                } catch (android.content.ActivityNotFoundException ignored) {
                    Toast.makeText(this, "Настройки VPN недоступны", Toast.LENGTH_LONG).show();
                }
            });
        section(DIAGNOSTICS);
        card("Снимок LTPO через 3 и 6 секунд", "Сохранённое измерение без касаний",
            "Снимок относится к прежнему экспериментальному режиму. Для проверки ColorOS Auto используйте системный счётчик. "
            + "Снимки сохраняются до следующего завершённого измерения. "
            + "Частоты Android могут отличаться от счётчика LTPO ColorOS.",
            () -> new AlertDialog.Builder(this)
                .setTitle("LTPO · измерение покоя")
                .setMessage(FluidRefresh.idleReport())
                .setPositiveButton("Скопировать", (dialog, which) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(
                            "FluidGram LTPO idle report", FluidRefresh.idleReport()));
                })
                .setNegativeButton("Закрыть", null).show());
        card("Скопировать режимы экрана", "Отладка 90 / 120 / 165 Гц",
            "Экспортирует только модель устройства, частоты дисплея и выбранный режим. Без переписок и ключей.",
            () -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("FluidGram display report", FluidRefresh.diagnostic(this)));
                Toast.makeText(this, "Параметры дисплея скопированы", Toast.LENGTH_SHORT).show();
            });
        TextView footer = text("165 Гц запрашиваются только среди режимов, доступных через Android. При «Автоматически» управление остаётся у ColorOS. Параметры не требуют root или скрытых разрешений.", 13, color(Theme.key_windowBackgroundWhiteGrayText2), false);
        footer.setPaddingRelative(dp(20), dp(12), dp(20), dp(8));
        root.addView(footer);
    }

    private void updateSystemBars(int surface, int page) {
        getWindow().setStatusBarColor(surface);
        getWindow().setNavigationBarColor(page);
        View decor = getWindow().getDecorView();
        int flags = decor.getSystemUiVisibility();
        flags = ColorUtils.calculateLuminance(surface) > .179
                ? flags | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                : flags & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            flags = ColorUtils.calculateLuminance(page) > .179
                    ? flags | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                    : flags & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
    }

    /** Keep quick jumps one tap away without a horizontally scrolling strip. */
    private void showSections() {
        new AlertDialog.Builder(this)
                .setTitle("Разделы FluidGram")
                .setItems(SECTIONS, (dialog, index) -> jumpToSection(SECTIONS[index]))
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void jumpToSection(String title) {
        View anchor = sectionAnchors.get(title);
        ScrollView current = labsScroll;
        if (anchor == null || current == null) return;
        current.post(() -> {
            // Ignore a queued click if render() has already replaced the layout.
            if (current != labsScroll || anchor.getParent() != root) return;
            int targetY = Math.max(0, anchor.getTop() - dp(12));
            boolean animationsAllowed = android.os.Build.VERSION.SDK_INT < 26
                    || android.animation.ValueAnimator.areAnimatorsEnabled();
            if (preferences.getBoolean("reduce_motion_labs", false) || !animationsAllowed) {
                current.scrollTo(0, targetY);
            } else {
                current.smoothScrollTo(0, targetY);
            }
        });
    }

    private void section(String title) {
        TextView t = text(title, 14, color(Theme.key_windowBackgroundWhiteBlueHeader), true);
        t.setPaddingRelative(dp(20), dp(15), dp(20), dp(9));
        if (android.os.Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true);
        root.addView(t);
        sectionAnchors.put(title, t);
        group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackgroundColor(color(Theme.key_windowBackgroundWhite));
        root.addView(group, spacingBelow(6));
    }

    private void addSettingsRow(View row) {
        if (group.getChildCount() != 0) {
            View divider = new View(this);
            divider.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            divider.setBackgroundColor(color(Theme.key_divider));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, 1);
            params.setMarginStart(dp(20));
            group.addView(divider, params);
        }
        group.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void styleRow(LinearLayout row, boolean clickable) {
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPaddingRelative(dp(20), dp(11), dp(20), dp(11));
        if (clickable) {
            row.setBackground(Theme.createSelectorDrawable(color(Theme.key_listSelector), Theme.RIPPLE_MASK_ALL));
            row.setFocusable(true);
        }
    }

    private LinearLayout rowLabels(String title, String value, String details) {
        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text(title, 16, color(Theme.key_windowBackgroundWhiteBlackText), false),
                spacingBelow(3));
        if (value != null) {
            labels.addView(text(value, 14, color(Theme.key_windowBackgroundWhiteBlueText), false),
                    spacingBelow(4));
        }
        labels.addView(text(details, 13, color(Theme.key_windowBackgroundWhiteGrayText2), false));
        return labels;
    }

    private void card(String heading, String value, String description, Runnable click) {
        LinearLayout row = new LinearLayout(this);
        styleRow(row, click != null);
        LinearLayout labels = rowLabels(heading, value, description);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        if (click != null) {
            TextView arrow = text(getResources().getConfiguration().getLayoutDirection()
                    == View.LAYOUT_DIRECTION_RTL ? "‹" : "›", 24,
                    color(Theme.key_windowBackgroundWhiteGrayIcon), false);
            arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams arrowParams = new LinearLayout.LayoutParams(-2, -2);
            arrowParams.setMarginStart(dp(16));
            row.addView(arrow, arrowParams);
            labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            row.setContentDescription(heading + "\n" + value + "\n" + description);
            row.setOnClickListener(v -> {
                row.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                click.run();
            });
        }
        addSettingsRow(row);
    }

    private void toggle(String name, String details, String key, boolean initial) {
        Switch sw = new Switch(this);
        sw.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked,
                Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        sw.setChecked(preferences.getBoolean(key, initial), false);
        sw.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        LinearLayout row = new LinearLayout(this) {
            @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                info.setClassName(android.widget.Switch.class.getName());
                info.setCheckable(true);
                info.setChecked(sw.isChecked());
            }
        };
        styleRow(row, true);
        row.setContentDescription(name + "\n" + details);
        LinearLayout labels = rowLabels(name, null, details);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(dp(37), dp(24));
        switchParams.setMarginStart(dp(16));
        row.addView(sw, switchParams);
        row.setOnClickListener(v -> {
            boolean isChecked = !sw.isChecked();
            sw.setChecked(isChecked, android.os.Build.VERSION.SDK_INT < 26
                    || android.animation.ValueAnimator.areAnimatorsEnabled());
            preferences.edit().putBoolean(key, isChecked).apply();
            row.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
            if ("neon_labs".equals(key) || "reduce_glass_transparency".equals(key)) render();
            if ("experimental_glass_bubbles".equals(key)) {
                Toast.makeText(this, "Перезапустите FluidGram для применения стекла в чатах",
                        Toast.LENGTH_LONG).show();
            }
            FluidRefresh.refresh(this);
        });
        addSettingsRow(row);
    }

    /** Glass is an opt-in visual experiment, not the skin of every settings row. */
    private void addGlassPreview() {
        FrameLayout preview = new FrameLayout(this);
        preview.setBackgroundColor(0xFF152630);
        if (!preferences.getBoolean("reduce_glass_transparency", false)) {
            glassBackdrop = new FluidGlass.Backdrop(this);
            preview.addView(glassBackdrop, new FrameLayout.LayoutParams(-1, -1));
            FluidGlass.setAmbientBlur(glassBackdrop, allowGlassBlur());
        }
        TextView sample = text("Предпросмотр стекла", 14, Color.WHITE, true);
        sample.setGravity(Gravity.CENTER_VERTICAL);
        sample.setMinHeight(dp(52));
        sample.setPaddingRelative(dp(16), dp(8), dp(16), dp(8));
        sample.setBackground(FluidGlass.surface(this, true));
        FrameLayout.LayoutParams panel = new FrameLayout.LayoutParams(-1, -2);
        panel.setMargins(dp(12), dp(12), dp(12), dp(12));
        preview.addView(sample, panel);
        LinearLayout.LayoutParams params = spacingBelow(6);
        params.setMarginStart(dp(20));
        params.setMarginEnd(dp(20));
        root.addView(preview, params);
    }
}
