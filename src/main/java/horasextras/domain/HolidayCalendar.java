package horasextras.domain;

import horasextras.model.Holiday;

import java.time.LocalDate;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Calendário de feriados: nacionais (fixos e móveis, calculados automaticamente)
 * mais os cadastrados pelo administrador.
 */
public class HolidayCalendar {

    private static final Map<MonthDay, String> FIXED_NATIONAL = new LinkedHashMap<>();

    static {
        FIXED_NATIONAL.put(MonthDay.of(1, 1), "Confraternização Universal");
        FIXED_NATIONAL.put(MonthDay.of(4, 21), "Tiradentes");
        FIXED_NATIONAL.put(MonthDay.of(5, 1), "Dia do Trabalho");
        FIXED_NATIONAL.put(MonthDay.of(9, 7), "Independência do Brasil");
        FIXED_NATIONAL.put(MonthDay.of(10, 12), "Nossa Senhora Aparecida");
        FIXED_NATIONAL.put(MonthDay.of(11, 2), "Finados");
        FIXED_NATIONAL.put(MonthDay.of(11, 15), "Proclamação da República");
        FIXED_NATIONAL.put(MonthDay.of(11, 20), "Dia Nacional de Zumbi e da Consciência Negra");
        FIXED_NATIONAL.put(MonthDay.of(12, 25), "Natal");
    }

    private final List<Holiday> custom;

    public HolidayCalendar(List<Holiday> custom) {
        this.custom = custom == null ? List.of() : custom;
    }

    public boolean isHoliday(LocalDate d) {
        return name(d).isPresent();
    }

    public Optional<String> name(LocalDate d) {
        String fixed = FIXED_NATIONAL.get(MonthDay.from(d));
        if (fixed != null) return Optional.of(fixed);
        String mobile = mobileHolidays(d.getYear()).get(d);
        if (mobile != null) return Optional.of(mobile);
        for (Holiday h : custom) if (h.matches(d)) return Optional.of(h.name);
        return Optional.empty();
    }

    /** Feriados nacionais do ano (fixos + móveis), ordenados por data. */
    public static List<Map.Entry<LocalDate, String>> nationalHolidays(int year) {
        Map<LocalDate, String> all = new java.util.TreeMap<>();
        FIXED_NATIONAL.forEach((md, n) -> all.put(md.atYear(year), n));
        all.putAll(mobileHolidays(year));
        return new ArrayList<>(all.entrySet());
    }

    /**
     * Sexta-feira Santa (único feriado nacional móvel). Carnaval e Corpus Christi são pontos
     * facultativos ou feriados locais — quando aplicáveis, devem ser cadastrados pelo administrador.
     */
    static Map<LocalDate, String> mobileHolidays(int year) {
        Map<LocalDate, String> m = new LinkedHashMap<>();
        m.put(easter(year).minusDays(2), "Sexta-feira Santa");
        return m;
    }

    /** Domingo de Páscoa (algoritmo de Meeus/Jones/Butcher). */
    static LocalDate easter(int year) {
        int a = year % 19, b = year / 100, c = year % 100, d = b / 4, e = b % 4;
        int f = (b + 8) / 25, g = (b - f + 1) / 3, h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4, k = c % 4, l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31, day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(year, month, day);
    }
}
