package dev.skui.platform;

/** Text clipboard. Accessed on the loop thread. */
public interface Clipboard {
    /** Current clipboard text, or {@code null} if the clipboard holds no text. */
    String getText();

    void setText(String text);

    /** A process-local clipboard, used by backends without system clipboard support. */
    static Clipboard inMemory() {
        return new Clipboard() {
            private String text;
            @Override public String getText() { return text; }
            @Override public void setText(String t) { text = t; }
        };
    }
}
