package horasextras.store;

import horasextras.domain.HolidayCalendar;
import horasextras.domain.OvertimeCalculator;
import horasextras.json.Json;
import horasextras.json.JsonMap;
import horasextras.legacy.LegacyImporter;
import horasextras.legacy.OvertimeEntry;
import horasextras.model.Category;
import horasextras.model.Entry;
import horasextras.model.Holiday;
import horasextras.model.Settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Banco de dados local: um arquivo JSON ({@code horas_extras.json}) na pasta de dados do usuário.
 * <ul>
 *   <li>Gravação atômica (arquivo temporário + troca), nunca deixa o arquivo pela metade;</li>
 *   <li>cópia do estado anterior em {@code horas_extras.json.bak} a cada gravação;</li>
 *   <li>backup automático diário em {@code backups/} (mantém os últimos {@value #KEEP_BACKUPS});</li>
 *   <li>na primeira execução importa o {@code horas_extras.dat} da versão 1, se existir.</li>
 * </ul>
 * Não é thread-safe por si só: os chamadores sincronizam no próprio store.
 */
public class DataStore {

    private static final Logger LOG = Logger.getLogger(DataStore.class.getName());
    public static final String FILE_NAME = "horas_extras.json";
    public static final String LEGACY_FILE_NAME = "horas_extras.dat";
    public static final String BACKUP_DIR = "backups";
    public static final int KEEP_BACKUPS = 30;
    private static final int SCHEMA_VERSION = 2;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss");

    private final Path file;
    private long nextId = 1;

    public Settings settings = new Settings();
    public final List<Category> categories = new ArrayList<>();
    public final List<Entry> entries = new ArrayList<>();
    public final List<Holiday> holidays = new ArrayList<>();

    private DataStore(Path file) {
        this.file = file;
    }

    /**
     * Abre (ou cria) o banco no diretório informado. Na criação, procura o arquivo da versão 1
     * no próprio diretório de dados e nos diretórios adicionais informados (ex.: pasta do executável).
     */
    public static DataStore open(Path dir, List<Path> legacyDirs) throws IOException {
        Files.createDirectories(dir);
        DataStore s = new DataStore(dir.resolve(FILE_NAME));
        if (Files.exists(s.file)) {
            s.load(Files.readString(s.file, StandardCharsets.UTF_8));
            s.dailyBackup();
        } else {
            s.createDefaults();
            List<Path> candidates = new ArrayList<>();
            candidates.add(dir);
            candidates.addAll(legacyDirs);
            for (Path c : candidates) {
                Path legacy = c.resolve(LEGACY_FILE_NAME);
                if (Files.isRegularFile(legacy)) {
                    try {
                        int n = s.importLegacy(LegacyImporter.read(legacy));
                        LOG.info("Importados " + n + " lançamentos da versão anterior: " + legacy);
                    } catch (IOException e) {
                        // não impede o uso; o usuário pode importar depois em Configurações
                        LOG.log(Level.WARNING, "Não foi possível importar " + legacy, e);
                    }
                    break;
                }
            }
            s.save();
            s.dailyBackup();
        }
        return s;
    }

    public static DataStore open(Path dir) throws IOException {
        return open(dir, List.of());
    }

    public Path file() { return file; }

    public Path backupDir() { return file.resolveSibling(BACKUP_DIR); }

    public long nextId() { return nextId++; }

    // ─── Consultas ──────────────────────────────────────────────────────────

    public Optional<Entry> entry(Long id) { return find(entries, e -> e.id, id); }
    public Optional<Category> category(Long id) { return find(categories, c -> c.id, id); }
    public Optional<Holiday> holiday(Long id) { return find(holidays, h -> h.id, id); }

    public String categoryName(Long id) {
        return category(id).map(c -> c.name).orElse("Sem categoria");
    }

    /** Categoria sugerida para a data: a marcada para domingos/feriados ou para dias comuns. */
    public Optional<Category> suggestedCategory(boolean fullRateDay) {
        String auto = fullRateDay ? Category.AUTO_HOLIDAY : Category.AUTO_WEEKDAY;
        return categories.stream().filter(c -> c.active && auto.equals(c.auto)).findFirst()
            .or(() -> categories.stream().filter(c -> c.active).findFirst());
    }

    private static <T> Optional<T> find(List<T> list, Function<T, Long> id, Long wanted) {
        if (wanted == null) return Optional.empty();
        return list.stream().filter(x -> wanted.equals(id.apply(x))).findFirst();
    }

    // ─── Persistência ───────────────────────────────────────────────────────

    public String toJson() {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("app", "horas-extras");
        root.put("schemaVersion", SCHEMA_VERSION);
        root.put("nextId", nextId);
        root.put("settings", settings.toMap());
        root.put("categories", categories.stream().map(Category::toMap).toList());
        root.put("holidays", holidays.stream().map(Holiday::toMap).toList());
        root.put("entries", entries.stream().map(Entry::toMap).toList());
        return Json.pretty(root);
    }

    public void save() {
        try {
            Path tmp = file.resolveSibling(FILE_NAME + ".tmp");
            Files.writeString(tmp, toJson(), StandardCharsets.UTF_8);
            if (Files.exists(file))
                Files.copy(file, file.resolveSibling(FILE_NAME + ".bak"), StandardCopyOption.REPLACE_EXISTING);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new StorageException("Não foi possível salvar os dados em " + file + ": " + e.getMessage(), e);
        }
    }

    private void load(String json) {
        Map<String, Object> root = Json.parseObject(json);
        Object app = root.get("app");
        if (app != null && !"horas-extras".equals(app))
            throw new IllegalArgumentException("O arquivo não é um backup do Horas Extras.");
        if (!root.containsKey("entries"))
            throw new IllegalArgumentException("O arquivo não contém lançamentos do Horas Extras.");
        int schema = JsonMap.integer(root, "schemaVersion", SCHEMA_VERSION);
        if (schema > SCHEMA_VERSION)
            throw new IllegalArgumentException("Este arquivo foi criado por uma versão mais nova do Horas Extras. Atualize o programa.");

        settings = Settings.fromMap(JsonMap.object(root, "settings"));
        categories.clear();
        holidays.clear();
        entries.clear();
        JsonMap.objects(root, "categories").forEach(m -> categories.add(Category.fromMap(m)));
        JsonMap.objects(root, "holidays").forEach(m -> holidays.add(Holiday.fromMap(m)));
        JsonMap.objects(root, "entries").forEach(m -> entries.add(Entry.fromMap(m)));
        Long stored = JsonMap.lng(root, "nextId");
        long maxId = 0;
        for (Category c : categories) maxId = Math.max(maxId, c.id);
        for (Holiday h : holidays) maxId = Math.max(maxId, h.id);
        for (Entry e : entries) maxId = Math.max(maxId, e.id);
        nextId = Math.max(stored == null ? 1 : stored, maxId + 1);
        if (categories.isEmpty()) createDefaults();
    }

    private void createDefaults() {
        categories.add(Category.of(nextId(), "Hora extra 50%", 50, "#129e43", Category.AUTO_WEEKDAY));
        categories.add(Category.of(nextId(), "Hora extra 100%", 100, "#2563c9", Category.AUTO_HOLIDAY));
    }

    // ─── Backup e restauração ───────────────────────────────────────────────

    public record BackupFile(String name, long size, LocalDateTime modified) {}

    /** Cria o backup automático do dia, se ainda não existir, e remove os mais antigos. */
    public void dailyBackup() {
        try {
            Path dir = backupDir();
            Files.createDirectories(dir);
            Path today = dir.resolve("automatico_" + LocalDate.now() + ".json");
            if (!Files.exists(today) && Files.exists(file)) Files.copy(file, today);
            List<Path> autos = new ArrayList<>();
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "automatico_*.json")) {
                ds.forEach(autos::add);
            }
            autos.sort(Comparator.comparing(Path::toString).reversed());
            for (int i = KEEP_BACKUPS; i < autos.size(); i++) Files.deleteIfExists(autos.get(i));
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Falha no backup automático", e);
        }
    }

    public List<BackupFile> backups() {
        List<BackupFile> out = new ArrayList<>();
        Path dir = backupDir();
        if (!Files.isDirectory(dir)) return out;
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.json")) {
            for (Path p : ds) {
                out.add(new BackupFile(p.getFileName().toString(), Files.size(p),
                    LocalDateTime.ofInstant(Files.getLastModifiedTime(p).toInstant(), java.time.ZoneId.systemDefault())
                        .truncatedTo(ChronoUnit.SECONDS)));
            }
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Falha ao listar backups", e);
        }
        out.sort(Comparator.comparing(BackupFile::modified).reversed());
        return out;
    }

    /** Conteúdo de um backup da pasta {@code backups} (nome validado contra navegação de diretórios). */
    public String readBackup(String name) throws IOException {
        if (name == null || !name.matches("[A-Za-z0-9_.-]+\\.json"))
            throw new IllegalArgumentException("Nome de backup inválido.");
        Path p = backupDir().resolve(name);
        if (!Files.isRegularFile(p)) throw new IllegalArgumentException("Backup não encontrado.");
        return Files.readString(p, StandardCharsets.UTF_8);
    }

    /**
     * Substitui todos os dados pelo conteúdo do backup. Antes, guarda o estado atual em
     * {@code backups/antes-da-restauracao_*.json}. Se o conteúdo for inválido nada é alterado.
     * @return quantidade de lançamentos restaurados
     */
    public int restore(String json) {
        DataStore probe = new DataStore(file);
        probe.load(json);   // valida antes de tocar nos dados atuais
        try {
            Files.createDirectories(backupDir());
            Files.writeString(backupDir().resolve("antes-da-restauracao_" + LocalDateTime.now().format(STAMP) + ".json"),
                toJson(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new StorageException("Não foi possível guardar a cópia de segurança antes da restauração: " + e.getMessage(), e);
        }
        settings = probe.settings;
        categories.clear();
        categories.addAll(probe.categories);
        holidays.clear();
        holidays.addAll(probe.holidays);
        entries.clear();
        entries.addAll(probe.entries);
        nextId = probe.nextId;
        save();
        return entries.size();
    }

    // ─── Importação da versão 1 ─────────────────────────────────────────────

    /**
     * Converte os registros da versão 1. A categoria é escolhida pela data (domingos e feriados → 100%).
     * Registros idênticos a lançamentos já existentes são ignorados, então importar duas vezes é seguro.
     * @return quantidade importada
     */
    public int importLegacy(List<OvertimeEntry> legacy) {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        OvertimeCalculator calc = new OvertimeCalculator(new HolidayCalendar(holidays));
        Set<String> existing = new HashSet<>();
        for (Entry e : entries) existing.add(key(e));
        int n = 0;
        List<OvertimeEntry> sorted = new ArrayList<>(legacy);
        sorted.sort(Comparator.comparing(OvertimeEntry::date)
            .thenComparing(o -> o.startTime() == null ? java.time.LocalTime.MIN : o.startTime()));
        for (OvertimeEntry old : sorted) {
            Entry e = LegacyImporter.convert(old, now);
            if (e.minutes <= 0 || !existing.add(key(e))) continue;
            if (e.isCredit())
                e.categoryId = suggestedCategory(calc.isFullRateDay(e.date)).map(c -> c.id).orElse(null);
            e.id = nextId();
            entries.add(e);
            n++;
        }
        return n;
    }

    private static String key(Entry e) {
        return e.type + "|" + e.date + "|" + e.start + "|" + e.minutes;
    }

    public static class StorageException extends RuntimeException {
        public StorageException(String msg, Throwable cause) { super(msg, cause); }
    }
}
