package dev.skui.platform;

/** Handle for a scheduled task. */
@FunctionalInterface
public interface Cancellable {
    void cancel();
}
