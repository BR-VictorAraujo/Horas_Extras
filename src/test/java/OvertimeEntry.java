import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * Cópia fiel da classe da versão 1.0 (pacote padrão, mesmos campos e serialVersionUID),
 * usada apenas pelos testes para gerar um horas_extras.dat real e validar a migração.
 */
public class OvertimeEntry implements Serializable {
    private static final long serialVersionUID = 1L;
    private static long idCounter = 1;

    private final long id;
    private String clientName;
    private String ticketNumber;
    private LocalDate date;
    private LocalTime startTime;
    private double hoursWorked;
    private String notes;
    private EntryType type;

    public OvertimeEntry(String clientName, String ticketNumber, LocalDate date,
                         LocalTime startTime, double hoursWorked, String notes, EntryType type) {
        this.id = idCounter++;
        this.clientName = clientName;
        this.ticketNumber = ticketNumber;
        this.date = date;
        this.startTime = startTime;
        this.hoursWorked = hoursWorked;
        this.notes = notes;
        this.type = type;
    }
}
