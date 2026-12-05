package dev.skui.widgets.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A small Markdown parser for chat-style text: ATX and setext headings, paragraphs, **bold**, *italic*,
 * ~~strike~~, `code`, fenced code blocks, bullet and numbered lists (nested), block quotes, rules, pipe tables,
 * [links](url), autolinks and bare URLs. Anything it doesn't understand stays as text. An unclosed code fence
 * runs to the end, so text that is still streaming in renders sensibly.
 */
public final class Markdown {
    private Markdown() {}

    // ---- the tree ---------------------------------------------------------------------------------

    public sealed interface Block {}

    public record Heading(int level, List<Span> text) implements Block {}

    public record Paragraph(List<Span> text) implements Block {}

    /** @param language the info string after the fence ("" if none) */
    public record Code(String language, String text) implements Block {}

    public record Quote(List<Block> blocks) implements Block {}

    /** @param start the first number of an ordered list */
    public record ListBlock(boolean ordered, int start, List<List<Block>> items) implements Block {}

    public record Rule() implements Block {}

    public enum Align { LEFT, CENTER, RIGHT }

    public record Table(List<List<Span>> header, List<Align> align, List<List<List<Span>>> rows) implements Block {}

    /** A run of text with one style; {@code url} is non-null for link text. */
    public record Span(String text, int style, String url) {
        public static final int BOLD = 1, ITALIC = 2, CODE = 4, STRIKE = 8;

        public boolean is(int flag) { return (style & flag) != 0; }
    }

    // ---- blocks -----------------------------------------------------------------------------------

    private static final Pattern FENCE = Pattern.compile("^ {0,3}(`{3,}|~{3,})\\s*([^`\\s]*).*$");
    private static final Pattern HEADING = Pattern.compile("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?(?:[ \\t]+#+)?[ \\t]*$");
    private static final Pattern RULE = Pattern.compile("^ {0,3}([-*_])(?:[ \\t]*\\1){2,}[ \\t]*$");
    private static final Pattern ITEM = Pattern.compile("^( *)([-*+]|(\\d{1,9})[.)])([ \\t]+(.*))?$");
    private static final Pattern QUOTE = Pattern.compile("^ {0,3}> ?(.*)$");
    private static final Pattern TABLE_RULE = Pattern.compile("^ *\\|? *:?-+:? *(\\| *:?-+:? *)*\\|? *$");

    public static List<Block> parse(String text) { return parse(text, false); }

    /** @param hardBreaks every line break in a paragraph is kept (as typed text expects), not joined with a space */
    public static List<Block> parse(String text, boolean hardBreaks) {
        return blocks(List.of(text.replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ").split("\n", -1)), hardBreaks);
    }

    private static boolean blank(String l) { return l.isBlank(); }

    private static int indent(String l) {
        int i = 0;
        while (i < l.length() && l.charAt(i) == ' ') i++;
        return i;
    }

    /** Does this line start a block other than a paragraph (so it interrupts one)? */
    private static boolean startsBlock(String l) {
        return FENCE.matcher(l).matches() || HEADING.matcher(l).matches() || RULE.matcher(l).matches()
                || QUOTE.matcher(l).matches() || ITEM.matcher(l).matches() && !blank(l.substring(indent(l)));
    }

    private static List<Block> blocks(List<String> lines, boolean hardBreaks) {
        List<Block> out = new ArrayList<>();
        int i = 0, n = lines.size();
        while (i < n) {
            String line = lines.get(i);
            if (blank(line)) { i++; continue; }
            Matcher m;
            if ((m = FENCE.matcher(line)).matches()) {
                String fence = m.group(1);
                int ind = indent(line);
                StringBuilder code = new StringBuilder();
                i++;
                while (i < n) {
                    String l = lines.get(i);
                    String t = l.strip();
                    if (t.startsWith(fence) && t.chars().allMatch(c -> c == fence.charAt(0))) { i++; break; }
                    if (!code.isEmpty()) code.append('\n');
                    code.append(l.substring(Math.min(ind, indent(l))));
                    i++;
                }
                out.add(new Code(m.group(2), code.toString()));
                continue;
            }
            if ((m = HEADING.matcher(line)).matches()) {
                out.add(new Heading(m.group(1).length(), inline(m.group(2) == null ? "" : m.group(2).strip())));
                i++;
                continue;
            }
            if (RULE.matcher(line).matches()) { out.add(new Rule()); i++; continue; }
            if (QUOTE.matcher(line).matches()) {
                List<String> inner = new ArrayList<>();
                while (i < n && !blank(lines.get(i))) {
                    Matcher q = QUOTE.matcher(lines.get(i));
                    if (q.matches()) inner.add(q.group(1));
                    else if (startsBlock(lines.get(i))) break;
                    else inner.add(lines.get(i)); // lazy continuation
                    i++;
                }
                out.add(new Quote(blocks(inner, hardBreaks)));
                continue;
            }
            if ((m = ITEM.matcher(line)).matches()) { i = list(lines, i, out, hardBreaks); continue; }
            if (line.contains("|") && i + 1 < n && TABLE_RULE.matcher(lines.get(i + 1)).matches() && lines.get(i + 1).contains("-")) {
                List<String> header = cells(line);
                List<Align> align = new ArrayList<>();
                for (String c : cells(lines.get(i + 1))) {
                    boolean l = c.startsWith(":"), r = c.endsWith(":");
                    align.add(l && r ? Align.CENTER : r ? Align.RIGHT : Align.LEFT);
                }
                i += 2;
                List<List<List<Span>>> rows = new ArrayList<>();
                while (i < n && !blank(lines.get(i)) && lines.get(i).contains("|")) {
                    List<String> cs = cells(lines.get(i++));
                    List<List<Span>> row = new ArrayList<>();
                    for (int c = 0; c < header.size(); c++) row.add(inline(c < cs.size() ? cs.get(c) : ""));
                    rows.add(row);
                }
                while (align.size() < header.size()) align.add(Align.LEFT);
                out.add(new Table(header.stream().map(Markdown::inline).toList(), List.copyOf(align.subList(0, header.size())), rows));
                continue;
            }
            // a paragraph, possibly a setext heading
            StringBuilder p = new StringBuilder();
            int level = 0;
            while (i < n && !blank(lines.get(i))) {
                String l = lines.get(i);
                if (!p.isEmpty()) {
                    if (l.strip().matches("=+")) { level = 1; i++; break; }
                    if (l.strip().matches("-+")) { level = 2; i++; break; }
                    if (startsBlock(l)) break;
                    // a line ending in two spaces or a backslash is a hard break; others join with a space
                    boolean hard = hardBreaks || p.toString().endsWith("  ") || p.toString().endsWith("\\");
                    String kept = p.toString().stripTrailing();
                    if (kept.endsWith("\\")) kept = kept.substring(0, kept.length() - 1);
                    p.setLength(0);
                    p.append(kept).append(hard ? "\n" : " ");
                }
                p.append(l.stripLeading());
                i++;
            }
            List<Span> spans = inline(p.toString().strip());
            out.add(level > 0 ? new Heading(level, spans) : new Paragraph(spans));
        }
        return out;
    }

    /** Parses a list starting at line {@code i}; returns the index after it. */
    private static int list(List<String> lines, int i, List<Block> out, boolean hardBreaks) {
        int n = lines.size();
        Matcher first = ITEM.matcher(lines.get(i));
        first.matches();
        boolean ordered = first.group(3) != null;
        int start = ordered ? Integer.parseInt(first.group(3)) : 1;
        char bullet = first.group(2).charAt(first.group(2).length() - 1);
        int baseIndent = first.group(1).length();
        List<List<Block>> items = new ArrayList<>();
        List<String> body = null;
        int content = 0;
        while (i < n) {
            String l = lines.get(i);
            Matcher m = ITEM.matcher(l);
            boolean sameKind = m.matches() && (m.group(3) != null) == ordered && m.group(2).charAt(m.group(2).length() - 1) == bullet;
            if (m.matches() && sameKind && m.group(1).length() < Math.max(content, baseIndent + 1) && m.group(1).length() >= baseIndent - 3) {
                if (body != null) items.add(blocks(body, hardBreaks));
                body = new ArrayList<>();
                String rest = m.group(5) == null ? "" : m.group(5);
                content = m.group(1).length() + m.group(2).length() + Math.max(1, Math.min(4, m.group(4) == null ? 1 : m.group(4).length() - rest.length()));
                body.add(rest);
                i++;
                continue;
            }
            if (blank(l)) {
                int j = i + 1;
                while (j < n && blank(lines.get(j))) j++;
                if (j >= n) break;
                String next = lines.get(j);
                Matcher nm = ITEM.matcher(next);
                boolean continues = indent(next) >= content
                        || nm.matches() && (nm.group(3) != null) == ordered && nm.group(1).length() < content;
                if (!continues) break;
                for (int k = i; k < j; k++) body.add("");
                i = j;
                continue;
            }
            if (indent(l) >= content) { body.add(l.substring(content)); i++; continue; }
            // lazy continuation of the item's paragraph
            if (!body.isEmpty() && !blank(body.getLast()) && !startsBlock(l)) { body.add(l.strip()); i++; continue; }
            break;
        }
        if (body != null) items.add(blocks(body, hardBreaks));
        out.add(new ListBlock(ordered, start, items));
        return i;
    }

    private static List<String> cells(String row) {
        String r = row.strip();
        if (r.startsWith("|")) r = r.substring(1);
        if (r.endsWith("|") && !r.endsWith("\\|")) r = r.substring(0, r.length() - 1);
        List<String> out = new ArrayList<>();
        StringBuilder c = new StringBuilder();
        boolean code = false;
        for (int i = 0; i < r.length(); i++) {
            char ch = r.charAt(i);
            if (ch == '\\' && i + 1 < r.length() && r.charAt(i + 1) == '|') { c.append('|'); i++; continue; }
            if (ch == '`') code = !code;
            if (ch == '|' && !code) { out.add(c.toString().strip()); c.setLength(0); continue; }
            c.append(ch);
        }
        out.add(c.toString().strip());
        return out;
    }

    // ---- inline -----------------------------------------------------------------------------------

    private static final String PUNCT = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~";
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"]+");

    /** Inline spans of a single block's text. Adjacent spans with the same style are merged. */
    public static List<Span> inline(String s) {
        List<Span> out = new ArrayList<>();
        inline(s, 0, null, out);
        return merge(out);
    }

    private static void inline(String s, int style, String url, List<Span> out) {
        StringBuilder text = new StringBuilder();
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < n && PUNCT.indexOf(s.charAt(i + 1)) >= 0) { text.append(s.charAt(i + 1)); i += 2; continue; }
            if (c == '`') {
                int run = runLength(s, i, '`');
                int close = findRun(s, i + run, '`', run);
                if (close >= 0) {
                    flush(text, style, url, out);
                    String code = s.substring(i + run, close).replace('\n', ' ');
                    if (code.length() > 2 && code.startsWith(" ") && code.endsWith(" ") && !code.isBlank()) code = code.substring(1, code.length() - 1);
                    out.add(new Span(code, style | Span.CODE, url));
                    i = close + run;
                    continue;
                }
                text.append(s, i, i + run);
                i += run;
                continue;
            }
            if ((c == '[' || c == '!' && i + 1 < n && s.charAt(i + 1) == '[') && url == null) {
                int open = c == '!' ? i + 1 : i;
                int close = matchBracket(s, open);
                if (close >= 0 && close + 1 < n && s.charAt(close + 1) == '(') {
                    int end = s.indexOf(')', close + 2);
                    if (end >= 0) {
                        String target = s.substring(close + 2, end).strip();
                        int sp = target.indexOf(' ');
                        if (sp >= 0) target = target.substring(0, sp); // drop a "title"
                        if (target.startsWith("<") && target.endsWith(">")) target = target.substring(1, target.length() - 1);
                        flush(text, style, url, out);
                        String label = s.substring(open + 1, close);
                        inline(label.isEmpty() ? target : label, style, target, out);
                        i = end + 1;
                        continue;
                    }
                }
            }
            if (c == '<' && url == null) {
                int end = s.indexOf('>', i + 1);
                if (end > 0) {
                    String inner = s.substring(i + 1, end);
                    if (inner.matches("(https?|mailto):[^\\s<>]+")) {
                        flush(text, style, url, out);
                        out.add(new Span(inner, style, inner));
                        i = end + 1;
                        continue;
                    }
                }
            }
            if ((c == 'h') && url == null && (i == 0 || !Character.isLetterOrDigit(s.charAt(i - 1)))) {
                Matcher m = URL.matcher(s).region(i, n);
                if (m.lookingAt()) {
                    String u = m.group();
                    while (!u.isEmpty() && ".,;:!?)]'\"*_".indexOf(u.charAt(u.length() - 1)) >= 0
                            && !(u.endsWith(")") && u.chars().filter(ch -> ch == '(').count() >= u.chars().filter(ch -> ch == ')').count()))
                        u = u.substring(0, u.length() - 1);
                    flush(text, style, url, out);
                    out.add(new Span(u, style, u));
                    i += u.length();
                    continue;
                }
            }
            if (c == '*' || c == '_' || c == '~') {
                int run = runLength(s, i, c);
                int len = c == '~' ? 2 : Math.min(run, 3);
                boolean leftFlanking = i + run < n && !Character.isWhitespace(s.charAt(i + run));
                boolean intraword = c == '_' && i > 0 && Character.isLetterOrDigit(s.charAt(i - 1));
                if ((c != '~' || run == 2) && leftFlanking && !intraword) {
                    int close = closing(s, i + len, c, len);
                    if (close >= 0) {
                        flush(text, style, url, out);
                        int add = c == '~' ? Span.STRIKE : len == 1 ? Span.ITALIC : len == 2 ? Span.BOLD : Span.BOLD | Span.ITALIC;
                        inline(s.substring(i + len, close), style | add, url, out);
                        i = close + len;
                        continue;
                    }
                }
                text.append(s, i, i + run);
                i += run;
                continue;
            }
            text.append(c);
            i++;
        }
        flush(text, style, url, out);
    }

    private static void flush(StringBuilder text, int style, String url, List<Span> out) {
        if (!text.isEmpty()) out.add(new Span(text.toString(), style, url));
        text.setLength(0);
    }

    private static int runLength(String s, int i, char c) {
        int j = i;
        while (j < s.length() && s.charAt(j) == c) j++;
        return j - i;
    }

    /** The start of the next run of exactly {@code len} {@code c}s at or after {@code from}, or -1. */
    private static int findRun(String s, int from, char c, int len) {
        for (int i = from; i < s.length(); ) {
            if (s.charAt(i) == c) {
                int r = runLength(s, i, c);
                if (r == len) return i;
                i += r;
            } else i++;
        }
        return -1;
    }

    /** A closing emphasis delimiter: {@code len} {@code c}s not preceded by whitespace (skipping code spans). */
    private static int closing(String s, int from, char c, int len) {
        for (int i = from; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\') { i++; continue; }
            if (ch == '`') {
                int run = runLength(s, i, '`'), close = findRun(s, i + run, '`', run);
                if (close >= 0) { i = close + run - 1; continue; }
            }
            if (ch != c) continue;
            int run = runLength(s, i, c);
            boolean rightFlanking = i > from && !Character.isWhitespace(s.charAt(i - 1));
            boolean intraword = c == '_' && i + run < s.length() && Character.isLetterOrDigit(s.charAt(i + run));
            if (run >= len && rightFlanking && !intraword) {
                // for "**bold*italic***"-style nesting, prefer the run's end
                return run > len && len < 3 ? i + run - len : i;
            }
            i += run - 1;
        }
        return -1;
    }

    private static int matchBracket(String s, int open) {
        int depth = 0;
        for (int i = open; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\') { i++; continue; }
            if (ch == '[') depth++;
            else if (ch == ']' && --depth == 0) return i;
        }
        return -1;
    }

    private static List<Span> merge(List<Span> spans) {
        List<Span> out = new ArrayList<>();
        for (Span sp : spans) {
            if (sp.text().isEmpty()) continue;
            if (!out.isEmpty()) {
                Span last = out.getLast();
                if (last.style() == sp.style() && java.util.Objects.equals(last.url(), sp.url())) {
                    out.set(out.size() - 1, new Span(last.text() + sp.text(), sp.style(), sp.url()));
                    continue;
                }
            }
            out.add(sp);
        }
        return out;
    }

    /**
     * The words of a document without Markdown syntax, one block per paragraph, e.g. for reading aloud. Code blocks
     * are left out; list items and table cells become sentences.
     */
    public static String plainText(List<Block> blocks) {
        StringBuilder b = new StringBuilder();
        for (Block bl : blocks) {
            String part = switch (bl) {
                case Heading h -> sentence(plain(h.text()));
                case Paragraph p -> plain(p.text());
                case Code c -> "";
                case Quote q -> plainText(q.blocks());
                case ListBlock l -> {
                    StringBuilder items = new StringBuilder();
                    for (List<Block> item : l.items()) items.append(sentence(plainText(item).strip())).append('\n');
                    yield items.toString().strip();
                }
                case Rule r -> "";
                case Table t -> {
                    StringBuilder rows = new StringBuilder(sentence(String.join(", ", t.header().stream().map(Markdown::plain).toList())));
                    for (List<List<Span>> row : t.rows()) rows.append('\n').append(sentence(String.join(", ", row.stream().map(Markdown::plain).toList())));
                    yield rows.toString();
                }
            };
            if (part.isBlank()) continue;
            if (!b.isEmpty()) b.append("\n\n");
            b.append(part.strip());
        }
        return b.toString();
    }

    /** Ends with a full stop unless it already ends a sentence, so speech pauses between items. */
    private static String sentence(String s) {
        if (s.isEmpty() || ".!?:;".indexOf(s.charAt(s.length() - 1)) >= 0) return s;
        return s + ".";
    }

    /** The plain text of some spans. */
    public static String plain(List<Span> spans) {
        StringBuilder b = new StringBuilder();
        for (Span sp : spans) b.append(sp.text());
        return b.toString();
    }
}
