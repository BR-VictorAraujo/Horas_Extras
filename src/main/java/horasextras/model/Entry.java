package horasextras.model;

import horasextras.json.JsonMap;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lançamento.
 * <ul>
 *   <li>CREDITO: hora extra com data, início, término e intervalo (a duração é calculada).</li>
 *   <li>DEBITO: compensação (folga, saída antecipada) — apenas data e duração; desconta do saldo.</li>
 * </ul>
 * Um término menor ou igual ao início indica que o período terminou no dia seguinte.
 */
public class Entry {
    public long id;
    public EntryType type = EntryType.CREDITO;
    public LocalDate date;
    public LocalTime start;
    public LocalTime end;
    /** Intervalo/pausa descontado do período, em minutos. */
    public int breakMinutes;
    /** Duração líquida em minutos. Para horas extras é sempre recalculada a partir de início/término/intervalo. */
    public int minutes;
    public Long categoryId;
    public String description = "";
    public String client = "";
    public String ticket = "";
    public LocalDateTime createdAt;
    public LocalDateTime updatedAt;
    /** Importado da versão 1 (arquivo horas_extras.dat). */
    public boolean legacy;

    public boolean isCredit() { return type == EntryType.CREDITO; }

    public int signedMinutes() { return isCredit() ? minutes : -minutes; }

    public LocalDateTime startDateTime() { return date.atTime(start); }

    /** Término absoluto, considerando virada de dia. */
    public LocalDateTime endDateTime() {
        LocalDateTime e = date.atTime(end);
        return end.isAfter(start) ? e : e.plusDays(1);
    }

    public Entry copy() { return fromMap(toMap()); }

    public Map<String, Object> toMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("type", type.name());
        m.put("date", JsonMap.iso(date));
        m.put("start", JsonMap.iso(start));
        m.put("end", JsonMap.iso(end));
        m.put("breakMinutes", breakMinutes);
        m.put("minutes", minutes);
        m.put("categoryId", categoryId);
        m.put("description", description);
        m.put("client", client);
        m.put("ticket", ticket);
        m.put("createdAt", JsonMap.iso(createdAt));
        m.put("updatedAt", JsonMap.iso(updatedAt));
        m.put("legacy", legacy);
        return m;
    }

    public static Entry fromMap(Map<String, Object> m) {
        Entry e = new Entry();
        e.id = JsonMap.lng(m, "id");
        e.type = JsonMap.enumValue(m, "type", EntryType.class, EntryType.CREDITO);
        e.date = JsonMap.date(m, "date");
        e.start = JsonMap.time(m, "start");
        e.end = JsonMap.time(m, "end");
        e.breakMinutes = JsonMap.integer(m, "breakMinutes", 0);
        e.minutes = JsonMap.integer(m, "minutes", 0);
        e.categoryId = JsonMap.lng(m, "categoryId");
        e.description = JsonMap.str(m, "description");
        e.client = JsonMap.str(m, "client");
        e.ticket = JsonMap.str(m, "ticket");
        e.createdAt = JsonMap.dateTime(m, "createdAt");
        e.updatedAt = JsonMap.dateTime(m, "updatedAt");
        e.legacy = JsonMap.bool(m, "legacy", false);
        return e;
    }
}
