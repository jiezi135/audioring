# Changelog

All notable changes to this AudioRing snapshot are documented here.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.3.16] - 2026-12-05

### Added
- Public GPL-3.0 fork snapshot derived from the upstream Podium project; upstream repository and original author are retained in the README, About screen and `docs/ABOUT.md`.
- Local-first Android music player interface: wheel navigation, Cover Flow album browsing, synced lyrics, appearance themes, on-device sticker cut-out and background playback.
- Local database storage for the device library, favorites, playlists and saved queue.

### Changed
- This snapshot ships the local music source only. The YouTube Music, online catalogue, custom stream-source and sign-in features described in upstream release history are not included in this build.
- The Release APK has no `INTERNET` permission; no online catalogue search or streaming service is registered in this snapshot.
- Documentation and third-party notices were aligned with the modules actually included in the source tree.

### Notes
- Older upstream changelog entries described online source and stream-resolution features that are absent from this snapshot; they are not reproduced as current release notes.
