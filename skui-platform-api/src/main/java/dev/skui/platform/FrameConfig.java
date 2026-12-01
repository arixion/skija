package dev.skui.platform;

/**
 * Custom-frame setup for a window.
 *
 * @param shadowMargins  transparent area the toolkit wants around the visible frame on floating windows
 *                       (for its drawn shadow). Platforms zero this when maximized/fullscreen, per tiled
 *                       side, or entirely where the OS draws shadows itself (Windows DWM, macOS).
 * @param outerResizeBand how far outside the visible frame the pointer still grabs a resize edge
 *                       (must be ≤ the shadow margin to have any effect).
 * @param hitTester      maps window-surface coordinates to frame semantics. Called on the UI thread; must be fast.
 */
public record FrameConfig(Insets shadowMargins, int outerResizeBand, HitTester hitTester) {

    /**
     * Margins that apply in a given state: none when maximized/fullscreen, and none on sides snapped
     * against a screen edge. Shared by all backends that draw shadows client-side.
     */
    public Insets effectiveMargins(WindowState state) {
        if (state.maximized() || state.fullscreen()) return Insets.ZERO;
        Insets w = shadowMargins;
        return new Insets(state.tiledTop() ? 0 : w.top(), state.tiledLeft() ? 0 : w.left(),
                state.tiledBottom() ? 0 : w.bottom(), state.tiledRight() ? 0 : w.right());
    }

    @FunctionalInterface
    public interface HitTester {
        HitRegion hitTest(double x, double y);
    }
}
