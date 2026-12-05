package dev.skui.platform.wayland.protocol;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;

/**
 * Loads protocol XML files and lays out the native {@code wl_interface}/{@code wl_message} tables.
 * Interfaces referenced but not loaded (e.g. tablet tools from cursor-shape) get NULL type pointers,
 * which libwayland accepts for arguments we never use.
 */
public final class WlProtocols {

    /** struct wl_message { const char *name; const char *signature; const struct wl_interface **types; } */
    static final StructLayout WL_MESSAGE = MemoryLayout.structLayout(
            ADDRESS.withName("name"), ADDRESS.withName("signature"), ADDRESS.withName("types"));

    /** struct wl_interface { const char *name; int version; int method_count; const wl_message *methods; int event_count; const wl_message *events; } */
    static final StructLayout WL_INTERFACE = MemoryLayout.structLayout(
            ADDRESS.withName("name"),
            JAVA_INT.withName("version"),
            JAVA_INT.withName("method_count"),
            ADDRESS.withName("methods"),
            JAVA_INT.withName("event_count"),
            MemoryLayout.paddingLayout(4),
            ADDRESS.withName("events"));

    private static final String RESOURCE_DIR = "/dev/skui/platform/wayland/protocols/";
    public static final String[] BUNDLED = {
            "wayland.xml", "xdg-shell.xml", "cursor-shape-v1.xml", "xdg-decoration-unstable-v1.xml",
            "viewporter.xml", "fractional-scale-v1.xml"
    };

    private final Map<String, WlInterface> interfaces = new LinkedHashMap<>();
    private final Arena arena = Arena.global();

    /** Loads all protocols bundled with Skui. */
    public static WlProtocols loadBundled() {
        WlProtocols p = new WlProtocols();
        for (String f : BUNDLED) {
            try (InputStream in = WlProtocols.class.getResourceAsStream(RESOURCE_DIR + f)) {
                if (in == null) throw new IllegalStateException("Missing protocol resource " + f);
                p.parse(in);
            } catch (Exception e) {
                throw new IllegalStateException("Failed to load protocol " + f, e);
            }
        }
        p.buildNativeTables();
        return p;
    }

    public WlInterface get(String name) {
        WlInterface i = interfaces.get(name);
        if (i == null) throw new IllegalArgumentException("Unknown Wayland interface " + name);
        return i;
    }

    public boolean has(String name) { return interfaces.containsKey(name); }

    private void parse(InputStream in) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", false);
        dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        Document doc = dbf.newDocumentBuilder().parse(in);
        for (Element ie : children(doc.getDocumentElement(), "interface")) {
            String name = ie.getAttribute("name");
            int version = Integer.parseInt(ie.getAttribute("version"));
            List<WlMessage> requests = messages(ie, "request");
            List<WlMessage> events = messages(ie, "event");
            Map<String, Map<String, Integer>> enums = new HashMap<>();
            for (Element en : children(ie, "enum")) {
                Map<String, Integer> entries = new LinkedHashMap<>();
                for (Element entry : children(en, "entry")) {
                    entries.put(entry.getAttribute("name"), Integer.decode(entry.getAttribute("value")));
                }
                enums.put(en.getAttribute("name"), entries);
            }
            interfaces.put(name, new WlInterface(name, version, requests, events, enums));
        }
    }

    private static List<WlMessage> messages(Element iface, String tag) {
        List<WlMessage> out = new ArrayList<>();
        int opcode = 0;
        for (Element m : children(iface, tag)) {
            List<WlArg> args = new ArrayList<>();
            for (Element a : children(m, "arg")) {
                String argName = a.getAttribute("name");
                String type = a.getAttribute("type");
                String ifaceName = a.hasAttribute("interface") ? a.getAttribute("interface") : null;
                boolean nullable = "true".equals(a.getAttribute("allow-null"));
                if (type.equals("new_id") && ifaceName == null) {
                    args.add(new WlArg(argName + "_interface", 's', null, false));
                    args.add(new WlArg(argName + "_version", 'u', null, false));
                    args.add(new WlArg(argName, 'n', null, false));
                } else {
                    args.add(new WlArg(argName, typeChar(type), ifaceName, nullable));
                }
            }
            int since = m.hasAttribute("since") ? Integer.parseInt(m.getAttribute("since")) : 1;
            boolean destructor = "destructor".equals(m.getAttribute("type"));
            out.add(new WlMessage(m.getAttribute("name"), opcode++, since, destructor, List.copyOf(args)));
        }
        return List.copyOf(out);
    }

    private static char typeChar(String type) {
        return switch (type) {
            case "int" -> 'i';
            case "uint" -> 'u';
            case "fixed" -> 'f';
            case "string" -> 's';
            case "object" -> 'o';
            case "new_id" -> 'n';
            case "array" -> 'a';
            case "fd" -> 'h';
            default -> throw new IllegalArgumentException("Unknown arg type " + type);
        };
    }

    private void buildNativeTables() {
        // Pass 1: allocate every wl_interface so messages can point at each other.
        for (WlInterface i : interfaces.values()) i.struct = arena.allocate(WL_INTERFACE);
        // Pass 2: fill them in.
        for (WlInterface i : interfaces.values()) {
            MemorySegment s = i.struct;
            s.set(ADDRESS, WL_INTERFACE.byteOffset(MemoryLayout.PathElement.groupElement("name")), arena.allocateFrom(i.name()));
            s.set(JAVA_INT, WL_INTERFACE.byteOffset(MemoryLayout.PathElement.groupElement("version")), i.version());
            s.set(JAVA_INT, WL_INTERFACE.byteOffset(MemoryLayout.PathElement.groupElement("method_count")), i.requests().size());
            s.set(ADDRESS, WL_INTERFACE.byteOffset(MemoryLayout.PathElement.groupElement("methods")), messageTable(i.requests()));
            s.set(JAVA_INT, WL_INTERFACE.byteOffset(MemoryLayout.PathElement.groupElement("event_count")), i.events().size());
            s.set(ADDRESS, WL_INTERFACE.byteOffset(MemoryLayout.PathElement.groupElement("events")), messageTable(i.events()));
        }
    }

    private MemorySegment messageTable(List<WlMessage> messages) {
        if (messages.isEmpty()) return MemorySegment.NULL;
        MemorySegment table = arena.allocate(WL_MESSAGE, messages.size());
        for (int m = 0; m < messages.size(); m++) {
            WlMessage msg = messages.get(m);
            MemorySegment entry = table.asSlice(m * WL_MESSAGE.byteSize(), WL_MESSAGE);
            MemorySegment types = arena.allocate(ADDRESS, Math.max(1, msg.args().size()));
            for (int a = 0; a < msg.args().size(); a++) {
                String ref = msg.args().get(a).interfaceName();
                WlInterface target = ref == null ? null : interfaces.get(ref);
                types.setAtIndex(ADDRESS, a, target == null ? MemorySegment.NULL : target.struct);
            }
            entry.set(ADDRESS, 0, arena.allocateFrom(msg.name()));
            entry.set(ADDRESS, 8, arena.allocateFrom(msg.signature()));
            entry.set(ADDRESS, 16, types);
        }
        return table;
    }

    private static List<Element> children(Element parent, String tag) {
        List<Element> out = new ArrayList<>();
        NodeList nl = parent.getChildNodes();
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            if (n instanceof Element e && e.getTagName().equals(tag)) out.add(e);
        }
        return out;
    }
}
