package horasextras.domain;

import horasextras.json.JsonMap;
import horasextras.model.Category;
import horasextras.model.Entry;
import horasextras.model.EntryType;
import horasextras.store.DataStore;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Regras dos lançamentos: cálculo, validação, conflitos e saldo. */
public class EntryService {

    /** Limite legal de horas extras por dia (art. 59 CLT). Excedê-lo gera alerta, não bloqueio. */
    public static final int DAILY_LIMIT_MINUTES = 120;
    /** Duração máxima aceita para um único período. */
    public static final int MAX_PERIOD_MINUTES = 16 * 60;
    public static final int MAX_DEBIT_MINUTES = 24 * 60;

    private final DataStore store;
    private final Clock clock;

    public EntryService(DataStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public OvertimeCalculator calculator() {
        return new OvertimeCalculator(new HolidayCalendar(store.holidays));
    }

    /** Duração líquida: período menos intervalo. */
    public static int netMinutes(LocalTime start, LocalTime end, int breakMinutes) {
        return OvertimeCalculator.durationMinutes(start, end) - breakMinutes;
    }

    /** Cálculo para pré-visualização no formulário (não grava nada). */
    public Map<String, Object> preview(Map<String, Object> in) {
        Map<String, Object> out = new LinkedHashMap<>();
        LocalDate date;
        LocalTime start, end;
        try {
            date = JsonMap.date(in, "date");
            start = JsonMap.time(in, "start");
            end = JsonMap.time(in, "end");
        } catch (IllegalArgumentException e) {
            return out;
        }
        if (date == null) return out;
        OvertimeCalculator calc = calculator();
        boolean full = calc.isFullRateDay(date);
        out.put("fullRateDay", full);
        out.put("sunday", date.getDayOfWeek() == java.time.DayOfWeek.SUNDAY);
        calc.calendar().name(date).ifPresent(h -> out.put("holiday", h));
        store.suggestedCategory(full).ifPresent(c -> out.put("suggestedCategoryId", c.id));
        if (start == null || end == null || start.equals(end)) return out;
        int brk = Math.max(0, JsonMap.integer(in, "breakMinutes", 0));
        int gross = OvertimeCalculator.durationMinutes(start, end);
        out.put("gross", gross);
        out.put("breakMinutes", brk);
        out.put("minutes", gross - brk);
        out.put("night", calc.breakdown(date, start, end).night());
        out.put("overnight", !end.isAfter(start));
        if (!end.isAfter(start)) calc.calendar().name(date.plusDays(1)).ifPresent(h -> out.put("nextHoliday", h));
        return out;
    }

    // ─── Comandos ───────────────────────────────────────────────────────────

    public record SaveResult(Entry entry, List<String> warnings) {}

    public SaveResult create(Map<String, Object> input) {
        Entry e = new Entry();
        apply(e, input);
        validate(e);
        LocalDateTime now = now();
        e.id = store.nextId();
        e.createdAt = now;
        e.updatedAt = now;
        List<String> warnings = warnings(e);
        store.entries.add(e);
        store.save();
        return new SaveResult(e, warnings);
    }

    public SaveResult update(long id, Map<String, Object> input) {
        Entry current = store.entry(id).orElseThrow(() -> ApiException.notFound("Lançamento"));
        Entry e = current.copy();
        apply(e, input);
        validate(e);
        e.updatedAt = now();
        List<String> warnings = warnings(e);
        store.entries.set(store.entries.indexOf(current), e);
        store.save();
        return new SaveResult(e, warnings);
    }

    public void delete(long id) {
        Entry e = store.entry(id).orElseThrow(() -> ApiException.notFound("Lançamento"));
        store.entries.remove(e);
        store.save();
    }

    /** Duplica um lançamento para outra data (atalho para horários que se repetem). */
    public SaveResult duplicate(long id, LocalDate date) {
        Entry src = store.entry(id).orElseThrow(() -> ApiException.notFound("Lançamento"));
        Map<String, Object> in = src.toMap();
        in.put("date", date.toString());
        if (src.isCredit()) {
            // categoria acompanha o tipo de dia do destino quando a origem usava a sugestão automática
            OvertimeCalculator calc = calculator();
            Long suggestedSrc = store.suggestedCategory(calc.isFullRateDay(src.date)).map(c -> c.id).orElse(null);
            if (src.categoryId != null && src.categoryId.equals(suggestedSrc))
                in.put("categoryId", store.suggestedCategory(calc.isFullRateDay(date)).map(c -> c.id).orElse(null));
        }
        return create(in);
    }

    // ─── Entrada e validação ────────────────────────────────────────────────

    private void apply(Entry e, Map<String, Object> in) {
        ApiException.Errors err = new ApiException.Errors();
        try {
            e.type = JsonMap.enumValue(in, "type", EntryType.class, e.type);
        } catch (IllegalArgumentException ex) { err.add("type", "Tipo inválido."); }
        try {
            e.date = JsonMap.date(in, "date");
            if (e.date == null) err.add("date", "Informe a data.");
        } catch (IllegalArgumentException ex) { err.add("date", "Data inválida."); }

        e.description = JsonMap.str(in, "description");
        if (e.type == EntryType.CREDITO) {
            try {
                e.start = JsonMap.time(in, "start");
                if (e.start == null) err.add("start", "Informe o horário de início.");
            } catch (IllegalArgumentException ex) { err.add("start", "Horário inválido."); }
            try {
                e.end = JsonMap.time(in, "end");
                if (e.end == null) err.add("end", "Informe o horário de término.");
            } catch (IllegalArgumentException ex) { err.add("end", "Horário inválido."); }
            try {
                e.breakMinutes = JsonMap.integer(in, "breakMinutes", 0);
                if (e.breakMinutes < 0) err.add("breakMinutes", "Intervalo inválido.");
            } catch (IllegalArgumentException ex) { err.add("breakMinutes", "Intervalo inválido."); }
            try {
                e.categoryId = JsonMap.lng(in, "categoryId");
            } catch (IllegalArgumentException ex) { err.add("categoryId", "Categoria inválida."); }
            e.client = JsonMap.str(in, "client");
            e.ticket = JsonMap.str(in, "ticket").toUpperCase();
            if (e.start != null && e.end != null) {
                e.start = e.start.truncatedTo(ChronoUnit.MINUTES);
                e.end = e.end.truncatedTo(ChronoUnit.MINUTES);
                e.minutes = netMinutes(e.start, e.end, Math.max(0, e.breakMinutes));
            }
        } else {
            e.start = null;
            e.end = null;
            e.breakMinutes = 0;
            e.categoryId = null;
            e.client = "";
            e.ticket = "";
            int m;
            try {
                m = JsonMap.integer(in, "minutes", 0);
            } catch (IllegalArgumentException ex) { m = 0; }
            if (m <= 0) err.add("minutes", "Informe a quantidade de horas compensadas.");
            e.minutes = m;
        }
        err.throwIfAny();
    }

    private void validate(Entry e) {
        ApiException.Errors err = new ApiException.Errors();
        LocalDate today = LocalDate.now(clock);
        if (e.type == EntryType.CREDITO) {
            int gross = OvertimeCalculator.durationMinutes(e.start, e.end);
            if (e.start.equals(e.end))
                err.add("end", "O término deve ser diferente do início.");
            else if (gross > MAX_PERIOD_MINUTES)
                err.add("end", "Período acima de 16 horas. Verifique os horários (término menor que o início indica virada de dia).");
            else if (e.breakMinutes >= gross)
                err.add("breakMinutes", "O intervalo deve ser menor que o período trabalhado.");
            if (e.date.isAfter(today))
                err.add("date", "Não é possível lançar hora extra em data futura.");
            else if (e.startDateTime().isAfter(LocalDateTime.now(clock)))
                err.add("start", "O horário de início ainda não ocorreu.");
            if (e.categoryId == null) {
                err.add("categoryId", "Selecione o tipo de hora extra.");
            } else {
                Category c = store.category(e.categoryId).orElse(null);
                if (c == null) err.add("categoryId", "Tipo de hora extra não encontrado.");
            }
        } else if (e.minutes > MAX_DEBIT_MINUTES) {
            err.add("minutes", "A compensação não pode passar de 24 horas em um dia.");
        }
        if (e.description.length() > 500) err.add("description", "Máximo de 500 caracteres.");
        if (e.client.length() > 120) err.add("client", "Máximo de 120 caracteres.");
        if (e.ticket.length() > 40) err.add("ticket", "Máximo de 40 caracteres.");
        if (e.date != null && e.date.isBefore(today.minusYears(10))) err.add("date", "Data muito antiga.");
        err.throwIfAny();
        ensureNoConflict(e);
    }

    /** Impede períodos sobrepostos e compensações duplicadas. */
    private void ensureNoConflict(Entry e) {
        for (Entry o : store.entries) {
            if (o.id == e.id || o.type != e.type) continue;
            if (e.isCredit() && overlaps(e, o)) {
                throw new ApiException(409, String.format(
                    "Este período se sobrepõe a outro lançamento (%s, %s–%s).", Format.date(o.date), o.start, o.end),
                    Map.of("start", "Período em conflito com outro lançamento."));
            }
            if (!e.isCredit() && o.date.equals(e.date) && o.minutes == e.minutes) {
                throw new ApiException(409, "Já existe uma compensação idêntica nesta data.",
                    Map.of("minutes", "Compensação duplicada."));
            }
        }
    }

    static boolean overlaps(Entry a, Entry b) {
        return a.startDateTime().isBefore(b.endDateTime()) && b.startDateTime().isBefore(a.endDateTime());
    }

    /** Alertas não bloqueantes exibidos após salvar. */
    private List<String> warnings(Entry e) {
        List<String> w = new ArrayList<>();
        if (e.isCredit()) {
            if (store.settings.dailyLimitWarning) {
                int day = e.minutes + store.entries.stream()
                    .filter(o -> o.id != e.id && o.isCredit() && o.date.equals(e.date))
                    .mapToInt(o -> o.minutes).sum();
                if (day > DAILY_LIMIT_MINUTES)
                    w.add("O total do dia (" + Format.hours(day) + ") passa do limite de 2h diárias do art. 59 da CLT.");
            }
        } else {
            int balance = balance() - e.minutes
                + store.entry(e.id).map(o -> o.isCredit() ? 0 : o.minutes).orElse(0);
            if (balance < 0)
                w.add("Esta compensação deixa o saldo negativo (" + Format.signedHours(balance) + ").");
        }
        return w;
    }

    /** Saldo acumulado: horas extras − compensações. */
    public int balance() {
        return store.entries.stream().mapToInt(Entry::signedMinutes).sum();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }
}
