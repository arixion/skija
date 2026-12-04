# Skui — working notes for Claude

Skui is a Swing-like desktop UI toolkit for Java 25, drawn with Skija (Skia), with its own native Wayland
windowing through the Foreign Function & Memory API (no AWT, no JNI). Active branch: **`devel`**.
Roadmap: `docs/ROADMAP.md`.

## Build and test
- JDK 25 (Gradle toolchain). Build scripts are **Gradle Groovy DSL** (`*.gradle`; the convention plugin is in
  `build-logic/src/main/groovy`). Never convert to Kotlin DSL.
- `./gradlew -q test`, or one module: `./gradlew -q :skui-widgets:test`.
- Demo: `./gradlew :skui-demo:run`.
- Tests run on the headless platform (`skui-platform-headless`); widget tests use `Harness` in
  `skui-widgets/src/test`.
- Linux needs the GL/EGL runtime libraries for libskija (see `.github/workflows`).

## Modules
| Module | What |
|---|---|
| `skui-platform-api` | Platform SPI: windows, events, hit-testing, clipboard, cursors |
| `skui-platform-wayland` / `-linux` | Native Wayland windowing via FFM |
| `skui-platform-headless` | In-memory platform for tests and snapshots |
| `skui-render` | `Graphics` over Skija, `Fonts` (UI, mono, monochrome emoji fallbacks) |
| `skui-core` | Components, containers, layouts, events, `Theme`/`Metrics`, frame/title bar, popups, icons |
| `skui-widgets` | Controls, menus, `ListView`, `Tree`, `Toast`, `OptionPane`, `markdown/` (`MarkdownView`, `BoxDrawing`), `selection/` (`SelectionArea`), `code/Syntax` (syntax highlighting) |
| `skui-demo` | Gallery app |

## Design rules (decided; don't change without being asked)
- **Own window frame always**, with native window-manager behaviour (move, snap, resize, double-click to
  maximise, window menu) through the hit-test SPI. **The title bar is the window background colour**: no separate
  fill and no divider line.
- **Compact:** base font 14px (`Metrics.FONT_SIZE`), controls about 28px, title bar 32px, default UI scale
  **1.1** (`Metrics.DEFAULT_UI_SCALE`, override with `-Dskui.scale`).
- **Colours:**
  - dark window `#121212`, dark popups `#070707` (darker than the window);
  - light window `#FFFFFF`, light popups `#F4F4F6`.
  - All colours come from `dev.skui.core.theme.Theme` tokens and are never hard-coded in widgets. The theme
    follows the system appearance (light/dark, accent, contrast) live.
- **Popups and menus:** no border stroke, shadow only.
- **Menu bar:** it lives in the title bar (`Frame.setMenuBar`) and collapses into a hamburger when the window is
  narrow. App buttons go after it via `getTitleBar().addLeading(...)`.
- **Syntax colours:** GitHub's light/dark code palette (`Syntax.color`). Code with no language stays plain, so
  ASCII and box diagrams keep their look.

## Working style
- **Build only what is asked.**
  - No extra widgets, menu items, options or info lines that weren't requested.
  - Don't pitch extras in replies.
  - Keep reports short: what changed, and how it was checked.
- **Commit or push only when asked.** End commit messages with the `Co-Authored-By` trailer the session gives.
- Verify UI changes with tests on the headless platform, and look at rendered snapshots where an app provides them.
- **Tests:** keep them inside temp folders; never point destructive operations at real user folders.
- **Pure Java:** no Python or other runtimes for toolkit features.
