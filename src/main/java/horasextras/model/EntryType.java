package horasextras.model;

/** CREDITO = hora extra trabalhada (soma ao banco); DEBITO = compensação/folga (subtrai do banco). */
public enum EntryType {
    CREDITO("Hora extra"),
    DEBITO("Compensação");

    public final String label;

    EntryType(String label) { this.label = label; }
}
