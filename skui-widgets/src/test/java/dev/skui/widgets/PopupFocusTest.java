package dev.skui.widgets;

import dev.skui.core.Popup;
import dev.skui.core.RootPane;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.headless.HeadlessWindow;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PopupFocusTest {
    @Test
    void autoClosingPopupsCloseWhenFocusMovesOutsideThemOrTheWindowLosesFocus() {
        TextField a = new TextField("a"), b = new TextField("b");
        try (Harness h = new Harness(Panel.column(8, a, b))) {
            RootPane r = h.root();
            a.requestFocus();
            TextField inside = new TextField("inside");
            Popup p = r.showPopup(Panel.column(4, inside), a, a.boundsInRoot(), Popup.Placement.BELOW, 0);
            Popup sticky = r.showPopup(new Label("sticky"), a, a.boundsInRoot(), Popup.Placement.BELOW, 0).autoClose(false);

            inside.requestFocus();
            assertTrue(p.isOpen(), "focus inside the popup keeps it open");
            a.requestFocus();
            assertTrue(p.isOpen(), "focus back on its owner keeps it open");
            b.requestFocus();
            assertFalse(p.isOpen(), "focus elsewhere closes it");
            assertTrue(sticky.isOpen(), "popups that don't auto-close stay");

            PopupMenu menu = new PopupMenu();
            menu.add("Item", () -> {});
            menu.show(b, Popup.Placement.BELOW);
            assertTrue(menu.isOpen());
            ((HeadlessWindow) h.frame.frameWindow().nativeWindow()).dispatch(new PlatformEvent.FocusChanged(false));
            assertFalse(menu.isOpen(), "the window losing focus closes it");
        }
    }

    @Test
    void aPressInAPopupClosesAutoClosingPopupsAboveItButNotTheOneBelow() {
        Label body = new Label("body");
        body.setPreferredSize(300, 200);
        Button owner = new Button("Icon");
        Panel modalContent = Panel.column(4, owner, body);
        TextField behind = new TextField("behind");
        try (Harness h = new Harness(Panel.column(8, behind))) {
            RootPane r = h.root();
            Popup modal = r.showPopup(modalContent, behind, new dev.skui.core.geom.Rect(50, 50, 0, 0), Popup.Placement.AT_POINT, 0)
                    .modal(true).autoClose(false);
            h.render();
            Popup picker = r.showPopup(new Label("picker"), owner, owner.boundsInRoot(), Popup.Placement.BELOW, 0);
            h.render();
            h.click(owner);
            assertTrue(picker.isOpen(), "pressing the owner leaves toggling to it");
            h.click(body, 5, body.getHeight() - 5, 0);
            assertFalse(picker.isOpen(), "a press elsewhere in the modal closes the picker");
            assertTrue(modal.isOpen());
        }
    }
}
