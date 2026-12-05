"""Test the new recorder patch with an executable fixture and strict upstream anchors."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
from apply_fluidgram import patch_round_camera_extras

FIXTURE = """class InstantCameraView2 {
    private void configurePreview() {
        textureView.setOnTouchListener(this::handleZoomTouch);
    }
    private void start() {
        session = new RoundVideoSession.Builder(getContext(), textureView)
                .setFrameRate(SharedSettings.roundVideoFrameRate.get())
                .setListener(sessionListener).build();
    }
    private void switchCamera() {
        if (session == null || cameraFlipInProgress) return;
        if (session.setCameraFacing(facing)) {
            switchCameraDrawable.start();
        }
    }
    private void animateFlip() {
        cameraFlipAnimator.setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT);
    }
}
"""


class RoundVideoPatchTests(unittest.TestCase):
    def test_patch_uses_session_fps_and_retains_original_camera_flow(self):
        patched = patch_round_camera_extras(FIXTURE, Path("InstantCameraView2.java"))
        self.assertIn("FluidLabsActivity.preferSmoothRoundVideo(getContext())", patched)
        self.assertIn("RoundVideoSession.FrameRate.FPS_60 : RoundVideoSession.FrameRate.FPS_30", patched)
        self.assertIn(".setListener(sessionListener).build()", patched)
        self.assertIn("if (session == null || cameraFlipInProgress) return;", patched)
        self.assertIn("if (session.setCameraFacing(facing))", patched)
        self.assertIn('getBoolean("camera_haptic", true)', patched)
        self.assertIn("switchCameraDrawable.start();", patched)
        self.assertIn("switchCameraButton.performClick();", patched)
        self.assertIn("return handleZoomTouch(view, event);", patched)
        self.assertNotIn("new Camera2Session", patched)

    def test_changed_anchor_fails_instead_of_silently_disabling_settings(self):
        with self.assertRaises(RuntimeError):
            patch_round_camera_extras(
                FIXTURE.replace(".setFrameRate(", ".renamedRate("), Path("InstantCameraView2.java")
            )
