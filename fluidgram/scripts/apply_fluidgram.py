#!/usr/bin/env python3
"""Apply FluidGram v1.4 thermal-aware glass and refresh guard, VPN profile audit and Energy Lab overlay to pinned Telegram Android checkout."""
import argparse
import os
import re
from pathlib import Path

PACKAGE = "dev.fluidgram.oneplus15"
UPSTREAM_SHA = "7606ec2c479e52973bb7f6bee76ce30dfa925370"
ICON = """<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#0B1730" android:pathData="M0,0h108v108h-108z"/>
    <path android:fillColor="#40DCCF" android:pathData="M54,14 a40,40 0,1 0,0 80 a40,40 0,1 0,0 -80"/>
    <path android:fillColor="#122C50" android:pathData="M54,28 a26,26 0,1 0,0 52 a26,26 0,1 0,0 -52"/>
    <path android:fillColor="#BDFBF3" android:pathData="M54,42 a12,12 0,1 0,0 24 a12,12 0,1 0,0 -24"/>
    <path android:fillColor="#E7FDFB" android:pathData="M51,53h18v5h-18z"/>
</vector>
"""

THEME_CHANGES = {
    "public static final int TELEGRAM_COLOR = 0xFF229AF0;": "public static final int TELEGRAM_COLOR = 0xFF16A6A2;",
    "public static final int TELEGRAM_COLOR_TEXT = 0xFF298ACF;": "public static final int TELEGRAM_COLOR_TEXT = 0xFF087C85;",
    "defaultColors[key_actionBarDefault] = 0xffffffff;": "defaultColors[key_actionBarDefault] = 0xffF4F8FC;",
    "defaultColors[key_windowBackgroundGray] = 0xffF1F1F3;": "defaultColors[key_windowBackgroundGray] = 0xffEDF3F8;",
    "defaultColors[key_dialogSearchBackground] = 0xfff2f4f5;": "defaultColors[key_dialogSearchBackground] = 0xffF4F8FC;",
    # ColorOS 17 chat-list polish: translucent selection, calm secondary text,
    # and teal unread/folder accents; these are actual Telegram theme keys.
    "defaultColors[key_dialogSearchHint] = 0xff98a0a7;": "defaultColors[key_dialogSearchHint] = 0xff778E9C;",
    "defaultColors[key_actionBarTabUnactiveText] = 0xff777c7f;": "defaultColors[key_actionBarTabUnactiveText] = 0xff708391;",
    "defaultColors[key_actionBarTabSelector] = 0x121a1d21;": "defaultColors[key_actionBarTabSelector] = 0x1426A7A4;",
    "defaultColors[key_chats_tabUnreadActiveBackground] = 0xFF66ade1;": "defaultColors[key_chats_tabUnreadActiveBackground] = 0xff16A6A2;",
    "defaultColors[key_chats_tabUnreadUnactiveBackground] = 0xffc5c9cc;": "defaultColors[key_chats_tabUnreadUnactiveBackground] = 0xffC6D3DB;",
    "defaultColors[key_chats_unreadCounterMuted] = 0xffBEC3C7;": "defaultColors[key_chats_unreadCounterMuted] = 0xffB7C8CF;",
    "defaultColors[key_chats_message] = 0xff75787A;": "defaultColors[key_chats_message] = 0xff647C89;",
    "defaultColors[key_chats_date] = 0xff848688;": "defaultColors[key_chats_date] = 0xff718492;",
    "defaultColors[key_chats_pinnedOverlay] = 0x08000000;": "defaultColors[key_chats_pinnedOverlay] = 0x0B16A6A2;",
    "defaultColors[key_chats_tabletSelectedOverlay] = 0x0f000000;": "defaultColors[key_chats_tabletSelectedOverlay] = 0x1816A6A2;",
    "defaultColors[key_chats_actionBackground] = 0xff65a9e0;": "defaultColors[key_chats_actionBackground] = 0xff16A6A2;",
    "defaultColors[key_chats_actionPressedBackground] = 0xff569dd6;": "defaultColors[key_chats_actionPressedBackground] = 0xff0B817E;",
    "defaultColors[key_chat_outBubble] = 0xffefffde;": "defaultColors[key_chat_outBubble] = 0xffDDF7F4;",
    "defaultColors[key_chat_outBubbleSelected] = 0xffd9f7c5;": "defaultColors[key_chat_outBubbleSelected] = 0xffCAEEE9;",
    "defaultColors[key_chat_outMediaIcon] = 0xffefffde;": "defaultColors[key_chat_outMediaIcon] = 0xffDDF7F4;",
    "defaultColors[key_chat_outMediaIconSelected] = 0xffe1f8cf;": "defaultColors[key_chat_outMediaIconSelected] = 0xffCAEEE9;",
    # Keep normal AND selected chat bubbles fully opaque over wallpapers;
    # reserve translucency for the surrounding interface; legible
    # message bubbles and coordinated reply/read indicators. No frame loops.
    "defaultColors[key_chat_inBubble] = 0xffffffff;": "defaultColors[key_chat_inBubble] = 0xffF8FCFE;",
    "defaultColors[key_chat_inBubbleSelected] = 0xffecf7fd;": "defaultColors[key_chat_inBubbleSelected] = 0xffE7F3F7;",
    "defaultColors[key_chat_messagePanelBackground] = 0xffffffff;": "defaultColors[key_chat_messagePanelBackground] = 0xB8F8FCFE;",
    "defaultColors[key_chat_messagePanelHint] = 0xff858a84;": "defaultColors[key_chat_messagePanelHint] = 0xff728A97;",
    "defaultColors[key_chat_messagePanelIcons] = 0xff8e959b;": "defaultColors[key_chat_messagePanelIcons] = 0xff6C8794;",
    "defaultColors[key_chat_messagePanelCursor] = 0xff54a1db;": "defaultColors[key_chat_messagePanelCursor] = 0xff16A6A2;",
    "defaultColors[key_chat_outTimeText] = 0xff70b15c;": "defaultColors[key_chat_outTimeText] = 0xff398E88;",
    "defaultColors[key_chat_outSentCheck] = 0xff5db050;": "defaultColors[key_chat_outSentCheck] = 0xff168C86;",
    "defaultColors[key_chat_outReplyLine] = 0xff6eb969;": "defaultColors[key_chat_outReplyLine] = 0xff16A6A2;",
    "defaultColors[key_chat_inReplyLine] = 0xff599fd8;": "defaultColors[key_chat_inReplyLine] = 0xff16A6A2;",
    # ColorOS 17 attachment sheet: real Telegram AttachAlert palette. Keep
    # icons legible on solid action tiles; only the photo overlay is translucent.
    "defaultColors[key_chat_attachActiveTab] = 0xff33a7f5;": "defaultColors[key_chat_attachActiveTab] = 0xff087C85;",
    "defaultColors[key_chat_attachUnactiveTab] = 0xff92999e;": "defaultColors[key_chat_attachUnactiveTab] = 0xff6C8794;",
    "defaultColors[key_chat_attachGalleryBackground] = 0xff459df5;": "defaultColors[key_chat_attachGalleryBackground] = 0xff087C85;",
    "defaultColors[key_chat_attachAudioBackground] = 0xffeb6060;": "defaultColors[key_chat_attachAudioBackground] = 0xffA84F60;",
    "defaultColors[key_chat_attachPhotoBackground] = 0x0c000000;": "defaultColors[key_chat_attachPhotoBackground] = 0x1016A6A2;",
    "defaultColors[key_chat_attachPermissionText] = 0xff6f777a;": "defaultColors[key_chat_attachPermissionText] = 0xff486675;",
    "defaultColors[key_chat_attachEmptyImage] = 0xffcccccc;": "defaultColors[key_chat_attachEmptyImage] = 0xffC4D4DB;"
}

FLUIDGLASS_COLORS = {
    "actionBarDefault": "#ff0e1929",
    "actionBarDefaultTitle": "#fff0faff",
    "actionBarDefaultSubtitle": "#ff9fb2c6",
    "actionBarDefaultIcon": "#ffe1f4ff",
    "actionBarDefaultSubmenuBackground": "#ff17263a",
    "windowBackgroundWhite": "#ff101c2b",
    "windowBackgroundGray": "#ff0a1422",
    "windowBackgroundWhiteBlackText": "#fff0f6ff",
    "windowBackgroundWhiteGrayText": "#ffa5b8c8",
    "windowBackgroundWhiteBlueText": "#ff4de6d4",
    "windowBackgroundWhiteBlueButton": "#ff35d9cc",
    "dialogBackground": "#ff172538",
    "dialogSearchBackground": "#ff1c3043",
    "chats_name": "#fff0faff",
    "chats_message": "#ffa2b4c8",
    "chats_date": "#ffB5C7D7",
    "chats_unreadCounter": "#ff2ccfc0",
    "chats_unreadCounterMuted": "#ff45566c",
    "chats_menuBackground": "#ff102034",
    "chats_actionBackground": "#ff2cdac7",
    # Dark Blue preset: chat-list folders, search, archive and selection.
    # All values are static; no blur or frame callbacks are added to dialogs.
    "actionBarTabActiveText": "#ff62f3dc",
    "actionBarTabUnactiveText": "#ff9aafbf",
    "actionBarTabLine": "#ff2ccfc0",
    "chats_tabUnreadActiveBackground": "#ff2ccfc0",
    "chats_tabUnreadUnactiveBackground": "#ff465d6c",
    "chats_pinnedOverlay": "#1b2cdac7",
    "chats_tabletSelectedOverlay": "#302cdac7",
    "chats_archiveBackground": "#ff1f857f",
    "chats_actionPressedBackground": "#ff1c8f87",
    "chats_date_bold": "#ffa3b8c8",
    "chats_messageArchived": "#ff8da3b7",
    "dialogSearchHint": "#ffC0D4E1",
    "chat_inBubble": "#ff1b2c40",
    "chat_outBubble": "#ff1c4951",
    "chat_inBubbleSelected": "#ff2b4059",
    "chat_outBubbleSelected": "#ff255966",
    "chat_messageTextIn": "#fff3f8ff",
    "chat_messageTextOut": "#fff3f8ff",
    "chat_messagePanelBackground": "#ff101e30",
    "chat_outTimeText": "#ffc3d6e2",
    "chat_outSentCheck": "#ff62f3dc",
    "chat_wallpaper": "#ff0b1524",
    # Semi-opaque chat composer with high-contrast static controls.
    "chat_messagePanelBackground": "#F2142537",
    "chat_messagePanelHint": "#ff9DB0BF",
    "chat_messagePanelIcons": "#ff9DB7C5",
    "chat_messagePanelCursor": "#ff62F3DC",
    "chat_messagePanelSend": "#ff62F3DC",
    "chat_inBubbleSelected": "#ff30465D",
    "chat_outReplyLine": "#ff62F3DC",
    "chat_inReplyLine": "#ff56C6CE",
    "chat_outTimeText": "#ffB3D6D4",
    "chat_outSentCheck": "#ff62F3DC",
    # Dark Blue preset: same attachment-sheet surfaces as light mode.
    "chat_attachActiveTab": "#ff62F3DC",
    "chat_attachUnactiveTab": "#ffCADAE4",
    "chat_attachGalleryBackground": "#ff1F807D",
    "chat_attachAudioBackground": "#ffA85F71",
    "chat_attachPhotoBackground": "#1816A6A2",
    "chat_attachCheckBoxBackground": "#ff2CCFC0",
    "chat_attachPermissionText": "#ffB4C5D2",
    "chat_attachEmptyImage": "#ff6F8799",
    # ColorOS 17: subtle translucent surfaces for chat and folders, no runtime blur.
    "chat_inBubble": "#FF273447",
    "chat_outBubble": "#FF295358",
    # ColorOS 17: keep the composer frosted but readable over bright wallpapers.
    "chat_messagePanelBackground": "#C0212C3A",
    "actionBarTabSelector": "#282CDAC7"
}


def patch_round_camera_extras(s, camera):
    """Use the new session's frame-rate API; keep its Camera2 lifecycle intact."""
    s = replace_exact(s,
        "                .setFrameRate(SharedSettings.roundVideoFrameRate.get())",
        """                .setFrameRate(org.telegram.ui.FluidLabsActivity.preferSmoothRoundVideo(getContext())
                        ? RoundVideoSession.FrameRate.FPS_60 : RoundVideoSession.FrameRate.FPS_30)""", camera)
    s = replace_exact(s, "        if (session.setCameraFacing(facing)) {",
        """        if (session.setCameraFacing(facing)) {
            if (getContext().getSharedPreferences("fluidgram_labs", Context.MODE_PRIVATE)
                    .getBoolean("camera_haptic", true)) {
                switchCameraButton.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
            }""", camera)
    s = replace_exact(s,
        "        cameraFlipAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);",
        "        cameraFlipAnimator.setInterpolator(new android.view.animation.PathInterpolator(0.20f, 0f, 0.15f, 1.0f));", camera)
    return replace_exact(s, "        textureView.setOnTouchListener(this::handleZoomTouch);",
        """        android.view.GestureDetector fluidCameraGestures = new android.view.GestureDetector(
                context, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDoubleTap(MotionEvent event) {
                switchCameraButton.performClick();
                return true;
            }
        });
        fluidCameraGestures.setIsLongpressEnabled(false);
        textureView.setOnTouchListener((view, event) -> {
            if (stateInfo != null && stateInfo.getState() == RoundVideoSession.State.RECORDING) {
                fluidCameraGestures.onTouchEvent(event);
            }
            return handleZoomTouch(view, event);
        });""", camera)

def replace_exact(source, old, new, path):
    n = source.count(old)
    if n != 1:
        raise RuntimeError(f"{path}: expected one anchor, found {n}: {old[:65]!r}")
    return source.replace(old, new, 1)

def rewrite(path, fn):
    if not path.is_file():
        raise RuntimeError(f"Missing upstream source: {path}")
    before = path.read_text(encoding="utf8")
    after = fn(before)
    if before == after:
        raise RuntimeError(f"Unchanged source: {path}")
    path.write_text(after, encoding="utf8")
    print(f"Patched {path}")

def apply(root, api_id, api_hash):
    if not re.fullmatch(r"[0-9]{4,12}", api_id):
        raise ValueError("Missing or invalid FLUIDGRAM_API_ID")
    if not re.fullmatch(r"[0-9a-fA-F]{32}", api_hash):
        raise ValueError("Missing or invalid FLUIDGRAM_API_HASH")
    props = root / "gradle.properties"
    def patch_properties(s):
        s = replace_exact(s, "APP_PACKAGE=org.telegram.messenger", "APP_PACKAGE=" + PACKAGE, props)
        return replace_exact(s, "APP_VERSION_CODE=7407", "APP_VERSION_CODE=7408", props)
    rewrite(props, patch_properties)

    buildvars = root / "TMessagesProj/src/main/java/org/telegram/messenger/BuildVars.java"
    def patch_vars(s):
        s = re.sub(r"public static int APP_ID = \d+;", f"public static int APP_ID = {api_id};", s, count=1)
        s = re.sub(r'public static String APP_HASH = "[0-9a-fA-F]+";',
                   f'public static String APP_HASH = "{api_hash}";', s, count=1)
        s = replace_exact(s, "public static boolean SUPPORTS_PASSKEYS = true;",
                          "public static boolean SUPPORTS_PASSKEYS = false;", buildvars)
        return replace_exact(s, "public static boolean CHECK_UPDATES = true;",
                             "public static boolean CHECK_UPDATES = false;", buildvars)
    rewrite(buildvars, patch_vars)

    camera = root / "TMessagesProj/src/main/java/org/telegram/ui/Components/InstantCameraView2.java"
    rewrite(camera, lambda source: patch_round_camera_extras(source, camera))
    palette = root / "TMessagesProj/src/main/java/org/telegram/ui/ActionBar/ThemeColors.java"
    def patch_palette(s):
        for before, after in THEME_CHANGES.items():
            s = replace_exact(s, before, after, palette)
        return s
    rewrite(palette, patch_palette)

    # Intercept actual Telegram theme colors for message bubble drawables.
    # Preserve every other key and all network/message code untouched.
    theme_file = root / "TMessagesProj/src/main/java/org/telegram/ui/ActionBar/Theme.java"
    def patch_bubble_glass(s):
        original = "    public static int getColor(int key, boolean[] isDefault, boolean ignoreAnimation) {"
        replacement = """    public static int getColor(int key, boolean[] isDefault, boolean ignoreAnimation) {
        return org.telegram.ui.FluidGlass.chatBubbleColor(
                org.telegram.messenger.ApplicationLoader.applicationContext, key,
                fluidGramBaseColor(key, isDefault, ignoreAnimation));
    }

    private static int fluidGramBaseColor(int key, boolean[] isDefault, boolean ignoreAnimation) {"""
        return replace_exact(s, original, replacement, theme_file)
    rewrite(theme_file, patch_bubble_glass)

    # Repaint Telegram's shipped dark theme, preserving a fully defined
    # contrast-safe palette instead of trying to darken light defaults.
    dark_asset = root / "TMessagesProj/src/main/assets/darkblue.attheme"
    def patch_dark_asset(s):
        for key, color in FLUIDGLASS_COLORS.items():
            pattern = r"(?m)^" + re.escape(key) + r"=.*$"
            s, count = re.subn(pattern, key + "=" + color, s)
            if count == 0:
                # Upstream dark asset inherits some colors from defaults.
                # Add an explicit entry instead of rejecting the theme.
                s += "\n" + key + "=" + color + "\n"
            elif count != 1:
                raise RuntimeError(f"Dark theme key {key}: {count} matches")
        return s
    rewrite(dark_asset, patch_dark_asset)
    # Startup safety in v0.3.1: do NOT replace Telegram's built-in theme
    # identifiers or write theme preferences during ApplicationLoader startup.
    # The recolored "Dark Blue" preset is user-selectable under Appearance.
    # This avoids startup regressions from the aggressive v0.3 migration.


    labs_dir = Path(__file__).resolve().parents[1] / "android"
    for name in ("FluidRefresh.java", "FluidOplusRate.java", "FluidLabsActivity.java", "FluidGlass.java", "FluidEnergy.java", "FluidNewsActivity.java"):
        original = labs_dir / name
        if not original.is_file():
            raise RuntimeError(f"FluidGram Labs source missing: {original}")
        dest = root / "TMessagesProj/src/main/java/org/telegram/ui" / name
        if dest.exists():
            raise RuntimeError(f"FluidGram Labs already installed: {dest}")
        dest.write_text(original.read_text(encoding="utf8"), encoding="utf8")

    settings = root / "TMessagesProj/src/main/java/org/telegram/ui/SettingsActivity.java"
    def patch_settings(src):
        needle = "        items.add(SettingCell.Factory.of(9, IconBackgroundColors.ORANGE_DEEP.top"
        if src.count(needle) != 1:
            raise RuntimeError("Settings menu anchor changed")
        line = """        items.add(SettingCell.Factory.of(27, 0xFF4DDFCE, 0xFF176487,
                R.drawable.settings_chat, "FluidGram",
                "Оформление, приватность и уведомления"));
        items.add(SettingCell.Factory.of(71_025, IconBackgroundColors.BLUE.top, IconBackgroundColors.BLUE.bottom,
                R.drawable.settings_data, "Новости", "Публикации из твоих каналов"));
"""
        src = src.replace(needle, line + needle, 1)
        click = """            case 71_025:
                presentFragment(new FluidNewsActivity(getCurrentAccount()));
                break;
            case 27:
                if (getParentActivity() != null) {
                    getParentActivity().startActivity(new Intent(getParentActivity(), FluidLabsActivity.class));
                }
                break;
"""
        return replace_exact(src, "            case 11:", click + "            case 11:", settings)
    rewrite(settings, patch_settings)

    dialogs = root / "TMessagesProj/src/main/java/org/telegram/ui/DialogsActivity.java"
    def patch_dialogs(src):
        anchor = "        menu.setTranslationX(-dp(5));"
        addition = """
        if (hasMainTabs && folderId == 0 && !onlySelect && communityId == 0) {
            menu.addItem(FluidNewsActivity.CHATS_MENU_ID, R.drawable.msg_channel)
                    .setContentDescription("Новости");
        }"""
        src = replace_exact(src, anchor, anchor + addition, dialogs)
        anchor = "            public void onItemClick(int id) {"
        return replace_exact(src, anchor, anchor + """
                if (id == FluidNewsActivity.CHATS_MENU_ID) {
                    presentFragment(new FluidNewsActivity(getCurrentAccount()));
                    return;
                }""", dialogs)
    rewrite(dialogs, patch_dialogs)

    launcher = root / "TMessagesProj/src/main/java/org/telegram/ui/LaunchActivity.java"
    def patch_launcher(src):
        src = replace_exact(src,
            """    protected void onResume() {
        super.onResume();
        WidgetMedia.onAppPaused(false);
        isResumed = true;""",
            """    protected void onResume() {
        super.onResume();
        FluidRefresh.resume(this);
        WidgetMedia.onAppPaused(false);
        isResumed = true;""", launcher)
        src = replace_exact(src,
            """    protected void onPause() {
        super.onPause();
        isResumed = false;""",
            """    protected void onPause() {
        FluidRefresh.pause(this);
        super.onPause();
        isResumed = false;""", launcher)
        # Upstream Telegram already implements onUserInteraction(). Amend it instead
        # of inserting another override (which breaks javac).
        return replace_exact(src,
            """    public void onUserInteraction() {
        super.onUserInteraction();
        voipLaunchedInBackground = false;""",
            """    public void onUserInteraction() {
        super.onUserInteraction();
        FluidRefresh.onInteraction(this);
        voipLaunchedInBackground = false;""", launcher)
    rewrite(launcher, patch_launcher)

    privacy_source = labs_dir / "FluidPrivacy.java"
    privacy_dest = root / "TMessagesProj/src/main/java/org/telegram/tgnet/FluidPrivacy.java"
    if not privacy_source.is_file() or privacy_dest.exists():
        raise RuntimeError("FluidPrivacy source missing or destination already exists")
    privacy_dest.write_text(privacy_source.read_text(encoding="utf8"), encoding="utf8")

    # Intercept only opted-in activity RPCs (typing, recording, photo/video-upload indicators),
    # never actual file uploads, read receipts, online state or secret-chat traffic. This is the final Java RPC dispatch
    # before serialization, so all call sites share the same opt-in policy.
    connections = root / "TMessagesProj/src/main/java/org/telegram/tgnet/ConnectionsManager.java"
    rewrite(connections, lambda src: replace_exact(src,
        """    private void sendRequestInternal(TLObject object, RequestDelegate onComplete, RequestDelegateTimestamp onCompleteTimestamp, QuickAckDelegate onQuickAck, WriteToSocketDelegate onWriteToSocket, int flags, int datacenterId, int connectionType, boolean immediate, int requestToken) {
        if (BuildVars.LOGS_ENABLED) {""",
        """    private void sendRequestInternal(TLObject object, RequestDelegate onComplete, RequestDelegateTimestamp onCompleteTimestamp, QuickAckDelegate onQuickAck, WriteToSocketDelegate onWriteToSocket, int flags, int datacenterId, int connectionType, boolean immediate, int requestToken) {
        if (FluidPrivacy.shouldSuppressTyping(object)
                || FluidPrivacy.shouldSuppressRecordingAudio(object)
                || FluidPrivacy.shouldSuppressRecordingVideo(object)
                || FluidPrivacy.shouldSuppressRecordingRound(object)
                || FluidPrivacy.shouldSuppressPhotoUploadIndicator(object)
                || FluidPrivacy.shouldSuppressVideoUploadIndicator(object)
                || FluidPrivacy.shouldSuppressAudioUploadIndicator(object)
                || FluidPrivacy.shouldSuppressDocumentUploadIndicator(object)
                || FluidPrivacy.shouldSuppressChoosingSticker(object)) {
            // No native_sendRequest: this activity event never reaches Telegram.
            // Return a local success so activity throttles can clear normally.
            Utilities.stageQueue.postRunnable(() -> {
                if (onComplete != null) onComplete.run(new TLRPC.TL_boolTrue(), null);
                else if (onCompleteTimestamp != null)
                    onCompleteTimestamp.run(new TLRPC.TL_boolTrue(), null, 0L);
            });
            return;
        }
        if (BuildVars.LOGS_ENABLED) {""", connections))

    # The custom Labs screen is not exported outside FluidGram.
    manifest = root / "TMessagesProj/config/release/AndroidManifest_standalone.xml"
    rewrite(manifest, lambda src: replace_exact(
        src, 'tools:replace="android:supportsRtl">',
        '''tools:replace="android:supportsRtl">
        <activity android:name="org.telegram.ui.FluidLabsActivity"
                  android:exported="false"
                  android:theme="@style/Theme.TMessages.Start"
                  android:label="FluidGram Labs" />''', manifest))

    # Firebase Google Services must run on the application module only.
    # Its Android library module retains the upstream namespace, not our app ID.
    library_gradle = root / "TMessagesProj/build.gradle"
    def patch_library_gradle(s):
        s = replace_exact(s, "apply plugin: 'com.google.gms.google-services'",
            "// FluidGram: google-services plugin is applied by AppStandalone only",
            library_gradle)
        return replace_exact(s, "        minSdk 23\n", "        minSdk 24\n", library_gradle)
    rewrite(library_gradle, patch_library_gradle)
    app_gradle = root / "TMessagesProj_AppStandalone/build.gradle"
    rewrite(app_gradle, lambda s: replace_exact(
        s, "        minSdk 23\n", "        minSdk 24\n", app_gradle))

    strings = root / "TMessagesProj/src/main/res/values/strings.xml"
    def patch_strings(s):
        s = replace_exact(s, '<string name="AppName">Telegram</string>',
                          '<string name="AppName">FluidGram (unofficial)</string>', strings)
        return replace_exact(s, '<string name="AppNameBeta">Telegram Beta</string>',
                             '<string name="AppNameBeta">FluidGram Beta</string>', strings)
    rewrite(strings, patch_strings)

    manifest = root / "TMessagesProj/config/release/AndroidManifest_standalone.xml"
    rewrite(manifest, lambda s: replace_exact(
        s, 'android:icon="@mipmap/ic_launcher_sa"\n        android:roundIcon="@mipmap/ic_launcher_sa"',
        'android:icon="@drawable/fluidgram_icon"\n        android:roundIcon="@drawable/fluidgram_icon"', manifest))
    icon = root / "TMessagesProj/src/main/res/drawable/fluidgram_icon.xml"
    if icon.exists(): raise RuntimeError("FluidGram icon already exists")
    icon.write_text(ICON, encoding="utf8")

    styles = root / "TMessagesProj/src/main/res/values/styles.xml"
    def patch_styles(s):
        start_tag = '<style name="Theme.TMessages.Start" parent="Theme.AppCompat.Light">'
        head, rest = s.split(start_tag, 1)
        section, tail = rest.split("</style>", 1)
        section = replace_exact(section, '<item name="android:windowBackground">@android:color/white</item>',
                                '<item name="android:windowBackground">#0B1524</item>', styles)
        return head + start_tag + section + "</style>" + tail
    rewrite(styles, patch_styles)
    print("FluidGram settings and local news feed applied. Install package: " + PACKAGE + ".web")

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--telegram", required=True, type=Path)
    args = parser.parse_args()
    apply(args.telegram, os.environ.get("FLUIDGRAM_API_ID", ""), os.environ.get("FLUIDGRAM_API_HASH", ""))
