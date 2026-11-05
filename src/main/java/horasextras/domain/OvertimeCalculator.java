package horasextras.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Calcula a duração de um período de hora extra e a sua classificação:
 * <ul>
 *   <li><b>50%</b> — minutos trabalhados em dias úteis e sábados;</li>
 *   <li><b>100%</b> — minutos em domingos e feriados;</li>
 *   <li><b>noturno</b> — minutos entre 22h e 5h (adicional noturno, art. 73 CLT), independente do percentual.</li>
 * </ul>
 * A classificação é feita minuto a minuto, de modo que períodos que atravessam a meia-noite
 * (ex.: sábado 22h → domingo 2h) são divididos corretamente.
 */
public class OvertimeCalculator {

    public static final LocalTime NIGHT_START = LocalTime.of(22, 0);
    public static final LocalTime NIGHT_END = LocalTime.of(5, 0);

    public record Breakdown(int total, int min50, int min100, int night) {
        public static final Breakdown ZERO = new Breakdown(0, 0, 0, 0);

        public Breakdown plus(Breakdown o) {
            return new Breakdown(total + o.total, min50 + o.min50, min100 + o.min100, night + o.night);
        }
    }

    private final HolidayCalendar calendar;

    public OvertimeCalculator(HolidayCalendar calendar) {
        this.calendar = calendar;
    }

    /** Duração em minutos; término menor ou igual ao início significa término no dia seguinte. */
    public static int durationMinutes(LocalTime start, LocalTime end) {
        int s = start.toSecondOfDay() / 60, e = end.toSecondOfDay() / 60;
        return e > s ? e - s : e + 24 * 60 - s;
    }

    public Breakdown breakdown(LocalDate date, LocalTime start, LocalTime end) {
        int total = durationMinutes(start, end);
        int m50 = 0, m100 = 0, night = 0;
        LocalDateTime t = date.atTime(start);
        LocalDate cachedDay = null;
        boolean cachedFull = false;
        for (int i = 0; i < total; i++, t = t.plusMinutes(1)) {
            LocalDate day = t.toLocalDate();
            if (!day.equals(cachedDay)) {
                cachedDay = day;
                cachedFull = isFullRateDay(day);
            }
            if (cachedFull) m100++; else m50++;
            int h = t.getHour();
            if (h >= NIGHT_START.getHour() || h < NIGHT_END.getHour()) night++;
        }
        return new Breakdown(total, m50, m100, night);
    }

    /** Domingos e feriados são remunerados a 100%. */
    public boolean isFullRateDay(LocalDate d) {
        return d.getDayOfWeek() == DayOfWeek.SUNDAY || calendar.isHoliday(d);
    }

    public HolidayCalendar calendar() { return calendar; }
}
