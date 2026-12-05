# FluidGram — Telegram-style settings and channel feed

Unofficial Telegram Android build for OnePlus 15 / ColorOS 17. Overlay is applied to pinned Telegram Android 13.4.4 (upstream build 7407) at `7606ec2c479e52973bb7f6bee76ce30dfa925370`.

## What is implemented

- **Idle energy guard (v1.6):** adaptive-scroll listener is not registered while battery, thermal or power-saver guard blocks high refresh. Guard cache resets on foreground return. This reduces observer work but does not establish measurable battery savings.

- **Thermal guard (v1.4):** on Android 10+ severe-or-higher system thermal status releases high-refresh requests and disables the decorative Labs blur. A foreground-only `PowerManager.OnThermalStatusChangedListener` restores the selected mode when the device cools; it is unregistered on pause. No temperature polling or per-frame callbacks. This is a protective policy, not a measured battery or temperature improvement. The Android thermal service may report different thresholds across devices.

- **Glass rendering optimization (v1.1):** glass-panel gradients, reflective paths, and ambient backdrop shaders are cached until bounds/size changes instead of allocated on every draw; redundant RenderEffect updates are suppressed. No per-frame loops. Battery savings still require device measurements.
- **FluidGram settings:** Telegram-themed action bar, grouped preferences and switches, light/dark palette, and a section picker. Experimental glass is visible in the appearance preview; chat-bubble glass stays opt-in.
- **Refresh hints:** ColorOS automatic, high-refresh request, highest advertised compatible mode, smart low-battery fallback, and scroll-only adaptive. Android and ColorOS decide the actual physical refresh. Neither 1 Hz nor 165 Hz is guaranteed.
- **Power guard:** scroll hints coalesced to at most ten updates/second, released when idle or when the activity is paused. Display HUD is event-driven, not a per-frame FPS monitor.
- **Energy Lab (v1.0):** battery charge counter snapshots in microamp-hours, foreground duration, and instantaneous current if the device exposes these sensors. Sampling occurs only on foreground lifecycle transitions and user-requested reports; no polling, wake locks, or background service. Reports can be copied and the comparison baseline reset. **Battery counters measure the whole device, not isolated FluidGram consumption.** Compare under similar conditions and never infer battery savings from a single reading.
- **Camera:** round-video 30/60 FPS setting in FluidGram settings (subject to camera support), camera flip safeguards, optional haptics.
- **Privacy:** diagnostic clipboard reports contain device display/power readings, not chats, API keys or VPN secrets.

## News feed

Open «Новости» from the channel icon in Chats or from Telegram Settings.
Select up to 12 joined broadcast channels using «Каналы»; by default the app
uses up to 12 recent ones already loaded in your chat list. The feed shows
up to 10 recent posts per selected channel, newest first, and opens the
original post on tap. It uses Telegram's ordinary read-only history API;
no Premium emulation, background polling, or automatic
marking as read from the feed itself. Protected/paid media opens in Telegram
instead of exposing a preview. Normal Telegram access rules still apply.
«Для вас» uses the ordinary Telegram similar-channel recommendations for this
account and shows recent posts from up to eight suggested, public channels
that the user has not already joined (up to three posts per channel). It
keeps separate results from «Подписки» and requests recommendations only
when opened or refreshed. It does not imitate Premium's recommendations,
join channels or request the extra results that Telegram reserves for Premium.
VLESS and the experimental built-in WireGuard tunnel are removed; Telegram's
standard proxy settings and system VPN remain independent.

## Build and verification

GitHub Actions runs unit/regression checks and the pinned-upstream overlay check, then builds a signed APK when the required private build secrets are present. Artifact: `FluidGram-OnePlus15-Telegram-13.4.4`, containing APK and `FluidGram-APK-SHA256.txt`. A passing source test is not proof of device-specific refresh rate or measured power reduction.

The package is `dev.fluidgram.oneplus15.web`; base versionCode `7408` (standalone APK `74089`); minSdk 24. GPL-2.0-or-later, based on official Telegram sources.
