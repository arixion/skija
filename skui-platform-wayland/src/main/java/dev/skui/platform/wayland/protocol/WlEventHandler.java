package dev.skui.platform.wayland.protocol;

/**
 * Receives events for one proxy. {@code args} hold Java values per wire type:
 * i/u/h → Integer, f → Double, s → String (nullable), o → WlProxy (nullable), n → WlProxy, a → byte[].
 */
@FunctionalInterface
public interface WlEventHandler {
    void onEvent(WlProxy proxy, WlMessage event, Object[] args);
}
