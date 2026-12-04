package dev.skui.core;

import dev.skui.platform.Cancellable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Locale;

/**
 * Samples this process's CPU and memory use and shows "PID n · CPU x% · RAM y MB" in a window's title bar.
 *
 * <p>CPU is the share of the whole machine (all cores) used since the previous sample, like GNOME System
 * Monitor. RAM is the resident set size from {@code /proc/self/statm} on Linux, falling back to the
 * JVM's committed heap elsewhere. Heap usage is available via {@link #heapUsedBytes()}.
 */
public final class ProcessMonitor {
    private static final long PAGE_SIZE = 4096;

    private final long pid = ProcessHandle.current().pid();
    private final int cores = Runtime.getRuntime().availableProcessors();
    private long lastCpuNanos = cpuNanos(), lastWallNanos = System.nanoTime();
    private double cpuPercent;
    private Cancellable timer;

    public long pid() { return pid; }

    /** CPU use (0–100 % of all cores) measured over the last sampling interval. */
    public double cpuPercent() { return cpuPercent; }

    /** Resident memory of the whole process (native + Java), in bytes. */
    public long residentBytes() {
        try {
            String[] f = Files.readString(Path.of("/proc/self/statm")).trim().split("\\s+");
            return Long.parseLong(f[1]) * PAGE_SIZE;
        } catch (IOException | RuntimeException e) {
            return Runtime.getRuntime().totalMemory();
        }
    }

    public long heapUsedBytes() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }

    private static long cpuNanos() {
        return ProcessHandle.current().info().totalCpuDuration().map(Duration::toNanos).orElse(0L);
    }

    /** Takes a sample now; returns the formatted readout. */
    public String sample() {
        long cpu = cpuNanos(), wall = System.nanoTime();
        long dWall = wall - lastWallNanos;
        if (dWall > 0) cpuPercent = Math.max(0, 100.0 * (cpu - lastCpuNanos) / dWall / cores);
        lastCpuNanos = cpu;
        lastWallNanos = wall;
        return format();
    }

    public String format() {
        return String.format(Locale.ROOT, "PID %d · CPU %.1f%% · RAM %d MB", pid, cpuPercent, residentBytes() / (1024 * 1024));
    }

    /** Updates {@code w}'s title-bar info every {@code periodMillis} until {@link #stop()} or the window closes. */
    public ProcessMonitor attach(Window w, long periodMillis) {
        stop();
        w.setTitleInfo(sample());
        timer = Skui.every(periodMillis, () -> w.setTitleInfo(sample()));
        w.addCloseListener(this::stop);
        return this;
    }

    public void stop() {
        if (timer != null) { timer.cancel(); timer = null; }
    }
}
