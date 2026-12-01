# Plan: a Swing-like UI toolkit on Skija, with our own windowing

## Context
`/home/arixion/Projects/skija` is empty, so this starts from scratch. The goal is a retained-mode desktop UI toolkit in the spirit of Swing. Skia does the drawing (through the existing **Skija** library), and we **write our own windowing and input layer** instead of using AWT, GLFW or JWM. Your answers set the stack: Java 25, Gradle (Kotlin DSL), and Swing parity as the end goal.

Working name: **Skui** (package `dev.skui`). Rename it whenever you like.

Key technical decision: **all native platform access goes through the Java 25 Foreign Function & Memory API (FFM / Panama)**. There is no JNI and no C shim. Wayland, EGL, xkbcommon, Win32 and Cocoa are all C ABIs that FFM can call directly. Skija already ships its own natives, so the only native code we depend on is the system's own libraries.

Platform order: **Linux/Wayland first** (your machine runs Fedora 44 with kernel 7.3, where Wayland is the default), then X11, Windows and macOS. The toolkit core never touches platform code. It talks only to a small platform SPI, so each backend can be added later without changes to the core.

---

## Module layout (Gradle multi-project)
```
settings.gradle.kts
build-logic/                  convention plugin: Java 25 toolchain, --enable-native-access=ALL-UNNAMED
skui-platform-api/            SPI: Platform, NativeWindow, events, GpuBackend, Clipboard, Cursor, Screen
skui-platform-wayland/        FFM: libwayland-client, wayland-egl, EGL, libxkbcommon, wayland-cursor
  └─ generator/               build-time tool: Wayland protocol XML → Java FFM proxies + wl_interface structs
skui-platform-x11/            FFM: libxcb (+ xcb-xkb), EGL/GLX                        (later phase)
skui-platform-win32/          FFM: user32, gdi32, imm32, WGL or ANGLE                  (later phase)
skui-platform-macos/          FFM: objc_msgSend, Cocoa, Metal (Skija makeMetal)        (later phase)
skui-platform-headless/       offscreen raster backend used by tests and golden images
skui-render/                  Skija glue: Surface/DirectContext lifecycle, Graphics wrapper, fonts, text layout
skui-core/                    Component tree, EDT, events, focus, layout, repaint, theming (the "javax.swing" core)
skui-widgets/                 all controls
skui-demo/                    a "SwingSet"-style showcase app
```
Dependencies: `io.github.humbleui:skija-shared` and `skija-linux-x64`, plus the matching per-OS natives later. Pin a recent release. JUnit 5 for tests.

---

## Layer 1: platform SPI (`skui-platform-api`)
- `Platform`: `ServiceLoader`-discovered and picked by OS and env (`WAYLAND_DISPLAY` → wayland, else `DISPLAY` → x11). It provides `createWindow(WindowSpec)`, `screens()`, `clipboard()`, `runLoop(Runnable onWake)`, `wakeUp()`, `cursor(CursorShape)` and `now()`.
- `NativeWindow`: size, scale factor, title, decorations mode, min/max, fullscreen, show/hide, `requestFrame()`, `setCursor`, IME cursor rect, and `surfaceTarget()` for the render layer.
- Event records (sealed interface `PlatformEvent`): Mouse move/button/scroll (with precise and discrete deltas), Key (keycode, keysym, modifiers, repeat), TextInput (committed text), ImePreedit, Focus, Resize, ScaleChanged, CloseRequested, FrameReady, DnD.
- `GpuBackend` enum (GL, METAL, D3D, RASTER). The window exposes what it can do, and `skui-render` picks a backend.

## Layer 2: the Wayland backend (`skui-platform-wayland`), the hardest part
1. **Protocol generator.** It reads `wayland.xml`, `xdg-shell.xml`, `xdg-decoration`, `fractional-scale-v1`, `viewporter`, `cursor-shape-v1`, `text-input-v3` and `primary-selection`, which are found under `/usr/share/wayland(-protocols)` or vendored. For each interface it emits:
   - the `wl_interface`/`wl_message` structs built in an FFM `Arena.global()`. This replaces the C code that `wayland-scanner` would generate.
   - Java request methods that call `wl_proxy_marshal_flags` through variadic downcall handles, one per signature.
   - listener upcall stubs (`Linker.upcallStub`) that dispatch to Java listener interfaces.
2. **Core loop.** `wl_display_connect`, then registry binding, then a `wl_display_prepare_read` / `poll` / `read_events` / `dispatch_pending` loop on the UI thread. An `eventfd` pipe lets `wakeUp()` interrupt `poll` for `invokeLater`.
3. **Windows.** `xdg_surface` and `xdg_toplevel` with the configure/ack handshake. Use `zxdg_decoration_manager_v1` when the compositor offers it. Otherwise (GNOME) fall back to **client-side decorations drawn by Skui itself**: title bar, buttons, resize edges via `xdg_toplevel.move/resize`, and shadows.
4. **Rendering targets.**
   - Step A, **raster** (first milestone, no GPU): a Skija raster `Surface`, copied into a double-buffered `wl_shm` pool backed by a `memfd_create` + `mmap` `MemorySegment`.
   - Step B, **GPU**: `wl_egl_window_create`, then EGL (`eglGetPlatformDisplay`, ES3/GL context) via FFM, then `DirectContext.makeGL()`, `BackendRenderTarget.makeGL(fb 0)` and `Surface.wrapBackendRenderTarget`.
   - Frame pacing uses `wl_surface.frame` callbacks, and redraw only happens when the window is dirty.
5. **Input.** `wl_seat` pointer/keyboard/touch. **xkbcommon** (via FFM) handles the keymap from the fd, keysyms, UTF-8 and modifiers. Key repeat is driven by a timer from `repeat_info`.
6. **HiDPI.** `wp_fractional_scale_v1` + `wp_viewporter`, falling back to `wl_surface.set_buffer_scale`.
7. **Later in the Wayland track.** Cursors (`wp_cursor_shape_v1`, fallback `libwayland-cursor`), clipboard and DnD (`wl_data_device`, primary selection), IME (`zwp_text_input_v3`), and popups (`xdg_popup` for menus, combo boxes and tooltips, which need real positioner logic).

## Layer 3: rendering (`skui-render`)
- `RenderContext`: owns the `DirectContext` and the per-window `Surface`. It recreates them on resize or scale change and handles a lost context.
- `Graphics`: a thin, Swing-flavoured wrapper over Skija `Canvas`. It covers translate/clip/save-restore, `fillRect`, `drawRoundRect`, `drawText`, images, gradients and shadows, plus a "current paint" state. Components paint through it, and Skija stays reachable for advanced cases.
- Fonts: `FontMgr` + `FontCollection` (system fonts with fallback). Text uses Skija **`skija.paragraph`** for shaping, bidi, line breaking, hit-testing (caret/selection) and rich text. That covers text fields, text areas and `JEditorPane`-style text.
- Images: `Image.makeDeferredFromEncodedBytes`, SVG via Skija `svg` (icons).

## Layer 4: toolkit core (`skui-core`), the Swing equivalent
- **Threading.** There is one UI thread (the "EDT"). Its API is `Skui.invokeLater`, `invokeAndWait`, `isUiThread` and `Timer`. All component mutation asserts that it runs on the UI thread. On macOS, `-XstartOnFirstThread` is required later.
- **Component model.** `Component` handles bounds, visibility, enabled, opacity, background, border, insets, preferred/min/max size, a property-change support model and client properties. `Container` adds children, a `LayoutManager`, z-order and validation. `Window`/`Frame`/`Dialog`/`Popup` are root containers bound to a `NativeWindow` (popups bind to xdg_popup).
- **Repainting.** A `RepaintManager` collects dirty rects in window coordinates and coalesces them per frame. The paint pass clips to the dirty region and paints components in this order: `paintComponent`, `paintBorder`, `paintChildren`. Validation (layout) runs before paint, with `invalidate`/`revalidate` semantics as in Swing.
- **Events.** Platform events become toolkit events (`MouseEvent`, `KeyEvent`, `FocusEvent`, `WheelEvent`, `ActionEvent`, …). Hit-testing works from the deepest component, events bubble with consumption, and the toolkit synthesises enter/exit, drag capture and click counting.
- **Focus.** A `FocusManager` with a traversal policy (Tab and Shift-Tab), focus cycle roots and a focus-owner property.
- **Keyboard.** `KeyStroke`, `InputMap`/`ActionMap` and the `Action` abstraction, with mnemonics and accelerators.
- **Layouts.** `BorderLayout`, `FlowLayout`, `GridLayout`, `BoxLayout`, `GridBagLayout`, `CardLayout`, and a modern `FlexLayout` (row/column, grow/shrink, gap) because it is far nicer to use.
- **Look and feel.** Every widget delegates painting and metrics to a `ComponentUI` (like Swing's pluggable L&F) that is resolved from a `Theme`. The theme defines tokens (colours, fonts, radii, spacing), and light and dark variants ship by default. Borders are `Border` objects.
- **Models.** As in Swing: `ButtonModel`, `Document` (text), `ListModel`, `TableModel`, `TreeModel`, `BoundedRangeModel` and `SelectionModel`, each with listener support.
- **Animation.** A frame-clock-driven `Animator` for transitions such as hover fades, smooth scroll and caret blink.

## Layer 5: widgets (`skui-widgets`), all built on core + `ComponentUI`
- **Tier 1:** Label, Button, ToggleButton, CheckBox, RadioButton + ButtonGroup, TextField, PasswordField, Slider, ProgressBar, Separator, Panel, ScrollPane + ScrollBar (with kinetic and precise scroll), Tooltip.
- **Tier 2:** TextArea, ComboBox (on xdg_popup), Spinner, List, TabbedPane, SplitPane, MenuBar/Menu/MenuItem/PopupMenu, ToolBar, Dialog + OptionPane, FileChooser (a custom dialog first, with an optional xdg-desktop-portal FileChooser over D-Bus later).
- **Tier 3:** Table (renderers/editors, sorting, column resize and reorder, virtualised rows), Tree (virtualised, lazy loading), EditorPane/TextPane (styled document on Paragraph), ColorChooser, LayeredPane/GlassPane, InternalFrame/DesktopPane.

## Layer 6: parity extras
Undo/redo (`UndoManager`), application-level drag and drop, printing (Skija PDF `Document`), and **accessibility** (AT-SPI over D-Bus on Linux, UIA on Windows, NSAccessibility on macOS). Accessibility is its own project and is deliberately scheduled last.

---

## Phased roadmap (each phase ends in a runnable demo)
| Phase | Deliverable |
|---|---|
| 0 | Gradle skeleton, build-logic, Skija dependency, headless backend that renders a Skija raster surface to PNG |
| 1 | Wayland protocol generator plus a raster window via wl_shm: shows a Skija-drawn frame, resizes, closes |
| 2 | Pointer + keyboard (xkbcommon), client-side decorations, fractional scaling, EGL GPU path |
| 3 | skui-core: Component/Container, UI thread, repaint manager, event dispatch, focus, the basic layouts, Theme + ComponentUI |
| 4 | Tier-1 widgets, text input with Paragraph (caret, selection, clipboard), cursors |
| 5 | xdg_popup, menus, combo, tooltips, dialogs, Tier-2 widgets, IME (text-input-v3) |
| 6 | Tier-3 widgets (Table, Tree, styled text), DnD, undo, printing |
| 7 | X11 backend (xcb) |
| 8 | Windows backend (Win32 + WGL/ANGLE) |
| 9 | macOS backend (Cocoa via objc_msgSend + Metal) |
| 10 | Accessibility bridges |

## Risks and notes
- **Wayland without wayland-scanner** is the biggest risk. The generator must lay out `wl_interface` structs correctly and handle `new_id` and nullable args. To lower the risk, Phase 1 starts with hand-written bindings for `wl_compositor`, `wl_shm` and `xdg_wm_base`, and generates code only once those work.
- FFM upcalls from libwayland run on the UI thread during `dispatch`. Listeners must never block, and exceptions must be caught inside the stubs, because an exception thrown across an upcall crashes the JVM.
- GNOME has no server-side decorations, so client-side decorations are required in Phase 2, not optional.
- Skija's `DirectContext.makeGL` needs a current GL context and resolves GL functions itself, so EGL only has to make the context current.
- The headless backend makes all of core and widgets testable without a display.

## Verification
- **Unit tests** (JUnit, headless backend): layout managers (preferred/min sizes, GridBag constraints), event dispatch and bubbling, focus traversal, repaint-region coalescing, and models (Document edits, selection, table sort).
- **Golden-image tests:** render each widget in each theme state (normal, hover, pressed, disabled, focused) to PNG with the headless raster backend and compare against checked-in images within a tolerance.
- **Manual and end-to-end:** after each phase, `./gradlew :skui-demo:run` on the Fedora Wayland session. Check resizing, fractional scaling (set 125% in GNOME settings), keyboard layouts, IME (ibus), and that the title-bar drag, resize and close work. Also run with `WAYLAND_DEBUG=1` to check the protocol traffic.
- **Performance check:** the demo shows an FPS/frame-time overlay. Target: idle windows draw nothing, and scrolling a 100k-row Table stays at the display refresh rate.
