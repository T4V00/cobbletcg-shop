package dev.tcgshop.packhard;

import org.jetbrains.annotations.Nullable;

/**
 * 2.3.0: Pack Hard Mode text edits. Finds the raw value of one key in a JSON / JSON5 or TOML config file and replaces
 * only that value's characters, so comments, key order, indentation and line endings of the other mods' files stay
 * exactly as they were. Keys inside comments and strings are ignored.
 *
 * <p>Paths: JSON5 "a.b" = key b inside the object value of top-level key a; TOML "key" = top-level key (before the
 * first [table]) and "table.key" = key inside [table]. Pure (no Minecraft classes), checked by PackHardSelfTest.
 */
public final class PackHardText {
    private PackHardText() {}

    public enum Syntax { JSON5, TOML }

    private static final byte CODE = 0, STRING = 1, COMMENT = 2;

    /** Per character: code, string literal (quotes included) or comment. */
    static byte[] mask(String t, Syntax syn) {
        int n = t.length();
        byte[] m = new byte[n];
        int i = 0;
        while (i < n) {
            char c = t.charAt(i);
            if (c == '"' || c == '\'') {
                int end = stringEnd(t, i, syn);
                for (int k = i; k < end; k++) m[k] = STRING;
                i = end;
                continue;
            }
            boolean line = syn == Syntax.TOML ? c == '#' : c == '/' && i + 1 < n && t.charAt(i + 1) == '/';
            if (line) {
                while (i < n && t.charAt(i) != '\n' && t.charAt(i) != '\r') m[i++] = COMMENT;
                continue;
            }
            if (syn == Syntax.JSON5 && c == '/' && i + 1 < n && t.charAt(i + 1) == '*') {
                int end = t.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
                for (int k = i; k < end; k++) m[k] = COMMENT;
                i = end;
                continue;
            }
            i++;
        }
        return m;
    }

    /** Index just past the string literal starting at i (escapes handled; TOML strings end at the line end). */
    private static int stringEnd(String t, int i, Syntax syn) {
        char q = t.charAt(i);
        int n = t.length();
        boolean literal = syn == Syntax.TOML && q == '\''; // TOML literal strings have no escapes
        int k = i + 1;
        while (k < n) {
            char d = t.charAt(k);
            if (d == '\\' && !literal) { k += 2; continue; }
            if (d == q) return k + 1;
            if ((d == '\n' || d == '\r') && syn == Syntax.TOML) return k;
            k++;
        }
        return n;
    }

    private static boolean ident(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '$';
    }

    /** [start, end) of the raw value of path, or null when the key is not there. */
    public static int @Nullable [] find(String text, String path, Syntax syn) {
        if (text == null || path == null || path.isEmpty()) return null;
        byte[] m = mask(text, syn);
        return syn == Syntax.TOML ? findToml(text, m, path) : findJson(text, m, path);
    }

    private static int @Nullable [] findJson(String t, byte[] m, String path) {
        String[] seg = path.split("\\.");
        int from = 0, to = t.length();
        int[] span = null;
        for (int s = 0; s < seg.length; s++) {
            span = keyValue(t, m, seg[s], from, to, s + 1, ':', false);
            if (span == null) return null;
            if (s < seg.length - 1) {
                if (t.charAt(span[0]) != '{') return null;
                from = span[0] + 1;
                to = span[1] - 1;
            }
        }
        return span;
    }

    private static int @Nullable [] findToml(String t, byte[] m, String path) {
        int dot = path.lastIndexOf('.');
        String table = dot < 0 ? null : path.substring(0, dot);
        String key = dot < 0 ? path : path.substring(dot + 1);
        int from = 0, to = t.length();
        // table headers: a code '[' first on its line
        int headerStart = -1;
        for (int i = 0; i < t.length(); i++) {
            if (m[i] != CODE || t.charAt(i) != '[' || !lineStart(t, i)) continue;
            int close = t.indexOf(']', i);
            if (close < 0) break;
            String name = t.substring(i + 1, close).replace("[", "").replace("]", "").trim();
            if (table == null) { to = i; break; }
            if (headerStart >= 0) { to = i; break; }
            if (name.equals(table)) { headerStart = i; from = close + 1; }
        }
        if (table != null && headerStart < 0) return null;
        return keyValue(t, m, key, from, to, -1, '=', true);
    }

    private static boolean lineStart(String t, int i) {
        for (int k = i - 1; k >= 0; k--) {
            char c = t.charAt(k);
            if (c == '\n' || c == '\r') return true;
            if (c != ' ' && c != '\t') return false;
        }
        return true;
    }

    /**
     * Finds key (quoted or bare) followed by sep in [from, to) at bracket depth wantDepth (-1 = any, but the key must
     * be first on its line), returns its value span.
     */
    private static int @Nullable [] keyValue(String t, byte[] m, String key, int from, int to, int wantDepth, char sep, boolean firstOnLine) {
        int depth = 0;
        int n = t.length();
        for (int i = 0; i < to && i < n; i++) {
            byte k = m[i];
            char c = t.charAt(i);
            if (k == CODE && (c == '{' || c == '[') && wantDepth >= 0) { depth++; continue; }
            if (k == CODE && (c == '}' || c == ']') && wantDepth >= 0) { depth--; continue; }
            if (i < from || k == COMMENT) continue;
            if (wantDepth >= 0 && depth != wantDepth) continue;
            int after;
            if (k == STRING) {
                if (i > 0 && m[i - 1] == STRING) continue; // only at a literal's opening quote
                int end = i;
                while (end < n && m[end] == STRING) end++;
                if (end - i < 2 || !t.substring(i + 1, end - 1).equals(key)) { i = end - 1; continue; }
                after = end;
            } else {
                if (!t.startsWith(key, i) || (i > 0 && ident(t.charAt(i - 1)) && m[i - 1] == CODE)) continue;
                after = i + key.length();
                if (after < n && ident(t.charAt(after))) continue;
            }
            if (firstOnLine && !lineStart(t, i)) continue;
            int p = after;
            while (p < n && (t.charAt(p) == ' ' || t.charAt(p) == '\t' || (!firstOnLine && (t.charAt(p) == '\n' || t.charAt(p) == '\r')))) p++;
            if (p >= n || t.charAt(p) != sep || m[p] != CODE) continue;
            p++;
            while (p < n && (t.charAt(p) == ' ' || t.charAt(p) == '\t' || (!firstOnLine && (t.charAt(p) == '\n' || t.charAt(p) == '\r')))) p++;
            if (p >= n) return null;
            return new int[]{p, valueEnd(t, m, p)};
        }
        return null;
    }

    private static int valueEnd(String t, byte[] m, int p) {
        int n = t.length();
        char c = t.charAt(p);
        if (m[p] == STRING) {
            int e = p;
            while (e < n && m[e] == STRING) e++;
            // two adjacent literals cannot happen in a valid value; stop at the closing quote
            return e;
        }
        if (c == '{' || c == '[') {
            int depth = 0;
            for (int i = p; i < n; i++) {
                if (m[i] != CODE) continue;
                char d = t.charAt(i);
                if (d == '{' || d == '[') depth++;
                else if ((d == '}' || d == ']') && --depth == 0) return i + 1;
            }
            return n;
        }
        int e = p;
        while (e < n) {
            char d = t.charAt(e);
            if (m[e] == COMMENT || d == ',' || d == '\n' || d == '\r' || d == '}' || d == ']') break;
            e++;
        }
        while (e > p && (t.charAt(e - 1) == ' ' || t.charAt(e - 1) == '\t')) e--;
        return e;
    }

    /** The raw value text of path (quotes included for strings), or null. */
    public static @Nullable String get(String text, String path, Syntax syn) {
        int[] s = find(text, path, syn);
        return s == null ? null : text.substring(s[0], s[1]);
    }

    /** text with path's raw value replaced by raw (nothing else changes), or null when the key is not there. */
    public static @Nullable String set(String text, String path, String raw, Syntax syn) {
        int[] s = find(text, path, syn);
        if (s == null) return null;
        return text.substring(0, s[0]) + raw + text.substring(s[1]);
    }

    /** Syntax by file name (.toml = TOML, anything else JSON / JSON5). */
    public static Syntax syntaxOf(String fileName) {
        return fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".toml") ? Syntax.TOML : Syntax.JSON5;
    }

    /** Lowercase letters and digits only ("COBBLEVERSE - No Hunger.zip" -> "cobbleversenohungerzip"). */
    public static String squash(String name) {
        StringBuilder b = new StringBuilder(name.length());
        for (char c : name.toLowerCase(java.util.Locale.ROOT).toCharArray()) if (Character.isLetterOrDigit(c)) b.append(c);
        return b.toString();
    }

    /** True for the pack's softener datapacks (No Hunger / No Ender Dragon, zip or folder, any version suffix). */
    public static boolean softenerPack(String fileName) {
        String s = squash(fileName);
        return s.contains("nohunger") || s.contains("noenderdragon") || s.contains("nodragon");
    }
}
