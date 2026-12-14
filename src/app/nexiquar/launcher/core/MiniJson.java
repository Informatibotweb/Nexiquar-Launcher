package app.nexiquar.launcher.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Parser JSON minimale (niente dipendenze): oggetti, array, stringhe, numeri, booleani, null. */
public final class MiniJson {
    private final String s;
    private int pos;

    private MiniJson(String s) { this.s = s; }

    public static Object parse(String text) {
        MiniJson p = new MiniJson(text);
        p.skipWs();
        Object v = p.readValue();
        p.skipWs();
        if (p.pos != p.s.length()) throw new IllegalArgumentException("JSON: caratteri extra a " + p.pos);
        return v;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String text) {
        Object v = parse(text);
        if (!(v instanceof Map)) throw new IllegalArgumentException("JSON: atteso oggetto");
        return (Map<String, Object>) v;
    }

    private void skipWs() {
        while (pos < s.length()) {
            char c = s.charAt(pos);
            if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos++; else break;
        }
    }

    private char peek() {
        if (pos >= s.length()) throw new IllegalArgumentException("JSON: fine inattesa");
        return s.charAt(pos);
    }

    private Object readValue() {
        skipWs();
        char c = peek();
        switch (c) {
            case '{': return readObject();
            case '[': return readArray();
            case '"': return readString();
            case 't': expect("true"); return Boolean.TRUE;
            case 'f': expect("false"); return Boolean.FALSE;
            case 'n': expect("null"); return null;
            default: return readNumber();
        }
    }

    private void expect(String lit) {
        if (!s.startsWith(lit, pos)) throw new IllegalArgumentException("JSON: atteso " + lit + " a " + pos);
        pos += lit.length();
    }

    private Map<String, Object> readObject() {
        Map<String, Object> map = new LinkedHashMap<>();
        pos++; // {
        skipWs();
        if (peek() == '}') { pos++; return map; }
        while (true) {
            skipWs();
            String key = readString();
            skipWs();
            if (peek() != ':') throw new IllegalArgumentException("JSON: atteso ':' a " + pos);
            pos++;
            map.put(key, readValue());
            skipWs();
            char c = peek();
            if (c == ',') { pos++; continue; }
            if (c == '}') { pos++; return map; }
            throw new IllegalArgumentException("JSON: atteso ',' o '}' a " + pos);
        }
    }

    private List<Object> readArray() {
        List<Object> list = new ArrayList<>();
        pos++; // [
        skipWs();
        if (peek() == ']') { pos++; return list; }
        while (true) {
            list.add(readValue());
            skipWs();
            char c = peek();
            if (c == ',') { pos++; continue; }
            if (c == ']') { pos++; return list; }
            throw new IllegalArgumentException("JSON: atteso ',' o ']' a " + pos);
        }
    }

    private String readString() {
        if (peek() != '"') throw new IllegalArgumentException("JSON: attesa stringa a " + pos);
        pos++;
        StringBuilder sb = new StringBuilder();
        while (true) {
            if (pos >= s.length()) throw new IllegalArgumentException("JSON: stringa non chiusa");
            char c = s.charAt(pos++);
            if (c == '"') return sb.toString();
            if (c == '\\') {
                if (pos >= s.length()) throw new IllegalArgumentException("JSON: escape incompleto");
                char e = s.charAt(pos++);
                switch (e) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u': {
                        int cp = readHex4();
                        // Coppia surrogata UTF-16
                        if (cp >= 0xD800 && cp <= 0xDBFF && pos + 1 < s.length()
                                && s.charAt(pos) == '\\' && s.charAt(pos + 1) == 'u') {
                            pos += 2;
                            int lo = readHex4();
                            if (lo >= 0xDC00 && lo <= 0xDFFF) {
                                sb.appendCodePoint(0x10000 + ((cp - 0xD800) << 10) + (lo - 0xDC00));
                            } else {
                                sb.append((char) cp).append((char) lo);
                            }
                        } else {
                            sb.append((char) cp);
                        }
                        break;
                    }
                    default: throw new IllegalArgumentException("JSON: escape non valido \\" + e);
                }
            } else {
                sb.append(c);
            }
        }
    }

    private int readHex4() {
        if (pos + 4 > s.length()) throw new IllegalArgumentException("JSON: \\u incompleto");
        int v = Integer.parseInt(s.substring(pos, pos + 4), 16);
        pos += 4;
        return v;
    }

    private Number readNumber() {
        int start = pos;
        if (peek() == '-') pos++;
        while (pos < s.length() && "0123456789.eE+-".indexOf(s.charAt(pos)) >= 0) pos++;
        String num = s.substring(start, pos);
        try {
            if (num.indexOf('.') < 0 && num.indexOf('e') < 0 && num.indexOf('E') < 0) {
                return Long.parseLong(num);
            }
            return Double.parseDouble(num);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("JSON: numero non valido '" + num + "'");
        }
    }

    // --- Helper di accesso tipizzato ---
    public static String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v instanceof String ? (String) v : null;
    }

    public static long lng(Map<String, Object> m, String key, long def) {
        Object v = m.get(key);
        return v instanceof Number ? ((Number) v).longValue() : def;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> arr(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v instanceof List ? (List<Object>) v : new ArrayList<>();
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> obj(Object v) {
        return v instanceof Map ? (Map<String, Object>) v : null;
    }
}
