package horasextras.domain;

import horasextras.json.JsonMap;
import horasextras.model.Category;
import horasextras.model.Holiday;
import horasextras.model.Settings;
import horasextras.store.DataStore;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Preferências, categorias de hora extra e feriados. */
public class SettingsService {

    private final DataStore store;

    public SettingsService(DataStore store) {
        this.store = store;
    }

    public Settings updateSettings(Map<String, Object> in) {
        Settings s = Settings.fromMap(merge(store.settings.toMap(), in));
        if (s.name.length() > 80) throw new ApiException(422, "Nome muito longo.", Map.of("name", "Máximo de 80 caracteres."));
        if (s.defaultBreak > 240) throw new ApiException(422, "Intervalo padrão muito longo.", Map.of("defaultBreak", "Máximo de 4 horas."));
        store.settings = s;
        store.save();
        return s;
    }

    private static Map<String, Object> merge(Map<String, Object> base, Map<String, Object> in) {
        Map<String, Object> m = new LinkedHashMap<>(base);
        for (String k : base.keySet()) if (in.containsKey(k)) m.put(k, in.get(k));
        return m;
    }

    // ─── Categorias ─────────────────────────────────────────────────────────

    public List<Map<String, Object>> categories() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Category c : store.categories) {
            Map<String, Object> m = c.toMap();
            m.put("usage", store.entries.stream().filter(e -> c.id == (e.categoryId == null ? -1 : e.categoryId)).count());
            out.add(m);
        }
        return out;
    }

    public Category saveCategory(Long id, Map<String, Object> in) {
        Category c = id == null ? new Category() : store.category(id).orElseThrow(() -> ApiException.notFound("Tipo de hora extra"));
        ApiException.Errors err = new ApiException.Errors();
        String name = JsonMap.str(in, "name");
        if (name.isEmpty()) err.add("name", "Informe o nome.");
        else if (name.length() > 40) err.add("name", "Máximo de 40 caracteres.");
        else if (store.categories.stream().anyMatch(o -> o != c && o.name.equalsIgnoreCase(name)))
            err.add("name", "Já existe um tipo com este nome.");
        int rate = 0;
        try {
            rate = JsonMap.integer(in, "rate", 0);
            if (rate < 0 || rate > 500) err.add("rate", "Informe um percentual entre 0 e 500.");
        } catch (IllegalArgumentException e) { err.add("rate", "Percentual inválido."); }
        String color = JsonMap.str(in, "color");
        if (!color.matches("#[0-9a-fA-F]{6}")) color = "#129e43";
        String auto = JsonMap.str(in, "auto").toUpperCase();
        if (!auto.equals(Category.AUTO_WEEKDAY) && !auto.equals(Category.AUTO_HOLIDAY)) auto = "";
        boolean active = JsonMap.bool(in, "active", true);
        if (!active && !auto.isEmpty()) err.add("active", "Um tipo sugerido automaticamente não pode ser desativado.");
        err.throwIfAny();

        c.name = name;
        c.rate = rate;
        c.color = color.toLowerCase();
        c.active = active;
        if (!auto.isEmpty()) {
            // apenas um tipo pode ser a sugestão de cada tipo de dia
            for (Category o : store.categories) if (o != c && auto.equals(o.auto)) o.auto = "";
        }
        c.auto = auto;
        if (id == null) {
            c.id = store.nextId();
            store.categories.add(c);
        }
        store.save();
        return c;
    }

    public void deleteCategory(long id) {
        Category c = store.category(id).orElseThrow(() -> ApiException.notFound("Tipo de hora extra"));
        long used = store.entries.stream().filter(e -> e.categoryId != null && e.categoryId == id).count();
        if (used > 0)
            throw new ApiException(409, "Este tipo é usado em " + used + " lançamento(s). Desative-o em vez de excluir.");
        if (store.categories.size() == 1) throw new ApiException(409, "É preciso manter pelo menos um tipo de hora extra.");
        store.categories.remove(c);
        if (!c.auto.isEmpty())
            store.categories.stream().filter(o -> o.active && o.auto.isEmpty()).findFirst().ifPresent(o -> o.auto = c.auto);
        store.save();
    }

    // ─── Feriados ───────────────────────────────────────────────────────────

    public Map<String, Object> holidays(int year) {
        List<Map<String, Object>> national = HolidayCalendar.nationalHolidays(year).stream()
            .map(e -> Map.<String, Object>of("date", e.getKey().toString(), "name", e.getValue())).toList();
        List<Map<String, Object>> custom = store.holidays.stream()
            .sorted(Comparator.comparing(h -> h.recurring ? h.date.withYear(year) : h.date))
            .map(Holiday::toMap).toList();
        return Map.of("year", year, "national", national, "custom", custom);
    }

    public Holiday addHoliday(Map<String, Object> in) {
        ApiException.Errors err = new ApiException.Errors();
        Holiday h = new Holiday();
        try {
            h.date = JsonMap.date(in, "date");
            if (h.date == null) err.add("date", "Informe a data.");
        } catch (IllegalArgumentException e) { err.add("date", "Data inválida."); }
        h.name = JsonMap.str(in, "name");
        if (h.name.isEmpty()) err.add("name", "Informe o nome do feriado.");
        else if (h.name.length() > 80) err.add("name", "Máximo de 80 caracteres.");
        h.recurring = JsonMap.bool(in, "recurring", false);
        err.throwIfAny();
        if (store.holidays.stream().anyMatch(o -> o.matches(h.date) || h.matches(o.date)))
            throw new ApiException(409, "Já existe um feriado cadastrado nesta data.", Map.of("date", "Data já cadastrada."));
        h.id = store.nextId();
        store.holidays.add(h);
        store.save();
        return h;
    }

    public void deleteHoliday(long id) {
        Holiday h = store.holiday(id).orElseThrow(() -> ApiException.notFound("Feriado"));
        store.holidays.remove(h);
        store.save();
    }

    public static int currentYear() {
        return LocalDate.now().getYear();
    }
}
