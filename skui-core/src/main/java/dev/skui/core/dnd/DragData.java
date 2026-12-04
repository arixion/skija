package dev.skui.core.dnd;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * What is being dragged into a window from another application. While the drag hovers only
 * {@link #mimeTypes()} is known; {@link #uris()} and {@link #text()} are filled in when it is dropped.
 */
public record DragData(List<String> mimeTypes, List<String> uris, String text) {
    public static final String URI_LIST = "text/uri-list";

    public DragData {
        mimeTypes = List.copyOf(mimeTypes);
        uris = List.copyOf(uris);
    }

    /** True when the drag carries files or folders (a {@code text/uri-list}). */
    public boolean hasFiles() { return mimeTypes.contains(URI_LIST); }

    /** The dropped local files and folders (only {@code file://} URIs; empty while hovering). */
    public List<Path> files() {
        List<Path> out = new ArrayList<>();
        for (String u : uris) {
            try {
                URI uri = URI.create(u.strip());
                if ("file".equals(uri.getScheme())) out.add(Path.of(uri));
            } catch (IllegalArgumentException ignored) {
                // not a usable URI (e.g. a comment line or a malformed entry)
            }
        }
        return out;
    }
}
