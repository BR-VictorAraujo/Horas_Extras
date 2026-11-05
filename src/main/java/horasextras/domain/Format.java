package horasextras.domain;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Formatação padronizada para mensagens, relatórios e exportações. */
public final class Format {

    public static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    public static final String[] MONTHS = {
        "Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho",
        "Julho", "Agosto", "Setembro", "Outubro", "Novembro", "Dezembro"
    };

    private Format() {}

    /** 150 → "2h30"; 120 → "2h00"; 45 → "0h45". */
    public static String hours(int minutes) {
        int m = Math.abs(minutes);
        return (minutes < 0 ? "-" : "") + (m / 60) + "h" + String.format("%02d", m % 60);
    }

    /** Sempre com sinal: "+2h30" / "-1h00" / "0h00". */
    public static String signedHours(int minutes) {
        return (minutes > 0 ? "+" : "") + hours(minutes);
    }

    /** Horas decimais com vírgula (para planilhas): 150 → "2,50". */
    public static String decimal(int minutes) {
        return String.format(PT_BR, "%.2f", minutes / 60.0);
    }

    private static final String[] WEEKDAYS = {"seg", "ter", "qua", "qui", "sex", "sáb", "dom"};

    public static String weekday(LocalDate d) {
        return WEEKDAYS[d.getDayOfWeek().getValue() - 1];
    }

    public static String date(LocalDate d) {
        return d == null ? "" : d.format(DATE);
    }
}
