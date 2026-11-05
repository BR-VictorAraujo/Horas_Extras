package horasextras.model;

import horasextras.json.JsonMap;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Categoria (tipo) de hora extra: "Hora extra 50%", "Hora extra 100%" ou qualquer outra criada pelo usuário
 * (sobreaviso, viagem, plantão...). O percentual é informativo e usado nos totais "equivalentes".
 */
public class Category {
    /** Sugerida automaticamente para dias comuns. */
    public static final String AUTO_WEEKDAY = "WEEKDAY";
    /** Sugerida automaticamente para domingos e feriados. */
    public static final String AUTO_HOLIDAY = "HOLIDAY";

    public long id;
    public String name = "";
    /** Adicional em percentual (50, 100...). */
    public int rate;
    public String color = "#129e43";
    public boolean active = true;
    /** {@link #AUTO_WEEKDAY}, {@link #AUTO_HOLIDAY} ou vazio. */
    public String auto = "";

    public static Category of(long id, String name, int rate, String color, String auto) {
        Category c = new Category();
        c.id = id;
        c.name = name;
        c.rate = rate;
        c.color = color;
        c.auto = auto;
        return c;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("rate", rate);
        m.put("color", color);
        m.put("active", active);
        m.put("auto", auto);
        return m;
    }

    public static Category fromMap(Map<String, Object> m) {
        Category c = new Category();
        c.id = JsonMap.lng(m, "id");
        c.name = JsonMap.str(m, "name");
        c.rate = JsonMap.integer(m, "rate", 0);
        c.color = JsonMap.str(m, "color");
        if (c.color.isEmpty()) c.color = "#129e43";
        c.active = JsonMap.bool(m, "active", true);
        c.auto = JsonMap.str(m, "auto");
        return c;
    }
}
