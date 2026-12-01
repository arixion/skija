package dev.skui.platform.linux.ffm;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;

/** Small helpers for building FFM downcall handles. */
public final class Native {
    public static final Linker LINKER = Linker.nativeLinker();

    private Native() {}

    public static MethodHandle downcall(SymbolLookup lookup, String name, FunctionDescriptor fd, Linker.Option... options) {
        return LINKER.downcallHandle(
                lookup.find(name).orElseThrow(() -> new UnsatisfiedLinkError("Missing native symbol: " + name)),
                fd, options);
    }

    /** Rethrows the {@code Throwable} from {@link MethodHandle#invokeExact} as unchecked. */
    public static RuntimeException rethrow(Throwable t) {
        if (t instanceof RuntimeException re) return re;
        if (t instanceof Error e) throw e;
        return new RuntimeException(t);
    }
}
