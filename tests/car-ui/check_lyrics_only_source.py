"""Structural regression checks for player-specific image and page entrypoints.
This is not a network/runtime test; actual UI and image-request absence need
isolated Android QA as well.
"""
from pathlib import Path

root = Path(__file__).resolve().parents[2]
base = root / "app/src/main/kotlin/com/olbyine/music"
ui = base / "ui"

def read(name):
    return (ui / name).read_text("utf-8")

app = read("OlbyineApp.kt")
sheet = read("PlayerSheet.kt")
lyric = read("LyricsUi.kt")
queue = read("QueuePanel.kt")
vm = (base / "MainViewModel.kt").read_text("utf-8")
checks = {
    "car page mapping": "VehiclePlayerPolicy.page(car, when" in app,
    "no app-level split player in car": "if (car) it.copy(splitPlayer = false)" in app,
    "car sheet consumes only lyric page": "lyricsOnly = car," in app and "if (!lyricsOnly) {" in sheet and "if (lyricsOnly) Modifier.fillMaxSize()" in sheet,
    "swipe cannot reveal car playback/artist page": "!currentGesturesEnabled() || currentLyricsOnly" in sheet,
    "car back returns to browsing": "if (car) viewModel.collapseNowPlaying() else setPage(0)" in app,
    "cover resolve is gated before coroutine composition": "val playerCoverPath = if (playerArtworkAllowed)" in app,
    "cover prewarm denied": "if (!playerArtworkAllowed || !state.settings.fullScreenCover) return@LaunchedEffect" in app,
    "motion artwork UI subscription denied": "if (playerArtworkAllowed) viewModel.motionArtwork.collectAsState().value else null" in app,
    "shared artwork absent for car": "artwork = if (playerArtworkAllowed && track != null)" in app,
    "artist page branches gated": app.count("VehiclePlayerPolicy.allowsArtistPage(car) && track != null") == 2,
    "car preview absent": "coverPreviewOpen && playerArtworkAllowed" in app,
    "mini bar has no image or placeholder": "if (showArtwork && !car)" in app and "else if (!car) Spacer(Modifier.size(MiniArtSize))" in app,
    "no car side artwork panel": "val landscape = !car && !split" in lyric,
    "no car title artwork": "if (!car) {\n                TrackArtwork(track, Modifier.size(42.dp)" in lyric,
    "car lyrics viewport avoids actual footer": "fadeBottomDp = if (controlsVisible && !split && !landscape) navBottomDp + controlsHeightDp" in lyric,
    "queue uses numeric/text leader, not cover": "if (LocalCarLayout.current) {\n            Box(Modifier.width(30.dp)" in queue,
    "no player cover fetching for palette or motion queries": vm.count("if (!VehiclePlayerPolicy.allowsArtwork(com.ttmusic.app.YinNativeBridge.carEnabled(app))) return@combine null") == 2,
    "player queue lacks car artist page action": "artist = if (car) null else" in app,
}
for label, ok in checks.items():
    assert ok, label
    print("PASS", label)
print(len(checks), "structural checks passed")
