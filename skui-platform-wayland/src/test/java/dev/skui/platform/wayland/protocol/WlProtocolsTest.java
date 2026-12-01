package dev.skui.platform.wayland.protocol;

import org.junit.jupiter.api.Test;

import java.lang.foreign.MemorySegment;

import static java.lang.foreign.ValueLayout.*;
import static org.junit.jupiter.api.Assertions.*;

/** Checks that the runtime tables match what wayland-scanner would generate. No compositor needed. */
class WlProtocolsTest {

    private static final WlProtocols P = WlProtocols.loadBundled();

    @Test
    void signaturesMatchScannerOutput() {
        assertEquals("usun", P.get("wl_registry").request("bind").signature());
        assertEquals("?oii", P.get("wl_surface").request("attach").signature());
        assertEquals("4iiii", P.get("wl_surface").request("damage_buffer").signature());
        assertEquals("n", P.get("wl_surface").request("frame").signature());
        assertEquals("nhi", P.get("wl_shm").request("create_pool").signature());
        assertEquals("iia", P.get("xdg_toplevel").events().getFirst().signature());
        assertEquals("ouu", P.get("xdg_toplevel").request("resize").signature());
    }

    @Test
    void destructorsAndOpcodes() {
        WlMessage destroy = P.get("xdg_toplevel").request("destroy");
        assertTrue(destroy.destructor());
        assertEquals(0, destroy.opcode());
        assertEquals(1, P.get("wl_display").request("get_registry").opcode());
        assertEquals("xdg_surface", P.get("xdg_wm_base").request("get_xdg_surface").newIdInterface());
    }

    @Test
    void enumsResolve() {
        assertEquals(0, P.get("wl_shm").enumValue("format", "argb8888"));
        assertEquals(4, P.get("xdg_toplevel").enumValue("state", "activated"));
        assertEquals(10, P.get("xdg_toplevel").enumValue("resize_edge", "bottom_right"));
        assertEquals(9, P.get("wp_cursor_shape_device_v1").enumValue("shape", "text"));
    }

    @Test
    void nativeStructsAreWellFormed() {
        WlInterface surface = P.get("wl_surface");
        MemorySegment s = surface.struct().reinterpret(WlProtocols.WL_INTERFACE.byteSize());
        assertEquals("wl_surface", s.get(ADDRESS, 0).reinterpret(64).getString(0));
        assertEquals(surface.version(), s.get(JAVA_INT, 8));
        assertEquals(surface.requests().size(), s.get(JAVA_INT, 12));
        assertEquals(surface.events().size(), s.get(JAVA_INT, 24));

        // xdg_wm_base.get_xdg_surface types → [xdg_surface, wl_surface]
        WlInterface wm = P.get("xdg_wm_base");
        MemorySegment methods = wm.struct().reinterpret(40).get(ADDRESS, 16).reinterpret(24L * wm.requests().size());
        int op = wm.request("get_xdg_surface").opcode();
        MemorySegment types = methods.get(ADDRESS, 24L * op + 16).reinterpret(16);
        assertEquals(P.get("xdg_surface").struct().address(), types.get(ADDRESS, 0).address());
        assertEquals(surface.struct().address(), types.get(ADDRESS, 8).address());
    }
}
