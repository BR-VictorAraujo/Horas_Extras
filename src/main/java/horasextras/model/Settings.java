package horasextras.model;

import horasextras.json.JsonMap;

import java.util.LinkedHashMap;
import java.util.Map;

/** Preferências pessoais. */
public class Settings {
    /** Nome exibido no cabeçalho e nos relatórios (opcional). */
    public String name = "";
    /** auto | light | dark */
    public String theme = "auto";
    /** Avisa quando o dia passa de 2h de hora extra (art. 59 da CLT). */
    public boolean dailyLimitWarning = true;
    /** Intervalo sugerido no formulário, em minutos. */
    public int defaultBreak = 0;

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        m.put("theme", theme);
        m.put("dailyLimitWarning", dailyLimitWarning);
        m.put("defaultBreak", defaultBreak);
        return m;
    }

    public static Settings fromMap(Map<String, Object> m) {
        Settings s = new Settings();
        if (m == null) return s;
        s.name = JsonMap.str(m, "name");
        String t = JsonMap.str(m, "theme");
        s.theme = t.equals("light") || t.equals("dark") ? t : "auto";
        s.dailyLimitWarning = JsonMap.bool(m, "dailyLimitWarning", true);
        s.defaultBreak = Math.max(0, JsonMap.integer(m, "defaultBreak", 0));
        return s;
    }
}
