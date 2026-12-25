# Bundled AMLL corresponding source

The original Olbyine Music 04cb584 entry, HTML/CSS, package locks and AMLL packages core 0.6.0 / lyric 1.1.0 / TTML 1.0.1 are retained with their licenses. Test-only fixtures containing possible real song transcripts and their snapshots are not used by or included in the product. Production build uses the pinned npm packages from the lock:

    cd third_party/olbyine-corresponding/lyrics-engine
    npm ci
    npm run build

The Vite output path is adapted to app/src/main/assets/amll in this repository. The shipped bundle was imported at the exact upstream commit; the Android app build consumes it without fetching music or lyrics. Use the pinned lock to rebuild the UI assets. No song recordings, generated audio, private service credentials or personal library files are included.
