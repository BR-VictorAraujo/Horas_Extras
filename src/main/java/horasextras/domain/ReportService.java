package horasextras.domain;

import horasextras.model.Category;
import horasextras.model.Entry;
import horasextras.model.EntryType;
import horasextras.store.DataStore;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/** Consultas do histórico, indicadores do painel e relatório do período. */
public class ReportService {

    private final DataStore store;
    private final EntryService entries;

    public ReportService(DataStore store, EntryService entries) {
        this.store = store;
        this.entries = entries;
    }

    /** Filtros do histórico, exportação e relatório. Campos nulos não filtram. */
    public record Filter(LocalDate from, LocalDate to, EntryType type, Long categoryId, String text) {
        public static Filter all() { return new Filter(null, null, null, null, null); }
    }

    private static final Comparator<Entry> NEWEST_FIRST = Comparator.comparing((Entry e) -> e.date).reversed()
        .thenComparing(e -> e.start == null ? LocalTime.MIN : e.start, Comparator.reverseOrder());
    private static final Comparator<Entry> OLDEST_FIRST = Comparator.comparing((Entry e) -> e.date)
        .thenComparing(e -> e.start == null ? LocalTime.MIN : e.start);

    // ─── Histórico ──────────────────────────────────────────────────────────

    public List<Entry> query(Filter f) {
        String q = f.text() == null ? "" : f.text().trim().toLowerCase();
        return store.entries.stream()
            .filter(e -> f.from() == null || !e.date.isBefore(f.from()))
            .filter(e -> f.to() == null || !e.date.isAfter(f.to()))
            .filter(e -> f.type() == null || e.type == f.type())
            .filter(e -> f.categoryId() == null || f.categoryId().equals(e.categoryId))
            .filter(e -> q.isEmpty() || (e.description + " " + e.client + " " + e.ticket + " " + store.categoryName(e.categoryId))
                .toLowerCase().contains(q))
            .sorted(NEWEST_FIRST)
            .toList();
    }

    /** Lançamento para a interface, com cálculos derivados. */
    public Map<String, Object> view(Entry e, OvertimeCalculator calc) {
        Map<String, Object> m = e.toMap();
        m.put("signedMinutes", e.signedMinutes());
        if (e.isCredit()) {
            m.put("gross", OvertimeCalculator.durationMinutes(e.start, e.end));
            m.put("night", calc.breakdown(e.date, e.start, e.end).night());
            m.put("overnight", !e.end.isAfter(e.start));
            Category c = store.category(e.categoryId).orElse(null);
            m.put("categoryName", c == null ? "Sem categoria" : c.name);
            m.put("categoryColor", c == null ? "#95a0ab" : c.color);
            m.put("categoryRate", c == null ? 0 : c.rate);
        }
        calc.calendar().name(e.date).ifPresent(h -> m.put("holiday", h));
        return m;
    }

    public List<Map<String, Object>> views(List<Entry> list) {
        OvertimeCalculator calc = entries.calculator();
        return list.stream().map(e -> view(e, calc)).toList();
    }

    // ─── Painel ─────────────────────────────────────────────────────────────

    public Map<String, Object> dashboard(YearMonth month) {
        Predicate<Entry> inMonth = e -> YearMonth.from(e.date).equals(month);
        Predicate<Entry> inPrev = e -> YearMonth.from(e.date).equals(month.minusMonths(1));
        Predicate<Entry> inYear = e -> e.date.getYear() == month.getYear();
        // comparação justa com o ano anterior: até o mesmo mês
        Predicate<Entry> inPrevYearToDate = e -> e.date.getYear() == month.getYear() - 1 && e.date.getMonthValue() <= month.getMonthValue();
        Predicate<Entry> inYearToDate = e -> inYear.test(e) && e.date.getMonthValue() <= month.getMonthValue();

        Map<String, Object> d = new LinkedHashMap<>();
        d.put("month", month.toString());

        Map<String, Object> kpi = new LinkedHashMap<>();
        kpi.put("month", credit(inMonth));
        kpi.put("monthDays", days(inMonth));
        kpi.put("monthCount", count(inMonth));
        kpi.put("prevMonth", credit(inPrev));
        kpi.put("year", credit(inYear));
        kpi.put("yearDays", days(inYear));
        kpi.put("yearToDate", credit(inYearToDate));
        kpi.put("prevYearToDate", credit(inPrevYearToDate));
        kpi.put("balance", entries.balance());
        kpi.put("monthCompensated", debit(inMonth));
        kpi.put("yearCompensated", debit(inYear));
        int md = days(inMonth);
        kpi.put("avgPerDay", md == 0 ? 0 : credit(inMonth) / md);
        d.put("kpi", kpi);

        List<Map<String, Object>> cats = store.categories.stream().map(c -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", c.id);
            m.put("name", c.name);
            m.put("color", c.color);
            m.put("rate", c.rate);
            return m;
        }).toList();
        d.put("categories", cats);

        List<Map<String, Object>> monthly = new ArrayList<>();
        for (int i = 11; i >= 0; i--) {
            YearMonth ym = month.minusMonths(i);
            Predicate<Entry> p = e -> YearMonth.from(e.date).equals(ym);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", ym.toString());
            row.put("byCategory", byCategoryMap(p));
            row.put("credit", credit(p));
            row.put("debit", debit(p));
            monthly.add(row);
        }
        d.put("monthly", monthly);
        d.put("byCategoryMonth", byCategory(inMonth));
        d.put("byCategoryYear", byCategory(inYear));

        Map<String, Integer> perDay = new TreeMap<>();
        for (Entry e : store.entries)
            if (e.isCredit() && inMonth.test(e)) perDay.merge(e.date.toString(), e.minutes, Integer::sum);
        d.put("days", perDay);

        OvertimeCalculator calc = entries.calculator();
        Map<String, String> holidays = new TreeMap<>();
        for (LocalDate day = month.atDay(1); !day.isAfter(month.atEndOfMonth()); day = day.plusDays(1)) {
            LocalDate x = day;
            calc.calendar().name(day).ifPresent(n -> holidays.put(x.toString(), n));
        }
        d.put("holidays", holidays);

        d.put("recent", store.entries.stream().sorted(NEWEST_FIRST).limit(6).map(e -> view(e, calc)).toList());
        d.put("total", store.entries.size());
        return d;
    }

    private int credit(Predicate<Entry> p) {
        return store.entries.stream().filter(Entry::isCredit).filter(p).mapToInt(e -> e.minutes).sum();
    }

    private int debit(Predicate<Entry> p) {
        return store.entries.stream().filter(e -> !e.isCredit()).filter(p).mapToInt(e -> e.minutes).sum();
    }

    private int days(Predicate<Entry> p) {
        return (int) store.entries.stream().filter(Entry::isCredit).filter(p).map(e -> e.date).distinct().count();
    }

    private int count(Predicate<Entry> p) {
        return (int) store.entries.stream().filter(Entry::isCredit).filter(p).count();
    }

    private Map<String, Integer> byCategoryMap(Predicate<Entry> p) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (Entry e : store.entries)
            if (e.isCredit() && p.test(e)) m.merge(String.valueOf(e.categoryId), e.minutes, Integer::sum);
        return m;
    }

    private List<Map<String, Object>> byCategory(Predicate<Entry> p) {
        return byCategory(store.entries.stream().filter(p).toList());
    }

    private List<Map<String, Object>> byCategory(List<Entry> list) {
        Map<Long, int[]> acc = new LinkedHashMap<>();
        for (Entry e : list) {
            if (!e.isCredit()) continue;
            int[] a = acc.computeIfAbsent(e.categoryId == null ? -1L : e.categoryId, k -> new int[2]);
            a[0] += e.minutes;
            a[1]++;
        }
        return acc.entrySet().stream()
            .sorted((a, b) -> b.getValue()[0] - a.getValue()[0])
            .map(en -> {
                Category c = store.category(en.getKey()).orElse(null);
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", en.getKey());
                m.put("name", c == null ? "Sem categoria" : c.name);
                m.put("color", c == null ? "#95a0ab" : c.color);
                m.put("rate", c == null ? 0 : c.rate);
                m.put("minutes", en.getValue()[0]);
                m.put("count", en.getValue()[1]);
                return m;
            }).toList();
    }

    // ─── Relatório ──────────────────────────────────────────────────────────

    public Map<String, Object> report(Filter f) {
        OvertimeCalculator calc = entries.calculator();
        List<Entry> list = new ArrayList<>(query(f));
        list.sort(OLDEST_FIRST);

        int credit = 0, debit = 0, night = 0;
        double weightedExact = 0;
        Map<String, int[]> byMonth = new TreeMap<>();
        Map<String, Integer> byClient = new LinkedHashMap<>();
        for (Entry e : list) {
            int[] mo = byMonth.computeIfAbsent(YearMonth.from(e.date).toString(), k -> new int[2]);
            if (e.isCredit()) {
                credit += e.minutes;
                mo[0] += e.minutes;
                night += calc.breakdown(e.date, e.start, e.end).night();
                int rate = store.category(e.categoryId).map(c -> c.rate).orElse(0);
                weightedExact += e.minutes * (1 + rate / 100.0);
                if (!e.client.isBlank()) byClient.merge(e.client, e.minutes, Integer::sum);
            } else {
                debit += e.minutes;
                mo[1] += e.minutes;
            }
        }
        int before = f.from() == null ? 0 : store.entries.stream()
            .filter(e -> e.date.isBefore(f.from())).mapToInt(Entry::signedMinutes).sum();
        int after = store.entries.stream()
            .filter(e -> f.to() == null || !e.date.isAfter(f.to())).mapToInt(Entry::signedMinutes).sum();

        String title = "Relatório de horas extras";
        if (!store.settings.name.isBlank()) title += " — " + store.settings.name;

        Map<String, Object> rep = new LinkedHashMap<>();
        rep.put("title", title);
        rep.put("from", f.from() == null ? null : f.from().toString());
        rep.put("to", f.to() == null ? null : f.to().toString());
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("credit", credit);
        totals.put("debit", debit);
        totals.put("net", credit - debit);
        totals.put("night", night);
        totals.put("weighted", (int) Math.round(weightedExact));
        totals.put("count", list.size());
        totals.put("days", (int) list.stream().filter(Entry::isCredit).map(e -> e.date).distinct().count());
        totals.put("balanceBefore", before);
        totals.put("balanceAfter", after);
        rep.put("totals", totals);
        rep.put("byCategory", byCategory(list));
        rep.put("byMonth", byMonth.entrySet().stream()
            .map(en -> Map.<String, Object>of("month", en.getKey(), "credit", en.getValue()[0], "debit", en.getValue()[1]))
            .toList());
        rep.put("byClient", byClient.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
            .map(en -> Map.<String, Object>of("name", en.getKey(), "minutes", en.getValue())).toList());
        rep.put("entries", list.stream().map(e -> view(e, calc)).toList());
        return rep;
    }
}
