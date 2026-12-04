# Podium — project rules for coding agents

Read `docs/README.md` first. The docs are the source of truth; update them in the same commit as behaviour changes. Record significant decisions in `docs/decision-log.md` (ADR in `docs/adr/` if major).

Snapshot scope: the published 0.3.16 build includes the local music source only. Earlier rules and docs mentioning YouTube Music, online search/streaming, custom stream sources or an in-app update checker describe upstream history and do not describe this release.

## Non-negotiables
- **Local playback is stable.** The local music implementation (MediaStore, Room, Media3 `PlaybackService`, `QueueManager`) is stable and must not be rewritten or broken by unrelated changes.
- **No online source in this snapshot.** Do not add or document YouTube Music search/streaming, custom stream sources, service sign-in or an in-app update checker as current functionality.
- **Factual licensing and integrity.** Maintain factual licensing notices and never misrepresent third-party licenses. Factual attribution for retained components and the upstream project is preserved.
- **Identity is sacred.** Matchers use EXACT equivalence only; never cross version, explicitness boundaries or environments by default. Only EXACT equivalence is persisted; a user's "not the same song" is final.
- **No secrets in code or git.** No analytics/crash SDKs.
- **Glass only via `:core:designsystem`** (`Modifier.glass` / `GlassSurface`). Never `Modifier.blur`, `RenderEffect`, `RuntimeShader`, or Backdrop imports elsewhere. Glass only on functional elements (wheel, power button, mini player, title-bar controls, menus, sheets, HUDs, focus lens) — never rows, cards, artwork, the virtual screen, or text containers.
- **No Material3 components.** Compose foundation/ui + Podium tokens only.
- **Never claim quality you can't measure.** "Lossless"/"Hi-Res" only per `docs/audio-architecture.md` §5.
- **UI never touches ExoPlayer**; everything goes through `PlaybackController`. `QueueManager` is the only queue writer.
- **Identity is source-qualified** (`TrackId = "<sourceId>|<id>"`; also `ArtistId`, `AlbumId`, `PlaylistId`, `ScopedKey`), never title+artist.
- **Domain modules stay pure Kotlin** (`core:model`, `core:common`, `player:api`, `sources:api`).
- **The device shell (D-26):** the whole UI lives inside `VirtualScreen` above the Wheel; finishes change the body and Wheel only, never the screen's colours.
- **Bone (D-29):** no glass, no gloss, no blue, no pills on the display; selection is lit (text, band, indicator), never highlighted; album art is the only colour. Lists use the paper (`FocusList` default) — don't hand-roll vertical lists.
- **Carbon (D-101):** the tonal display (`DisplayStyle.TONAL`): still no glass, but solid rounded surfaces (`tonalSurface`, `CarbonRadius`) over the playing album's atmosphere, one accent from the album (`AlbumTone`, read while drawing), neutral text, blackened-steel hardware. Branch on `colors.isTonal` / `isIndustrial`, never on the theme's name in screens. Lyrics are never restyled by it.
- **Shapes and composition (D-103):** rounded rectangles outside the instrument use `ContinuousShape` / `continuousRect` (Apple's continuous corners), never `RoundedCornerShape`; capsules stay capsules; the instrument keeps its squared corners. Now Playing is one composition on every theme: a theme changes the material, never the layout.
- **Local library scope.** The local database holds the device library, favorites, playlists and saved queue; no online source tables or cross-environment mixing are part of this snapshot.
- **Copy:** sentence case; no all-caps except the wheel's `MENU` and the boot wordmark (D-71); no middle-dot meta strings; errors explain and give a next step.

## Environment notes
- Windows 11, 7.7 GB RAM: keep Gradle heap caps; prefer a physical device over an emulator.
- Android SDK at `D:\Android`; JDK at `D:\jdk` (22) — toolchain targets JDK 21.
- Use the Bash tool with POSIX syntax or PowerShell; ffmpeg is available for generating fixture audio.

## Workflow
Plan → implement → run → test → inspect (screenshots on device) → fix → document → commit (conventional commits). Run the design review checklist in `docs/vertical-slice-plan.md` §11 after each major screen.
