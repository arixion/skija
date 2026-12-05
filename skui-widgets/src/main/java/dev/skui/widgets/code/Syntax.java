package dev.skui.widgets.code;

import dev.skui.core.theme.Theme;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Syntax highlighting for source code, in pure Java: splits code into coloured tokens (keywords, strings,
 * comments, numbers, types, …) for the common languages. It is a fast lexer, not a parser: good for showing code,
 * never used to understand it. Code in an unknown language gets no tokens.
 */
public final class Syntax {
    private Syntax() {}

    public enum Kind { KEYWORD, TYPE, STRING, NUMBER, COMMENT, ANNOTATION, FUNCTION, CONSTANT, TAG, ATTRIBUTE, VARIABLE, INSERTED, DELETED, META }

    /** {@code [start, end)} of the code is a {@code kind}. */
    public record Token(int start, int end, Kind kind) {}

    // ---- colours ------------------------------------------------------------------------------------

    /** The colour for a kind of token in a theme (GitHub's code colours, light and dark). */
    public static int color(Kind k, Theme t) {
        return t.isDark() ? switch (k) {
            case KEYWORD -> 0xFFFF7B72;
            case TYPE, VARIABLE -> 0xFFFFA657;
            case STRING -> 0xFFA5D6FF;
            case NUMBER, CONSTANT, ATTRIBUTE -> 0xFF79C0FF;
            case COMMENT -> 0xFF8B949E;
            case ANNOTATION, FUNCTION, META -> 0xFFD2A8FF;
            case TAG, INSERTED -> 0xFF7EE787;
            case DELETED -> 0xFFFFA198;
        } : switch (k) {
            case KEYWORD -> 0xFFCF222E;
            case TYPE, VARIABLE -> 0xFF953800;
            case STRING -> 0xFF0A3069;
            case NUMBER, CONSTANT, ATTRIBUTE -> 0xFF0550AE;
            case COMMENT -> 0xFF6E7781;
            case ANNOTATION, FUNCTION, META -> 0xFF8250DF;
            case TAG, INSERTED -> 0xFF116329;
            case DELETED -> 0xFF82071E;
        };
    }

    /** Comments are drawn in italics. */
    public static boolean italic(Kind k) { return k == Kind.COMMENT; }

    // ---- languages ----------------------------------------------------------------------------------

    /** How a C-like (or Python-like, …) language looks to the lexer. */
    private record Lang(Set<String> keywords, Set<String> types, Set<String> constants, String[] lineComments,
                        String[][] blockComments, String quotes, boolean tripleQuotes, boolean capitalizedTypes,
                        boolean annotations, boolean dollarVars, boolean ignoreCase, boolean keysBeforeColon) {}

    private static Set<String> words(String s) { return Set.of(s.trim().split("\\s+")); }

    private static final String[][] C_BLOCK = {{"/*", "*/"}};
    private static final String[] SLASHES = {"//"}, HASH = {"#"}, NONE = {};

    private static final Lang JAVA = new Lang(words("""
            abstract assert break case catch class const continue default do else enum extends final finally for goto if
            implements import instanceof interface native new package private protected public return static strictfp super
            switch synchronized this throw throws transient try volatile while var record sealed permits non-sealed yield
            module requires exports opens uses provides with to transitive"""),
            words("boolean byte char double float int long short void"), words("true false null"),
            SLASHES, C_BLOCK, "\"'", true, true, true, false, false, false);
    private static final Lang KOTLIN = new Lang(words("""
            as break class continue do else for fun if in interface is null object package return super this throw try
            typealias typeof val var when while by catch constructor delegate dynamic field file finally get import init
            param property receiver set setparam where actual abstract annotation companion const crossinline data enum
            expect external final infix inline inner internal lateinit noinline open operator out override private protected
            public reified sealed suspend tailrec vararg"""),
            words("Unit Int Long Short Byte Double Float Boolean Char String Any Nothing"), words("true false null"),
            SLASHES, C_BLOCK, "\"'", true, true, true, true, false, false);
    private static final Lang GROOVY = new Lang(words("""
            abstract as assert break case catch class const continue def default do else enum extends final finally for
            goto if implements import in instanceof interface new package private protected public return static super
            switch this throw throws trait try var while plugins dependencies repositories"""),
            words("boolean byte char double float int long short void"), words("true false null"),
            SLASHES, C_BLOCK, "\"'", true, true, true, true, false, false);
    private static final Lang SCALA = new Lang(words("""
            abstract case catch class def do else extends final finally for forSome if implicit import lazy match new
            object override package private protected return sealed super this throw trait try type val var while with
            yield given using enum then export"""), Set.of(), words("true false null"),
            SLASHES, C_BLOCK, "\"'", true, true, true, true, false, false);
    private static final Lang C = new Lang(words("""
            auto break case const continue default do else enum extern for goto if inline register restrict return sizeof
            static struct switch typedef union volatile while alignas alignof class namespace template typename using
            virtual public private protected friend operator new delete this throw try catch noexcept constexpr nullptr
            explicit override final mutable static_cast dynamic_cast reinterpret_cast const_cast decltype concept requires
            co_await co_return co_yield export import module"""),
            words("""
            bool char double float int long short signed unsigned void size_t int8_t int16_t int32_t int64_t uint8_t
            uint16_t uint32_t uint64_t wchar_t"""), words("true false NULL nullptr"),
            SLASHES, C_BLOCK, "\"'", false, true, false, false, false, false);
    private static final Lang CSHARP = new Lang(words("""
            abstract as base break case catch checked class const continue default delegate do else enum event explicit
            extern finally fixed for foreach goto if implicit in interface internal is lock namespace new operator out
            override params private protected public readonly ref return sealed sizeof stackalloc static struct switch this
            throw try typeof unchecked unsafe using virtual volatile while var async await get set init record yield where"""),
            words("bool byte char decimal double float int long object sbyte short string uint ulong ushort void dynamic"),
            words("true false null"), SLASHES, C_BLOCK, "\"'", true, true, false, false, false, false);
    private static final Lang GO = new Lang(words("""
            break case chan const continue default defer else fallthrough for func go goto if import interface map package
            range return select struct switch type var"""),
            words("""
            bool byte complex64 complex128 error float32 float64 int int8 int16 int32 int64 rune string uint uint8 uint16
            uint32 uint64 uintptr any"""), words("true false nil iota"),
            SLASHES, C_BLOCK, "\"'`", false, true, false, false, false, false);
    private static final Lang RUST = new Lang(words("""
            as async await break const continue crate dyn else enum extern fn for if impl in let loop match mod move mut
            pub ref return self Self static struct super trait type unsafe use where while"""),
            words("bool char f32 f64 i8 i16 i32 i64 i128 isize str u8 u16 u32 u64 u128 usize String Vec Option Result Box"),
            words("true false None Some Ok Err"), SLASHES, C_BLOCK, "\"'", false, true, false, false, false, false);
    private static final Lang SWIFT = new Lang(words("""
            associatedtype class deinit enum extension fileprivate func import init inout internal let open operator private
            protocol public rethrows static struct subscript typealias var break case continue default defer do else
            fallthrough for guard if in repeat return switch where while as catch is super self Self throw throws try
            async await some any"""), Set.of(), words("true false nil"),
            SLASHES, C_BLOCK, "\"", true, true, true, false, false, false);
    private static final Lang JS = new Lang(words("""
            async await break case catch class const continue debugger default delete do else export extends finally for
            from function get if import in instanceof let new of return set static super switch this throw try typeof var
            void while with yield as implements interface package private protected public type enum declare namespace
            abstract readonly keyof infer satisfies"""),
            words("string number boolean any unknown never object symbol bigint"),
            words("true false null undefined NaN Infinity"), SLASHES, C_BLOCK, "\"'`", false, true, true, false, false, false);
    private static final Lang PYTHON = new Lang(words("""
            and as assert async await break class continue def del elif else except finally for from global if import in
            is lambda nonlocal not or pass raise return try while with yield match case"""),
            words("int float str bool list dict set tuple bytes object type complex frozenset"),
            words("True False None self cls"), HASH, new String[0][], "\"'", true, true, true, false, false, false);
    private static final Lang RUBY = new Lang(words("""
            alias and begin break case class def defined do else elsif end ensure for if in module next not or redo rescue
            retry return self super then undef unless until when while yield require attr_accessor attr_reader private"""),
            Set.of(), words("true false nil"), HASH, new String[0][], "\"'`", false, true, false, false, false, false);
    private static final Lang PHP = new Lang(words("""
            abstract and array as break callable case catch class clone const continue declare default do echo else elseif
            empty enddeclare endfor endforeach endif endswitch endwhile extends final finally fn for foreach function global
            goto if implements include instanceof insteadof interface isset list match namespace new or print private
            protected public readonly require return static switch throw trait try unset use var while yield"""),
            words("int float string bool void mixed"), words("true false null TRUE FALSE NULL"),
            new String[]{"//", "#"}, C_BLOCK, "\"'", false, true, false, true, true, false);
    private static final Lang LUA = new Lang(words("""
            and break do else elseif end for function goto if in local not or repeat return then until while"""),
            Set.of(), words("true false nil"), new String[]{"--"}, new String[][]{{"--[[", "]]"}}, "\"'", false, false, false, false, false, false);
    private static final Lang SHELL = new Lang(words("""
            if then else elif fi for while until do done case esac function in return export local readonly declare unset
            shift exit break continue source alias set"""),
            Set.of(), words("true false"), HASH, new String[0][], "\"'", false, false, false, true, false, false);
    private static final Lang POWERSHELL = new Lang(words("""
            begin break catch class continue data define do dynamicparam else elseif end exit filter finally for foreach
            from function if in param process return switch throw trap try until using var while"""),
            Set.of(), words("$true $false $null"), HASH, new String[][]{{"<#", "#>"}}, "\"'", false, false, false, true, true, false);
    private static final Lang SQL = new Lang(words("""
            select from where and or not in is null as join inner left right full outer cross on group by order having
            limit offset insert into values update set delete create table view index drop alter add column primary key
            foreign references unique default check constraint distinct union all case when then else end exists between
            like ilike asc desc with returning begin commit rollback transaction grant revoke if replace cascade database
            schema trigger procedure function returns language"""),
            words("""
            int integer bigint smallint tinyint serial bigserial real double float numeric decimal varchar char text
            boolean bool date time timestamp timestamptz interval json jsonb uuid blob bytea"""),
            words("true false null"), new String[]{"--"}, C_BLOCK, "'\"`", false, false, false, false, true, false);
    private static final Lang JSON = new Lang(Set.of(), Set.of(), words("true false null"),
            SLASHES, C_BLOCK, "\"", false, false, false, false, false, true);
    private static final Lang CSS = new Lang(words("!important"), Set.of(), Set.of(),
            NONE, C_BLOCK, "\"'", false, false, true, false, false, true);
    private static final Lang DOCKER = new Lang(words("""
            FROM AS RUN CMD LABEL MAINTAINER EXPOSE ENV ADD COPY ENTRYPOINT VOLUME USER WORKDIR ARG ONBUILD STOPSIGNAL
            HEALTHCHECK SHELL"""), Set.of(), Set.of(), HASH, new String[0][], "\"'", false, false, false, true, true, false);
    private static final Lang MAKE = new Lang(words("ifeq ifneq ifdef ifndef else endif include define endef export override .PHONY"),
            Set.of(), Set.of(), HASH, new String[0][], "\"'", false, false, false, true, false, false);

    private enum Special { YAML, INI, MARKUP, DIFF }

    private static final Map<String, Object> LANGS = new HashMap<>();

    private static void lang(Object l, String... names) { for (String n : names) LANGS.put(n, l); }

    static {
        lang(JAVA, "java", "jsh");
        lang(KOTLIN, "kotlin", "kt", "kts");
        lang(GROOVY, "groovy", "gradle");
        lang(SCALA, "scala", "sc");
        lang(C, "c", "h", "cpp", "c++", "cc", "cxx", "hpp", "hh", "hxx", "objc", "objective-c", "m", "mm", "cuda", "cu", "arduino", "ino");
        lang(CSHARP, "csharp", "cs", "c#");
        lang(GO, "go", "golang");
        lang(RUST, "rust", "rs");
        lang(SWIFT, "swift");
        lang(JS, "javascript", "js", "jsx", "mjs", "cjs", "typescript", "ts", "tsx", "mts", "node", "dart", "vue", "svelte");
        lang(PYTHON, "python", "py", "python3", "py3", "pyi", "gyp", "starlark", "bzl");
        lang(RUBY, "ruby", "rb", "gemspec", "rake");
        lang(PHP, "php");
        lang(LUA, "lua");
        lang(SHELL, "bash", "sh", "shell", "zsh", "fish", "ksh", "console", "shellsession", "terminal", "env", "dotenv");
        lang(POWERSHELL, "powershell", "ps1", "pwsh", "ps");
        lang(SQL, "sql", "mysql", "postgres", "postgresql", "psql", "sqlite", "plsql");
        lang(JSON, "json", "jsonc", "json5", "geojson", "jsonl", "ipynb");
        lang(CSS, "css", "scss", "sass", "less");
        lang(DOCKER, "dockerfile", "docker", "containerfile");
        lang(MAKE, "makefile", "make", "mk", "cmake");
        lang(Special.YAML, "yaml", "yml");
        lang(Special.INI, "ini", "toml", "properties", "cfg", "conf", "editorconfig", "gitconfig");
        lang(Special.MARKUP, "xml", "html", "htm", "xhtml", "svg", "plist", "xsd", "xsl", "pom", "csproj", "fxml", "vue-html");
        lang(Special.DIFF, "diff", "patch", "udiff");
    }

    /** True if code in this language (a fence's info string, like "java" or "ts") is highlighted. */
    public static boolean supports(String language) { return language != null && LANGS.containsKey(normalize(language)); }

    private static final Map<String, String> NAMES = Map.ofEntries(
            Map.entry("java", "Java"), Map.entry("kotlin", "Kotlin"), Map.entry("kt", "Kotlin"), Map.entry("kts", "Kotlin"),
            Map.entry("groovy", "Groovy"), Map.entry("gradle", "Gradle"), Map.entry("scala", "Scala"),
            Map.entry("js", "JavaScript"), Map.entry("javascript", "JavaScript"), Map.entry("jsx", "JSX"), Map.entry("mjs", "JavaScript"),
            Map.entry("ts", "TypeScript"), Map.entry("typescript", "TypeScript"), Map.entry("tsx", "TSX"),
            Map.entry("py", "Python"), Map.entry("python", "Python"), Map.entry("python3", "Python"),
            Map.entry("sh", "Shell"), Map.entry("shell", "Shell"), Map.entry("bash", "Bash"), Map.entry("zsh", "Zsh"),
            Map.entry("console", "Terminal"), Map.entry("terminal", "Terminal"), Map.entry("shell-session", "Terminal"),
            Map.entry("ps1", "PowerShell"), Map.entry("powershell", "PowerShell"), Map.entry("pwsh", "PowerShell"),
            Map.entry("bat", "Batch"), Map.entry("cmd", "Batch"),
            Map.entry("c", "C"), Map.entry("h", "C"), Map.entry("cpp", "C++"), Map.entry("c++", "C++"), Map.entry("cc", "C++"), Map.entry("hpp", "C++"),
            Map.entry("cs", "C#"), Map.entry("csharp", "C#"), Map.entry("go", "Go"), Map.entry("golang", "Go"),
            Map.entry("rs", "Rust"), Map.entry("rust", "Rust"), Map.entry("swift", "Swift"), Map.entry("dart", "Dart"),
            Map.entry("rb", "Ruby"), Map.entry("ruby", "Ruby"), Map.entry("php", "PHP"), Map.entry("lua", "Lua"), Map.entry("r", "R"),
            Map.entry("sql", "SQL"), Map.entry("json", "JSON"), Map.entry("jsonc", "JSON"), Map.entry("yaml", "YAML"), Map.entry("yml", "YAML"),
            Map.entry("toml", "TOML"), Map.entry("ini", "INI"), Map.entry("properties", "Properties"),
            Map.entry("xml", "XML"), Map.entry("html", "HTML"), Map.entry("htm", "HTML"), Map.entry("svg", "SVG"),
            Map.entry("css", "CSS"), Map.entry("scss", "SCSS"), Map.entry("md", "Markdown"), Map.entry("markdown", "Markdown"),
            Map.entry("diff", "Diff"), Map.entry("patch", "Diff"), Map.entry("dockerfile", "Dockerfile"), Map.entry("makefile", "Makefile"),
            Map.entry("text", "Text"), Map.entry("txt", "Text"), Map.entry("plaintext", "Text"));

    /** A readable name for a fence's language ("py" → "Python", "ts" → "TypeScript"); "Text" when there is none. */
    public static String displayName(String language) {
        if (language == null || language.isBlank()) return "Text";
        String l = normalize(language);
        String n = NAMES.get(l);
        return n != null ? n : Character.toUpperCase(l.charAt(0)) + l.substring(1);
    }

    private static String normalize(String language) {
        String l = language.strip().toLowerCase(Locale.ROOT);
        if (l.startsWith("{.") && l.endsWith("}")) l = l.substring(2, l.length() - 1); // {.java}
        if (l.startsWith("language-")) l = l.substring(9);
        int comma = l.indexOf(',');
        return comma > 0 ? l.substring(0, comma) : l;
    }

    /** The language for a file name ("Main.java" → "java", "Dockerfile" → "dockerfile"), or null. */
    public static String languageForFile(String fileName) {
        if (fileName == null) return null;
        String n = fileName.substring(fileName.replace('\\', '/').lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        if (n.equals("dockerfile") || n.startsWith("dockerfile.") || n.equals("containerfile")) return "dockerfile";
        if (n.equals("makefile") || n.equals("gnumakefile") || n.equals("cmakelists.txt")) return "makefile";
        if (n.equals(".gitconfig") || n.equals(".editorconfig")) return "ini";
        if (n.equals(".env") || n.startsWith(".env.") || n.equals(".bashrc") || n.equals(".zshrc") || n.equals(".profile") || n.equals("gradlew")) return "bash";
        int dot = n.lastIndexOf('.');
        if (dot < 0) return null;
        String ext = n.substring(dot + 1);
        return LANGS.containsKey(ext) ? ext : null;
    }

    // ---- highlighting -------------------------------------------------------------------------------

    /** The tokens of {@code code} in a language, in order and not overlapping; none for unknown languages. */
    public static List<Token> highlight(String code, String language) {
        if (code == null || code.isEmpty() || language == null) return List.of();
        Object l = LANGS.get(normalize(language));
        if (l == null) return List.of();
        List<Token> out = new ArrayList<>();
        switch (l) {
            case Lang lang -> lex(code, lang, out);
            case Special s when s == Special.YAML -> yaml(code, out);
            case Special s when s == Special.INI -> ini(code, out);
            case Special s when s == Special.MARKUP -> markup(code, out);
            case Special s when s == Special.DIFF -> diff(code, out);
            default -> {}
        }
        return out;
    }

    private static final Pattern NUMBER = Pattern.compile(
            "0[xX][0-9a-fA-F_]+[uUlLnN]*|0[bB][01_]+[uUlLnN]*|(?:\\d[\\d_]*(?:\\.\\d[\\d_]*)?|\\.\\d[\\d_]*)(?:[eE][+-]?\\d+)?[a-zA-Z%]*");

    private static boolean identStart(char c) { return Character.isLetter(c) || c == '_'; }

    private static boolean identPart(char c) { return Character.isLetterOrDigit(c) || c == '_'; }

    /** The generic lexer for C-like, Python-like and shell-like languages. */
    private static void lex(String s, Lang l, List<Token> out) {
        int n = s.length(), i = 0;
        Matcher num = NUMBER.matcher(s);
        boolean lineStart = true;
        while (i < n) {
            char c = s.charAt(i);
            if (c == '\n') { i++; lineStart = true; continue; }
            if (c == ' ' || c == '\t' || c == '\r') { i++; continue; }
            boolean atLineStart = lineStart;
            lineStart = false;

            // comments
            String[] block = startsWithAny(s, i, l.blockComments());
            if (block != null) {
                int end = s.indexOf(block[1], i + block[0].length());
                end = end < 0 ? n : end + block[1].length();
                out.add(new Token(i, end, Kind.COMMENT));
                i = end;
                continue;
            }
            if (lineComment(s, i, l)) {
                int end = lineEnd(s, i);
                out.add(new Token(i, end, Kind.COMMENT));
                i = end;
                continue;
            }
            // strings
            if (l.quotes().indexOf(c) >= 0) {
                int end = string(s, i, c, l);
                if (end > i) {
                    if (l.keysBeforeColon() && nextNonSpace(s, end) == ':') out.add(new Token(i, end, Kind.ATTRIBUTE));
                    else out.add(new Token(i, end, Kind.STRING));
                    i = end;
                    continue;
                }
                i++;
                continue;
            }
            // numbers (not inside identifiers)
            if ((Character.isDigit(c) || c == '.' && i + 1 < n && Character.isDigit(s.charAt(i + 1)))
                    && (i == 0 || !identPart(s.charAt(i - 1))) && num.region(i, n).lookingAt()) {
                if (l == CSS && c != '.' && i > 0 && s.charAt(i - 1) == '#') { i = num.end(); continue; }
                out.add(new Token(i, num.end(), Kind.NUMBER));
                i = num.end();
                continue;
            }
            if (l == CSS && c == '#' && i + 1 < n && isHex(s, i + 1)) {
                int j = i + 1;
                while (j < n && Character.digit(s.charAt(j), 16) >= 0) j++;
                if (j - i == 4 || j - i == 5 || j - i == 7 || j - i == 9) { out.add(new Token(i, j, Kind.NUMBER)); i = j; continue; }
            }
            // annotations / decorators / CSS at-rules
            if (c == '@' && l.annotations() && i + 1 < n && identStart(s.charAt(i + 1))) {
                int j = i + 1;
                while (j < n && (identPart(s.charAt(j)) || s.charAt(j) == '.' || s.charAt(j) == '-')) j++;
                out.add(new Token(i, j, l == CSS ? Kind.KEYWORD : Kind.ANNOTATION));
                i = j;
                continue;
            }
            // variables
            if (c == '$' && l.dollarVars() && i + 1 < n) {
                int j = i + 1;
                char d = s.charAt(j);
                if (d == '{') { int e = s.indexOf('}', j); j = e < 0 ? lineEnd(s, j) : e + 1; }
                else if (d == '(' ) { i++; continue; }
                else if (identStart(d)) { while (j < n && identPart(s.charAt(j))) j++; }
                else if (Character.isDigit(d) || "@#?$!*-".indexOf(d) >= 0) j++;
                else { i++; continue; }
                String name = s.substring(i, j);
                out.add(new Token(i, j, l.constants().contains(name.toLowerCase(Locale.ROOT)) ? Kind.CONSTANT : Kind.VARIABLE));
                i = j;
                continue;
            }
            // words
            if (identStart(c) || (l == CSS && c == '-' && i + 1 < n && identStart(s.charAt(i + 1)))) {
                int j = i + 1;
                while (j < n && (identPart(s.charAt(j)) || (l == CSS || l == SHELL) && s.charAt(j) == '-' && j + 1 < n && identPart(s.charAt(j + 1)))) j++;
                if (i > 0 && s.charAt(i - 1) == '!' && l == CSS) { i = j; continue; }
                String w = s.substring(i, j);
                Kind k = classify(w, l, s, j, atLineStart);
                if (k != null) out.add(new Token(i, j, k));
                i = j;
                continue;
            }
            if (l == CSS && c == '!' && s.startsWith("!important", i)) { out.add(new Token(i, i + 10, Kind.KEYWORD)); i += 10; continue; }
            i++;
        }
    }

    private static Kind classify(String w, Lang l, String s, int end, boolean atLineStart) {
        String key = l.ignoreCase() ? w.toLowerCase(Locale.ROOT) : w;
        if (l == DOCKER) return atLineStart && l.keywords().contains(w.toUpperCase(Locale.ROOT)) ? Kind.KEYWORD : null;
        if (l.keywords().contains(key) || l.ignoreCase() && l.keywords().contains(w)) {
            if (l == SHELL && !atLineStart && nextNonSpace(s, end) == '=') return null;
            return Kind.KEYWORD;
        }
        if (l.constants().contains(key) || l.constants().contains(w)) return Kind.CONSTANT;
        if (l.types().contains(key) || l.types().contains(w)) return Kind.TYPE;
        char next = nextNonSpace(s, end);
        if (l.keysBeforeColon() && next == ':') return Kind.ATTRIBUTE;
        if (l == CSS) return null;
        if (next == '(' || (l == RUST && end < s.length() && s.charAt(end) == '!')) return Kind.FUNCTION;
        if (l == SHELL || l == MAKE || l == POWERSHELL) return null;
        if (w.length() > 1 && w.equals(w.toUpperCase(Locale.ROOT)) && w.chars().anyMatch(Character::isLetter)) return Kind.CONSTANT;
        if (l.capitalizedTypes() && Character.isUpperCase(w.charAt(0)) && w.chars().anyMatch(Character::isLowerCase)) return Kind.TYPE;
        return null;
    }

    private static boolean isHex(String s, int i) { return Character.digit(s.charAt(i), 16) >= 0; }

    private static String[] startsWithAny(String s, int i, String[][] pairs) {
        for (String[] p : pairs) if (s.startsWith(p[0], i)) return p;
        return null;
    }

    private static boolean lineComment(String s, int i, Lang l) {
        for (String p : l.lineComments()) {
            if (!s.startsWith(p, i)) continue;
            if (p.equals("#") && (l == SHELL || l == MAKE || l == DOCKER || l == POWERSHELL)) {
                // "#" starts a comment only at a word boundary (not in $#, a#b)
                return i == 0 || Character.isWhitespace(s.charAt(i - 1)) || s.charAt(i - 1) == ';';
            }
            if (p.equals("#") && l == PHP && i + 1 < s.length() && s.charAt(i + 1) == '[') return false; // attributes
            if (p.equals("--") && l == LUA && s.startsWith("--[[", i)) return false;
            return true;
        }
        return false;
    }

    /** The end of a string starting at {@code i}, or {@code i} if it isn't one (a lone apostrophe). */
    private static int string(String s, int i, char q, Lang l) {
        int n = s.length();
        if (l.tripleQuotes() && s.startsWith("" + q + q + q, i)) {
            int end = s.indexOf("" + q + q + q, i + 3);
            return end < 0 ? n : end + 3;
        }
        // in languages where ' quotes one character, 'a followed by anything but ' is a lifetime or label, not a char
        if (q == '\'' && CHAR_QUOTES.contains(l) && i + 2 < n && identStart(s.charAt(i + 1)) && s.charAt(i + 2) != '\'') return i;
        boolean multiLine = q == '`' || (l == SHELL || l == POWERSHELL) && q != '`';
        boolean rawShell = q == '\'' && (l == SHELL || l == SQL || l == POWERSHELL);
        int j = i + 1;
        while (j < n) {
            char c = s.charAt(j);
            if (c == '\\' && !rawShell) { j += 2; continue; }
            if (c == q) {
                if ((l == SQL || l == POWERSHELL) && j + 1 < n && s.charAt(j + 1) == q) { j += 2; continue; } // '' escapes
                return j + 1;
            }
            if (c == '\n' && !multiLine) break;
            j++;
        }
        // an unclosed apostrophe in a C-like language is a lifetime ('a), a generic, or prose: not a string
        if (q == '\'' && !multiLine) return i;
        return Math.min(j, n);
    }

    private static final Set<Lang> CHAR_QUOTES = Set.of(JAVA, KOTLIN, GROOVY, SCALA, C, CSHARP, GO, RUST);

    private static int lineEnd(String s, int i) {
        int e = s.indexOf('\n', i);
        return e < 0 ? s.length() : e;
    }

    private static char nextNonSpace(String s, int i) {
        while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) i++;
        return i < s.length() ? s.charAt(i) : '\0';
    }

    // ---- languages with their own shape --------------------------------------------------------------

    private static final Pattern YAML_KEY = Pattern.compile("^([ \\t]*(?:- +)*)((?:\"[^\"]*\"|'[^']*'|[^\\s#'\"{\\[][^:#]*?))[ \\t]*:(?=\\s|$)");
    private static final Set<String> YAML_CONSTANTS = words("true false null yes no on off True False Null TRUE FALSE NULL ~");

    private static void yaml(String s, List<Token> out) {
        int pos = 0;
        for (String line : s.split("\n", -1)) {
            int i = 0, n = line.length();
            Matcher m = YAML_KEY.matcher(line);
            if (line.stripLeading().startsWith("---") || line.stripLeading().startsWith("...")) {
                out.add(new Token(pos, pos + n, Kind.META));
                pos += n + 1;
                continue;
            }
            if (m.find()) {
                out.add(new Token(pos + m.start(2), pos + m.end(2), Kind.ATTRIBUTE));
                i = m.end();
            }
            valueTokens(line, i, pos, out, YAML_CONSTANTS, '#');
            pos += n + 1;
        }
    }

    private static final Pattern INI_KEY = Pattern.compile("^([ \\t]*)([^=:#;\\s\\[][^=:]*?)[ \\t]*[=:]");
    private static final Set<String> INI_CONSTANTS = words("true false yes no on off");

    private static void ini(String s, List<Token> out) {
        int pos = 0;
        for (String line : s.split("\n", -1)) {
            int n = line.length();
            String t = line.strip();
            int lead = line.indexOf(t.isEmpty() ? " " : t.substring(0, 1));
            if (t.startsWith("#") || t.startsWith(";") || t.startsWith("!")) {
                out.add(new Token(pos + Math.max(0, lead), pos + n, Kind.COMMENT));
            } else if (t.startsWith("[")) {
                out.add(new Token(pos + lead, pos + lead + t.length(), Kind.TYPE));
            } else {
                Matcher m = INI_KEY.matcher(line);
                int i = 0;
                if (m.find()) {
                    out.add(new Token(pos + m.start(2), pos + m.end(2), Kind.ATTRIBUTE));
                    i = m.end();
                }
                valueTokens(line, i, pos, out, INI_CONSTANTS, '#');
            }
            pos += n + 1;
        }
    }

    /** Strings, numbers, constants and a trailing comment in a value ("8080", "'text'", "true  # note"). */
    private static void valueTokens(String line, int i, int pos, List<Token> out, Set<String> constants, char comment) {
        int n = line.length();
        while (i < n) {
            char c = line.charAt(i);
            if (c == comment && (i == 0 || Character.isWhitespace(line.charAt(i - 1)))) { out.add(new Token(pos + i, pos + n, Kind.COMMENT)); return; }
            if (c == '"' || c == '\'') {
                int j = i + 1;
                while (j < n && line.charAt(j) != c) { if (line.charAt(j) == '\\' && c == '"') j++; j++; }
                j = Math.min(n, j + 1);
                out.add(new Token(pos + i, pos + j, Kind.STRING));
                i = j;
                continue;
            }
            if (!Character.isWhitespace(c) && (i == 0 || Character.isWhitespace(line.charAt(i - 1)) || ",[{:".indexOf(line.charAt(i - 1)) >= 0)) {
                int j = i;
                while (j < n && !Character.isWhitespace(line.charAt(j)) && ",]}".indexOf(line.charAt(j)) < 0) j++;
                String w = line.substring(i, j);
                if (constants.contains(w)) out.add(new Token(pos + i, pos + j, Kind.CONSTANT));
                else if (w.matches("[-+]?(?:0x[0-9a-fA-F]+|\\d[\\d_]*(?:\\.\\d+)?(?:[eE][-+]?\\d+)?)")) out.add(new Token(pos + i, pos + j, Kind.NUMBER));
                else if (w.startsWith("&") || w.startsWith("*") && w.length() > 1) out.add(new Token(pos + i, pos + j, Kind.VARIABLE));
                i = Math.max(j, i + 1);
                continue;
            }
            i++;
        }
    }

    /** XML and HTML: comments, tags, attributes and their values, entities. */
    private static void markup(String s, List<Token> out) {
        int n = s.length(), i = 0;
        while (i < n) {
            char c = s.charAt(i);
            if (s.startsWith("<!--", i)) {
                int e = s.indexOf("-->", i + 4);
                e = e < 0 ? n : e + 3;
                out.add(new Token(i, e, Kind.COMMENT));
                i = e;
            } else if (s.startsWith("<![CDATA[", i)) {
                int e = s.indexOf("]]>", i);
                e = e < 0 ? n : e + 3;
                out.add(new Token(i, e, Kind.STRING));
                i = e;
            } else if (c == '<' && i + 1 < n && (Character.isLetter(s.charAt(i + 1)) || "/?!".indexOf(s.charAt(i + 1)) >= 0)) {
                int j = i + 1;
                if ("/?!".indexOf(s.charAt(j)) >= 0) j++;
                int nameStart = j;
                while (j < n && (Character.isLetterOrDigit(s.charAt(j)) || ":-_.".indexOf(s.charAt(j)) >= 0)) j++;
                out.add(new Token(nameStart, j, s.charAt(i + 1) == '!' || s.charAt(i + 1) == '?' ? Kind.META : Kind.TAG));
                // attributes up to the closing >
                while (j < n && s.charAt(j) != '>') {
                    char d = s.charAt(j);
                    if (d == '"' || d == '\'') {
                        int e = s.indexOf(d, j + 1);
                        e = e < 0 ? n : e + 1;
                        out.add(new Token(j, e, Kind.STRING));
                        j = e;
                    } else if (Character.isLetter(d) || d == '_' || d == ':' || d == '@') {
                        int e = j;
                        while (e < n && (Character.isLetterOrDigit(s.charAt(e)) || ":-_.@".indexOf(s.charAt(e)) >= 0)) e++;
                        out.add(new Token(j, e, Kind.ATTRIBUTE));
                        j = e;
                    } else j++;
                }
                i = Math.min(n, j + 1);
            } else if (c == '&') {
                int e = i + 1;
                while (e < n && e - i < 12 && (Character.isLetterOrDigit(s.charAt(e)) || s.charAt(e) == '#')) e++;
                if (e < n && s.charAt(e) == ';' && e > i + 1) { out.add(new Token(i, e + 1, Kind.CONSTANT)); i = e + 1; }
                else i++;
            } else i++;
        }
    }

    /** Unified diffs: added and removed lines, hunk and file headers. */
    private static void diff(String s, List<Token> out) {
        int pos = 0;
        for (String line : s.split("\n", -1)) {
            int n = line.length();
            if (n > 0) {
                Kind k = line.startsWith("+++") || line.startsWith("---") || line.startsWith("@@") || line.startsWith("diff ") || line.startsWith("index ")
                        ? Kind.META : line.startsWith("+") || line.startsWith(">") ? Kind.INSERTED : line.startsWith("-") || line.startsWith("<") ? Kind.DELETED : null;
                if (k != null) out.add(new Token(pos, pos + n, k));
            }
            pos += n + 1;
        }
    }
}
