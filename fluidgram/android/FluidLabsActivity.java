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
import android.widget.ImageView;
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
    // Cached only while visible; shared with FluidRefresh's single power receiver.
    private int cachedBatteryPercent = -1;
    private static final int SECTION_MENU = 1;
    private static final String APPEARANCE = "Оформление";
    private static final String DISPLAY = "Экран";
    private static final String PRIVACY = "Приватность";
    private static final String NOTIFICATIONS = "Уведомления";
    private static final String BATTERY = "Энергосбережение";
    private static final String ENERGY = "Измерение заряда";
    private static final String DIAGNOSTICS = "Диагностика экрана";
    private static final String[] SECTIONS = {
        APPEARANCE, DISPLAY, PRIVACY, NOTIFICATIONS, BATTERY, ENERGY, DIAGNOSTICS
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
    @Override public void onUserInteraction() {
        super.onUserInteraction();
        FluidRefresh.onInteraction(this);
    }

    @Override protected void onDestroy() {
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.didSetNewTheme);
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
        report.append("При сетевых ограничениях проверьте системный VPN или прокси Telegram.\n");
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
        final int page = color(Theme.key_windowBackgroundGray);
        final int surface = color(Theme.key_actionBarDefault);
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
        root.setPadding(dp(12), dp(10), dp(12), dp(16));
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
        toggle("Видеокружки · 60 кадров/с",
               "Запрашивает 60 FPS для следующей записи. Выключите для 30 FPS. Частота зависит от камеры и кодека.",
               "camera_round_smooth", preferSmoothRoundVideo(this));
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
        toggle("Не показывать «печатает…»", "Скрыть индикатор: набор текста.",
               "ghost_hide_typing", false);
        toggle("Не показывать «записывает голосовое…»", "Скрыть индикатор: запись голосового.",
               "ghost_hide_recording_audio", false);
        toggle("Не показывать «загружает аудио…»", "Скрыть индикатор: загрузка аудио.",
               "ghost_hide_audio_upload_indicator", false);
        toggle("Не показывать «записывает видео…»", "Скрыть индикатор: запись обычного видео.",
               "ghost_hide_recording_video", false);
        toggle("Не показывать «записывает видеокружок…»", "Скрыть индикатор: запись видеокружка.",
               "ghost_hide_recording_round", false);
        toggle("Не показывать «отправляет фото…»", "Скрыть индикатор: загрузка фото.",
               "ghost_hide_photo_upload_indicator", false);
        toggle("Не показывать «отправляет видео…»", "Скрыть индикатор: загрузка видео и видеокружков.",
               "ghost_hide_video_upload_indicator", false);
        toggle("Не показывать «отправляет файл…»", "Скрыть индикатор: загрузка документов.",
               "ghost_hide_document_upload_indicator", false);
        toggle("Не показывать «выбирает стикер…»", "Скрыть индикатор: выбор стикера.",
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
        TextView privacyNote = text("Меняются только исходящие индикаторы действий. Отправка сообщений и файлов продолжает работать. Онлайн, прочтение, секретные чаты и действия на других устройствах не скрываются.",
                13, color(Theme.key_windowBackgroundWhiteGrayText2), false);
        privacyNote.setPaddingRelative(dp(18), 0, dp(18), dp(12));
        root.addView(privacyNote);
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
        group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(Theme.createRoundRectDrawable(dp(16), color(Theme.key_windowBackgroundWhite)));
        group.setClipToOutline(true);
        root.addView(group, spacingBelow(12));
        sectionAnchors.put(title, group);
        group.addView(t);
    }

    private void addSettingsRow(View row) {
        if (group.getChildCount() > 1) {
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
        row.setMinimumHeight(dp(55));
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
        labels.addView(text(details, 14, color(Theme.key_windowBackgroundWhiteGrayText2), false));
        return labels;
    }

    private void card(String heading, String value, String description, Runnable click) {
        LinearLayout row = new LinearLayout(this);
        styleRow(row, click != null);
        if (click != null) {
            int icon = group == sectionAnchors.get(NOTIFICATIONS) ? R.drawable.settings_sounds
                    : group == sectionAnchors.get(ENERGY) ? R.drawable.settings_power : 0;
            if (icon != 0) {
                ImageView glyph = new ImageView(this);
                glyph.setImageResource(icon);
                glyph.setColorFilter(color(Theme.key_windowBackgroundWhiteGrayIcon));
                glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                LinearLayout.LayoutParams glyphParams = new LinearLayout.LayoutParams(dp(22), dp(22));
                glyphParams.setMarginEnd(dp(16));
                row.addView(glyph, glyphParams);
            }
        }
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

    public static boolean preferSmoothRoundVideo(Context context) {
        boolean previousMode = context.getSharedPreferences("fluidgram_round_camera", Context.MODE_PRIVATE)
                .getBoolean("prefer_60", true);
        return FluidRefresh.prefs(context).getBoolean("camera_round_smooth", previousMode);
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
