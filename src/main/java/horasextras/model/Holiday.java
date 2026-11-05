package horasextras.model;

import horasextras.json.JsonMap;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** Feriado cadastrado manualmente (estadual, municipal, ponto facultativo...). */
public class Holiday {
    public long id;
    public LocalDate date;
    public String name = "";
    /** Se verdadeiro, repete todo ano no mesmo dia/mês. */
    public boolean recurring;

    public boolean matches(LocalDate d) {
        return recurring
            ? d.getMonthValue() == date.getMonthValue() && d.getDayOfMonth() == date.getDayOfMonth()
            : d.equals(date);
    }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("date", JsonMap.iso(date));
        m.put("name", name);
        m.put("recurring", recurring);
        return m;
    }

    public static Holiday fromMap(Map<String, Object> m) {
        Holiday h = new Holiday();
        h.id = JsonMap.lng(m, "id");
        h.date = JsonMap.date(m, "date");
        h.name = JsonMap.str(m, "name");
        h.recurring = JsonMap.bool(m, "recurring", false);
        return h;
    }
}
