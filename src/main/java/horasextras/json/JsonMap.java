package horasextras.json;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Leitura tipada e tolerante de campos de um objeto JSON já convertido em Map. */
public final class JsonMap {

    private JsonMap() {}

    public static String str(Map<String, Object> m, String key) {
        Object v = m.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }

    public static Long lng(Map<String, Object> m, String key) {
        Object v = m.get(key);
        if (v == null) return null;
        if (v instanceof Number n) return n.longValue();
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) return null;
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Valor numérico inválido em '" + key + "'");
        }
    }

    public static int integer(Map<String, Object> m, String key, int def) {
        Long v = lng(m, key);
        return v == null ? def : v.intValue();
    }

    public static boolean bool(Map<String, Object> m, String key, boolean def) {
        Object v = m.get(key);
        if (v == null) return def;
        if (v instanceof Boolean b) return b;
        return Boolean.parseBoolean(String.valueOf(v));
    }

    public static LocalDate date(Map<String, Object> m, String key) {
        String s = str(m, key);
        if (s.isEmpty()) return null;
        try {
            return LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Data inválida em '" + key + "'");
        }
    }

    public static LocalTime time(Map<String, Object> m, String key) {
        String s = str(m, key);
        if (s.isEmpty()) return null;
        try {
            return LocalTime.parse(s);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Horário inválido em '" + key + "'");
        }
    }

    public static LocalDateTime dateTime(Map<String, Object> m, String key) {
        String s = str(m, key);
        return s.isEmpty() ? null : LocalDateTime.parse(s);
    }

    public static List<Long> longList(Map<String, Object> m, String key) {
        List<Long> out = new ArrayList<>();
        if (m.get(key) instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Number n) out.add(n.longValue());
                else if (o != null && !String.valueOf(o).isBlank()) out.add(Long.parseLong(String.valueOf(o)));
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> objects(Map<String, Object> m, String key) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (m.get(key) instanceof List<?> l) {
            for (Object o : l) if (o instanceof Map) out.add((Map<String, Object>) o);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> object(Map<String, Object> m, String key) {
        return m.get(key) instanceof Map<?, ?> o ? (Map<String, Object>) o : null;
    }

    public static <E extends Enum<E>> E enumValue(Map<String, Object> m, String key, Class<E> type, E def) {
        String s = str(m, key);
        if (s.isEmpty()) return def;
        try {
            return Enum.valueOf(type, s.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Valor inválido em '" + key + "': " + s);
        }
    }

    public static String iso(Object temporal) {
        return temporal == null ? null : temporal.toString();
    }
}
