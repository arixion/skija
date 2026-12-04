package dev.skui.widgets;

/** A text field that masks its contents and refuses copy/cut. */
public class PasswordField extends TextField {
    private char echo = '•';
    private boolean reveal;

    public PasswordField() { super(); }

    public void setEchoChar(char c) { echo = c; displayChanged(); }

    /** Shows the plain text (e.g. a "show password" toggle). */
    public void setRevealed(boolean r) { reveal = r; displayChanged(); }

    public char[] getPassword() { return getText().toCharArray(); }

    @Override
    protected String display(String raw) { return reveal ? raw : String.valueOf(echo).repeat(raw.length()); }

    @Override
    protected boolean canCopy() { return reveal; }
}
