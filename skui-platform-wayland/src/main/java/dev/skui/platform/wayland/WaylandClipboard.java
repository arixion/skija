package dev.skui.platform.wayland;

import dev.skui.platform.Clipboard;
import dev.skui.platform.PlatformEvent;
import dev.skui.platform.linux.ffm.LibC;
import dev.skui.platform.wayland.protocol.WlProxy;

import java.io.ByteArrayOutputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static java.lang.foreign.ValueLayout.*;

/**
 * System clipboard and incoming drag and drop over wl_data_device: copy/paste between Skui and any other
 * application, and files or text dragged into a Skui window (e.g. from the file manager).
 */
final class WaylandClipboard implements Clipboard {
    private static final String[] TEXT_MIMES = {"text/plain;charset=utf-8", "UTF8_STRING", "text/plain", "TEXT", "STRING"};

    private final WaylandPlatform platform;
    private final WlProxy manager;
    private final WlProxy device;
    private WlProxy selectionOffer;
    private final List<String> selectionMimes = new ArrayList<>();
    private static final String URI_LIST = "text/uri-list";
    private static final int ACTION_COPY = 1;
    private WlProxy dndOffer;
    private WaylandWindow dndWindow;
    private List<String> dndMimes = List.of();
    private double dndX, dndY;
    private WlProxy ownSource;
    private String ownText;

    WaylandClipboard(WaylandPlatform platform, WlProxy manager, WlProxy seat) {
        this.platform = platform;
        this.manager = manager;
        this.device = manager.request("get_data_device", seat);
        device.on((p, ev, a) -> {
            switch (ev.name()) {
                case "data_offer" -> {
                    WlProxy offer = (WlProxy) a[0];
                    List<String> mimes = new ArrayList<>();
                    offer.userData(mimes);
                    offer.on((op, oev, oa) -> { if (oev.name().equals("offer")) mimes.add((String) oa[0]); });
                }
                case "selection" -> {
                    if (selectionOffer != null && selectionOffer != a[0] && selectionOffer.isAlive()) selectionOffer.request("destroy");
                    selectionOffer = (WlProxy) a[0];
                    selectionMimes.clear();
                    if (selectionOffer != null && selectionOffer.userData() instanceof List<?> l) {
                        for (Object o : l) selectionMimes.add((String) o);
                    }
                }
                case "enter" -> dragEnter((Integer) a[0], (WlProxy) a[1], (Double) a[2], (Double) a[3], (WlProxy) a[4]);
                case "motion" -> {
                    dndX = (Double) a[1];
                    dndY = (Double) a[2];
                    if (dndWindow != null) platform.post(dndWindow, new PlatformEvent.DragMoved(dndX, dndY));
                }
                case "leave" -> {
                    if (dndWindow != null) platform.post(dndWindow, new PlatformEvent.DragExited());
                    endDrag();
                }
                case "drop" -> drop();
                default -> {}
            }
        });
    }

    // ---- incoming drag and drop ------------------------------------------------------------------

    private void dragEnter(int serial, WlProxy surface, double x, double y, WlProxy offer) {
        endDrag();
        dndOffer = offer;
        dndWindow = surface == null ? null : platform.windows.get(surface.ptr().address());
        dndX = x;
        dndY = y;
        List<String> mimes = new ArrayList<>();
        if (offer != null && offer.userData() instanceof List<?> l) for (Object o : l) mimes.add((String) o);
        dndMimes = List.copyOf(mimes);
        if (offer == null) return;
        // take files, else text; the window decides per component whether the drop lands anywhere
        String mime = preferredDropMime();
        offer.request("accept", serial, mime);
        if (mime != null && offer.version() >= 3) offer.request("set_actions", ACTION_COPY, ACTION_COPY);
        if (dndWindow != null) platform.post(dndWindow, new PlatformEvent.DragEntered(x, y, dndMimes));
    }

    private String preferredDropMime() {
        if (dndMimes.contains(URI_LIST)) return URI_LIST;
        for (String m : TEXT_MIMES) if (dndMimes.contains(m)) return m;
        return null;
    }

    private void drop() {
        WlProxy offer = dndOffer;
        WaylandWindow w = dndWindow;
        String mime = preferredDropMime();
        if (offer != null && w != null && mime != null) {
            String data = receive(offer, mime);
            if (offer.version() >= 3) offer.request("finish");
            List<String> uris = new ArrayList<>();
            String text = null;
            if (mime.equals(URI_LIST)) {
                for (String line : data.split("\r?\n")) if (!line.isBlank() && !line.startsWith("#")) uris.add(line.strip());
            } else {
                text = data;
            }
            platform.post(w, new PlatformEvent.Dropped(dndX, dndY, uris, text));
        } else if (w != null) {
            platform.post(w, new PlatformEvent.DragExited());
        }
        endDrag();
    }

    private void endDrag() {
        if (dndOffer != null && dndOffer != selectionOffer && dndOffer.isAlive()) dndOffer.request("destroy");
        dndOffer = null;
        dndWindow = null;
        dndMimes = List.of();
    }

    // ---- clipboard --------------------------------------------------------------------------------

    @Override
    public void setText(String text) {
        if (ownSource != null && ownSource.isAlive()) ownSource.request("destroy");
        if (text == null) {
            ownSource = null;
            ownText = null;
            device.request("set_selection", null, platform.lastInputSerial);
            return;
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        WlProxy source = manager.request("create_data_source");
        source.on((p, ev, a) -> {
            switch (ev.name()) {
                case "send" -> {
                    int fd = (Integer) a[1];
                    LibC.writeFully(fd, bytes);
                    LibC.close(fd);
                }
                case "cancelled" -> {
                    if (p.isAlive()) p.request("destroy");
                    if (p == ownSource) { ownSource = null; ownText = null; }
                }
                default -> {}
            }
        });
        for (String m : TEXT_MIMES) source.request("offer", m);
        ownSource = source;
        ownText = text;
        device.request("set_selection", source, platform.lastInputSerial);
        platform.client.flush();
    }

    @Override
    public String getText() {
        if (ownSource != null) return ownText; // we own the selection: never round-trip through ourselves
        if (selectionOffer == null) return null;
        String mime = null;
        for (String m : TEXT_MIMES) if (selectionMimes.contains(m)) { mime = m; break; }
        if (mime == null) return null;

        return receive(selectionOffer, mime);
    }

    /** Reads one representation of an offer through a pipe; gives up if the other app stops sending for a second. */
    private String receive(WlProxy offer, String mime) {
        int[] fds = LibC.pipe(LibC.O_CLOEXEC);
        offer.request("receive", mime, fds[1]);
        LibC.close(fds[1]);
        platform.client.flush();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (Arena a = Arena.ofConfined()) {
            MemorySegment pfd = a.allocate(8, 4);
            MemorySegment buf = a.allocate(8192);
            pfd.set(JAVA_INT, 0, fds[0]);
            pfd.set(JAVA_SHORT, 4, (short) LibC.POLLIN);
            while (true) {
                pfd.set(JAVA_SHORT, 6, (short) 0);
                if (LibC.poll(pfd, 1, 1000) <= 0) break; // the other app is unresponsive: give up
                long n = LibC.read(fds[0], buf, buf.byteSize());
                if (n <= 0) break;
                out.write(buf.asSlice(0, n).toArray(JAVA_BYTE), 0, (int) n);
            }
        } finally {
            LibC.close(fds[0]);
        }
        return out.toString(StandardCharsets.UTF_8);
    }
}
