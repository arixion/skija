package dev.skui.platform.wayland.protocol;

import java.util.List;

/** A request or event. {@code args} is already expanded to wire arguments. */
public record WlMessage(String name, int opcode, int since, boolean destructor, List<WlArg> args) {

    /** libwayland signature string, e.g. {@code "2?ou"} or {@code "usun"}. */
    public String signature() {
        StringBuilder sb = new StringBuilder();
        if (since > 1) sb.append(since);
        for (WlArg a : args) {
            if (a.nullable()) sb.append('?');
            sb.append(a.type());
        }
        return sb.toString();
    }

    /** The interface of the object this request creates, or null. */
    public String newIdInterface() {
        for (WlArg a : args) if (a.type() == 'n') return a.interfaceName();
        return null;
    }

    public boolean createsObject() {
        for (WlArg a : args) if (a.type() == 'n') return true;
        return false;
    }
}
