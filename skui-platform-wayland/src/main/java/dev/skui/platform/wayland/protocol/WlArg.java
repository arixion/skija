package dev.skui.platform.wayland.protocol;

/**
 * One wire argument. {@code type} is the libwayland signature char: i u f s o n a h.
 * An untyped {@code new_id} (as in {@code wl_registry.bind}) expands to three args: s, u, n.
 */
public record WlArg(String name, char type, String interfaceName, boolean nullable) {}
