"""Regression checks exercised by the existing unittest CI."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
REFRESH = (ROOT / "android/FluidRefresh.java").read_text(encoding="utf-8")
LABS = (ROOT / "android/FluidLabsActivity.java").read_text(encoding="utf-8")
PATCH = (ROOT / "scripts/apply_fluidgram.py").read_text(encoding="utf-8")


class RefreshInteractionTests(unittest.TestCase):
    def test_auto_and_legacy_migration(self):
        self.assertIn('getBoolean("ltpo_standard_120_v1", false)', REFRESH)
        self.assertIn('putInt("refresh_mode", 0)', REFRESH)
        self.assertIn("if (mode < 0 || mode > 4)", REFRESH)
        self.assertIn("FluidOplusRate.confirmRelease(c.getPackageName())", REFRESH)
        self.assertNotIn("FluidOplusRate.request(", REFRESH)
        self.assertNotIn("FluidOplusRate.bridge144(", REFRESH)
        self.assertIn("ColorOS · Автоматически", LABS)

    def test_touch_and_scroll_use_same_foreground_hint(self):
        self.assertIn("FluidRefresh.onInteraction(this);", PATCH)
        self.assertIn("FluidRefresh.onInteraction(this);", LABS)
        self.assertIn("scrollListener = () -> onInteraction(a);", REFRESH)
        self.assertIn("adaptiveHz = Math.min(120f, maxSupportedHz(a));", REFRESH)
        self.assertIn("adaptiveOwner != a || !adaptiveDecor.isAttachedToWindow()", REFRESH)
        self.assertIn("|| !a.hasWindowFocus()", REFRESH)

    def test_return_to_auto_after_idle_and_pause(self):
        self.assertIn("IDLE_DELAY_MS = 1200L", REFRESH)
        self.assertIn("IDLE_DELAY_MS - (SystemClock.uptimeMillis() - lastInteractionHintMs)", REFRESH)
        self.assertIn("adaptiveHintActive = false;\n            releaseRefreshHint(a);", REFRESH)
        self.assertIn("if (adaptiveOwner == a) stopAdaptive();", REFRESH)
        self.assertIn("FluidRefresh.pause(this);", PATCH)
        self.assertIn("lp.preferredDisplayModeId = 0;", REFRESH)
        self.assertIn("lp.preferredRefreshRate = 0f;", REFRESH)

    def test_explicit_idle_probe_has_two_callbacks_and_stable_copy(self):
        self.assertIn("FluidRefresh.startIdleProbe(this);", LABS)
        self.assertIn("postDelayed(idleProbeThree, 3000)", REFRESH)
        self.assertIn("postDelayed(idleProbeSix, 6000)", REFRESH)
        self.assertIn("if (idleProbeOwner == a) cancelIdleProbes();", REFRESH)
        self.assertIn("final String snapshot = FluidRefresh.idleReport();", LABS)
        self.assertIn('.setMessage(snapshot)', LABS)
        self.assertIn('"FluidGram LTPO idle report", snapshot', LABS)
        self.assertIn("idle 1Hz not guaranteed", REFRESH)

    def test_notification_settings_preserve_telegram_push(self):
        self.assertIn("ACTION_APP_NOTIFICATION_SETTINGS", LABS)
        self.assertIn("areNotificationsEnabled()", LABS)
        self.assertIn("ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS", LABS)
        self.assertNotIn("FirebaseMessagingService", LABS)

    def test_push_snapshot_reports_local_registration_without_secrets_or_retry(self):
        snapshot = LABS.split("private String notificationHealthReport()", 1)[1].split(
            "private void render()", 1
        )[0]
        self.assertIn("account.registeredForPush", snapshot)
        self.assertIn("account.isClientActivated()", snapshot)
        self.assertIn('"__NO_GOOGLE_PLAY_SERVICES__".equals(status)', snapshot)
        self.assertIn('"__FIREBASE_FAILED__".equals(status)', snapshot)
        self.assertNotIn(".append(status)", snapshot)
        self.assertNotIn("SharedConfig.pushString;", snapshot)
        self.assertNotIn("onRequestPushToken(", snapshot)
