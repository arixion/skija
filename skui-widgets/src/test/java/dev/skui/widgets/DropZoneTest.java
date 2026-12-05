package dev.skui.widgets;

import dev.skui.core.Popup;
import dev.skui.core.RootPane;
import dev.skui.core.dnd.DragData;
import dev.skui.core.geom.Rect;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DropZoneTest {
    private static final List<String> FILES = List.of(DragData.URI_LIST, "text/plain");

    @Test
    void highlightsWhileAFileDragHoversAndDeliversTheDroppedPaths() {
        List<DragData> drops = new ArrayList<>();
        DropZone zone = new DropZone().onDrop(drops::add);
        zone.setPreferredSize(200, 100);
        Label outside = new Label("outside");
        try (Harness h = new Harness(Panel.column(8, zone, outside))) {
            RootPane r = h.root();
            float zx = zone.rootX() + 20, zy = zone.rootY() + 20;
            r.dragEntered(outside.rootX() + 2, outside.rootY() + 2, FILES);
            assertFalse(zone.isDropActive());
            r.dragMoved(zx, zy);
            assertTrue(zone.isDropActive());
            assertSame(zone, r.getDropTarget());
            h.render(); // paints the tinted, dashed state

            r.dropped(zx, zy, List.of("file:///tmp/a%20b", "https://example.com/x"), null);
            assertFalse(zone.isDropActive());
            assertEquals(1, drops.size());
            assertEquals(List.of(Path.of("/tmp/a b")), drops.getFirst().files(), "only local files, URI-decoded");

            r.dragEntered(zx, zy, FILES);
            r.dragExited();
            assertFalse(zone.isDropActive());
            r.dropped(outside.rootX() + 2, outside.rootY() + 2, List.of("file:///tmp"), null);
            assertEquals(1, drops.size(), "a drop outside the zone goes nowhere");
        }
    }

    @Test
    void ignoresDragsItDoesNotAcceptAndBackgroundTargetsUnderAModal() {
        DropZone zone = new DropZone();
        zone.setPreferredSize(200, 100);
        try (Harness h = new Harness(Panel.column(8, zone))) {
            RootPane r = h.root();
            float zx = zone.rootX() + 20, zy = zone.rootY() + 20;
            r.dragEntered(zx, zy, List.of("text/plain"));
            assertFalse(zone.isDropActive(), "plain text isn't files");
            r.dragExited();

            DropZone inModal = new DropZone();
            inModal.setPreferredSize(120, 60);
            Popup p = r.showPopup(inModal, zone, new Rect(300, 200, 0, 0), Popup.Placement.AT_POINT, 0).modal(true);
            h.render();
            r.dragEntered(zx, zy, FILES);
            assertFalse(zone.isDropActive(), "the window behind a modal takes no drops");
            r.dragMoved(inModal.rootX() + 10, inModal.rootY() + 10);
            assertTrue(inModal.isDropActive());
            p.close();
            assertFalse(inModal.isDropActive());
        }
    }
}
