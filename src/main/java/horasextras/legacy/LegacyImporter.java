package horasextras.legacy;

import horasextras.model.Entry;

import java.io.IOException;
import java.time.LocalDateTime;
import java.io.InputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectStreamClass;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Lê o arquivo {@code horas_extras.dat} gerado pela versão 1.0 (serialização Java de
 * {@code List<OvertimeEntry>} no pacote padrão). As classes antigas são mapeadas para os
 * espelhos deste pacote e apenas tipos esperados são aceitos na desserialização.
 */
public final class LegacyImporter {

    private static final Set<String> ALLOWED = Set.of(
        "java.util.ArrayList", "java.lang.String", "java.time.Ser", "java.time.LocalDate", "java.time.LocalTime", "java.lang.Enum",
        "OvertimeEntry", "EntryType",
        OvertimeEntry.class.getName(), EntryType.class.getName());

    private LegacyImporter() {}

    public static List<OvertimeEntry> read(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file); LegacyStream ois = new LegacyStream(in)) {
            ois.setObjectInputFilter(info -> {
                if (info.depth() > 10 || info.arrayLength() > 1_000_000) return ObjectInputFilter.Status.REJECTED;
                Class<?> c = info.serialClass();
                if (c == null) return ObjectInputFilter.Status.UNDECIDED;
                if (c == Object[].class) return ObjectInputFilter.Status.ALLOWED;   // array interno do ArrayList
                return ALLOWED.contains(c.getName()) ? ObjectInputFilter.Status.ALLOWED
                                                     : ObjectInputFilter.Status.REJECTED;
            });
            Object o = ois.readObject();
            List<OvertimeEntry> out = new ArrayList<>();
            if (o instanceof List<?> l) {
                for (Object item : l) if (item instanceof OvertimeEntry e && e.date() != null) out.add(e);
            }
            return out;
        } catch (ClassNotFoundException e) {
            throw new IOException("Formato do arquivo legado não reconhecido", e);
        }
    }

    /** Converte um registro antigo em lançamento. ID e categoria ficam a cargo do chamador. */
    public static Entry convert(OvertimeEntry old, LocalDateTime when) {
        Entry e = new Entry();
        e.date = old.date();
        e.minutes = (int) Math.round(old.hoursWorked() * 60);
        e.description = old.notes().trim();
        if (old.isDebit() || old.startTime() == null) {
            e.type = horasextras.model.EntryType.DEBITO;
        } else {
            e.type = horasextras.model.EntryType.CREDITO;
            e.client = old.clientName().trim();
            e.ticket = old.ticketNumber().trim().toUpperCase();
            e.start = old.startTime().truncatedTo(java.time.temporal.ChronoUnit.MINUTES);
            e.end = e.start.plusMinutes(e.minutes);
        }
        e.createdAt = when;
        e.updatedAt = when;
        e.legacy = true;
        return e;
    }

    /** Redireciona as classes do pacote padrão para os espelhos em {@code horasextras.legacy}. */
    private static final class LegacyStream extends ObjectInputStream {
        LegacyStream(InputStream in) throws IOException { super(in); }

        @Override
        protected ObjectStreamClass readClassDescriptor() throws IOException, ClassNotFoundException {
            ObjectStreamClass desc = super.readClassDescriptor();
            return switch (desc.getName()) {
                case "OvertimeEntry" -> checked(desc, OvertimeEntry.class);
                case "EntryType" -> ObjectStreamClass.lookup(EntryType.class);
                default -> desc;
            };
        }

        private static ObjectStreamClass checked(ObjectStreamClass stream, Class<?> local) throws InvalidClassException {
            ObjectStreamClass l = ObjectStreamClass.lookup(local);
            if (l.getSerialVersionUID() != stream.getSerialVersionUID())
                throw new InvalidClassException(stream.getName(), "versão serial incompatível");
            return l;
        }
    }
}
