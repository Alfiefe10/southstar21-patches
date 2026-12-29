package app.southstar21.extension.shared.compat;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Settings as one line of text, e.g. {@code v1&liquid_glass_lightweight=false&logo_name='My+music}: a
 * switch, a whole number, or words after a {@code '}. Sorted, so the same settings are the same text.
 */
final class SettingsText {
    /** Always there, so that nothing changed can be told from no text at all. */
    private static final String VERSION = "v1";

    private SettingsText() {
    }

    /** Those of {@code stored} that are settings: switches, numbers and words not in {@code leftOut}. */
    static Map<String, Object> settings(Map<String, ?> stored, Set<String> leftOut) {
        Map<String, Object> settings = new TreeMap<>();
        for (Map.Entry<String, ?> entry : stored.entrySet()) {
            Object value = entry.getValue();
            if (leftOut.contains(entry.getKey())) continue;
            if (value instanceof Boolean || value instanceof Integer || value instanceof String) {
                settings.put(entry.getKey(), value);
            }
        }
        return settings;
    }

    static String write(Map<String, ?> stored, Set<String> leftOut) throws Exception {
        StringBuilder text = new StringBuilder(VERSION);
        for (Map.Entry<String, Object> entry : settings(stored, leftOut).entrySet()) {
            Object value = entry.getValue();
            text.append('&').append(URLEncoder.encode(entry.getKey(), "UTF-8")).append('=')
                    .append(value instanceof String ? "'" + URLEncoder.encode((String) value, "UTF-8") : value);
        }
        return text.toString();
    }

    /** What {@link #write} wrote, without what can't be read. Null if it isn't such a text. */
    static Map<String, Object> read(String text, Set<String> leftOut) {
        if (text == null) return null;
        String[] parts = text.trim().split("&");
        if (!parts[0].equals(VERSION)) return null;
        Map<String, Object> values = new TreeMap<>();
        for (int i = 1; i < parts.length; i++) {
            int equals = parts[i].indexOf('=');
            if (equals < 1) continue;
            try {
                String key = URLDecoder.decode(parts[i].substring(0, equals), "UTF-8");
                String value = parts[i].substring(equals + 1);
                if (leftOut.contains(key)) continue;
                if (value.startsWith("'")) values.put(key, URLDecoder.decode(value.substring(1), "UTF-8"));
                else if (value.equals("true") || value.equals("false")) values.put(key, value.equals("true"));
                else values.put(key, Integer.parseInt(value));
            } catch (Exception ignored) {
                // Edited by hand: that one keeps its default.
            }
        }
        return values;
    }
}
