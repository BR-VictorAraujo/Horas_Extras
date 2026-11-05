package horasextras.legacy;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Espelho da classe {@code OvertimeEntry} da versão 1.0 (pacote padrão), usado somente
 * para ler o arquivo {@code horas_extras.dat}. Os campos e o serialVersionUID precisam
 * permanecer idênticos aos da versão original.
 */
public class OvertimeEntry implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    private long id;
    private String clientName;
    private String ticketNumber;
    private LocalDate date;
    private LocalTime startTime;
    private double hoursWorked;
    private String notes;
    private EntryType type;

    public long id()              { return id; }
    public String clientName()    { return clientName == null ? "" : clientName; }
    public String ticketNumber()  { return ticketNumber == null ? "" : ticketNumber; }
    public LocalDate date()       { return date; }
    public LocalTime startTime()  { return startTime == null ? LocalTime.MIDNIGHT : startTime; }
    public double hoursWorked()   { return hoursWorked; }
    public String notes()         { return notes == null ? "" : notes; }
    public boolean isDebit()      { return type == EntryType.DEBITO; }
}
