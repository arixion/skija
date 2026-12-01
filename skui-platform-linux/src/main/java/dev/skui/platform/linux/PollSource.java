package dev.skui.platform.linux;

/** An extra file descriptor a Linux backend's event loop should poll alongside its display connection. */
public interface PollSource {
    int fd();

    /** poll() event mask to wait for (e.g. {@code POLLIN}). */
    short events();

    /** Called on the loop thread when the fd is ready (and once after every loop wake-up, cheaply). */
    void dispatch();
}
