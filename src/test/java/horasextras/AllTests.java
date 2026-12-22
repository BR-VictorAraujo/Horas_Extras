package horasextras;

import horasextras.domain.ApiException;
import horasextras.domain.EntryService;
import horasextras.domain.HolidayCalendar;
import horasextras.domain.OvertimeCalculator;
import horasextras.domain.ReportService;
import horasextras.domain.SettingsService;
import horasextras.export.ReportExporter;
import horasextras.json.Json;
import horasextras.model.Category;
import horasextras.model.Entry;
import horasextras.store.DataStore;

import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Testes automatizados sem dependências externas. Execução: {@code java -cp <classes> horasextras.AllTests}.
 * Retorna código de saída 1 se algum teste falhar.
 */
public final class AllTests {

    /** "Agora" fixo: quinta-feira, 05/11/2026 12:00. */
    private static final Clock CLOCK = Clock.fixed(
        LocalDateTime.of(2026, 11, 5, 12, 0).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());

    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        test("cálculo: duração, virada de dia e horas noturnas", AllTests::calc);
        test("cálculo: feriados nacionais fixos e Sexta-feira Santa", AllTests::holidays);
        test("cálculo: intervalo é descontado do período", AllTests::breakDeducted);
        test("json: ida e volta com acentos e escapes", AllTests::jsonRoundTrip);
        test("banco novo: tipos padrão 50% e 100%", AllTests::defaults);
        test("migração: importa horas_extras.dat da versão 1 sem duplicar", AllTests::legacyMigration);
        test("persistência: salvar e reabrir preserva dados e IDs", AllTests::persistence);
        test("lançamento: sugestão de tipo por domingo/feriado", AllTests::suggestion);
        test("lançamento: editar, duplicar e excluir", AllTests::editDuplicateDelete);
        test("validação: sobreposição, futuro, intervalo e duplicidade", AllTests::validations);
        test("alertas: limite diário de 2h e saldo negativo", AllTests::warnings);
        test("tipos: criar, padrão automático e exclusão protegida", AllTests::categories);
        test("painel: totais do mês, ano, dias e comparação", AllTests::dashboard);
        test("relatório: totais, saldo anterior e adicional", AllTests::report);
        test("backup: restaurar valida e guarda cópia do estado atual", AllTests::backupRestore);
        test("backup: automático diário", AllTests::dailyBackup);
        test("exportação CSV: separador, BOM e proteção contra fórmulas", AllTests::csvExport);
        test("exportação PDF: gera arquivo válido com várias páginas", AllTests::pdfExport);
        test("exportação PDF: descrição longa não é cortada", AllTests::pdfLongDescription);
        System.out.printf("%n%d teste(s) aprovados, %d com falha%n", passed, failed);
        if (failed > 0) System.exit(1);
    }

    // ─── Cálculo ────────────────────────────────────────────────────────────

    static void calc() {
        OvertimeCalculator c = new OvertimeCalculator(new HolidayCalendar(List.of()));
        var b = c.breakdown(LocalDate.of(2026, 11, 4), LocalTime.of(18, 0), LocalTime.of(20, 0));
        eq(120, b.total()); eq(0, b.night());
        var n = c.breakdown(LocalDate.of(2026, 10, 31), LocalTime.of(22, 0), LocalTime.of(1, 30));
        eq(210, n.total()); eq(210, n.night());
        eq(1440, OvertimeCalculator.durationMinutes(LocalTime.of(10, 0), LocalTime.of(10, 0)));
    }

    static void holidays() {
        HolidayCalendar h = new HolidayCalendar(List.of());
        check(h.isHoliday(LocalDate.of(2026, 12, 25)), "Natal");
        check(h.isHoliday(LocalDate.of(2026, 11, 20)), "Consciência Negra");
        check(h.isHoliday(LocalDate.of(2026, 4, 3)), "Sexta-feira Santa 2026 (Páscoa em 05/04)");
        check(h.isHoliday(LocalDate.of(2025, 4, 18)), "Sexta-feira Santa 2025");
        check(!h.isHoliday(LocalDate.of(2026, 11, 4)), "dia comum");
    }

    static void breakDeducted() throws Exception {
        Env env = new Env();
        Entry e = env.service.create(env.credit("2026-11-04", "13:00", "19:00", 60)).entry();
        eq(300, e.minutes);
        eq(60, e.breakMinutes);
        Map<String, Object> p = env.service.preview(map("date", "2026-11-04", "start", "13:00", "end", "19:00", "breakMinutes", 30));
        eq(360, p.get("gross"));
        eq(330, p.get("minutes"));
    }

    static void jsonRoundTrip() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("texto", "Ação \"especial\"\n\t<script>\\ ✓");
        m.put("n", 42L);
        m.put("d", 1.5);
        m.put("lista", List.of(1L, "a", true));
        m.put("nulo", null);
        eq(m, Json.parse(Json.write(m)));
        eq(m, Json.parse(Json.pretty(m)));
    }

    // ─── Persistência e migração ────────────────────────────────────────────

    static void defaults() throws Exception {
        DataStore s = DataStore.open(Files.createTempDirectory("he-def"));
        eq(2, s.categories.size());
        eq(50, s.suggestedCategory(false).orElseThrow().rate);
        eq(100, s.suggestedCategory(true).orElseThrow().rate);
    }

    static void legacyMigration() throws Exception {
        Path dir = Files.createTempDirectory("he-legacy");
        Path dat = dir.resolve("horas_extras.dat");
        writeLegacy(dat);
        DataStore s = DataStore.open(dir);
        eq(4, s.entries.size());
        check(s.entries.stream().allMatch(e -> e.legacy), "marcados como importados");
        Entry first = s.entries.get(0);
        eq(LocalTime.of(2, 0), first.end);
        eq(180, first.minutes);
        eq("Atualização", first.description);
        eq(50, s.category(first.categoryId).orElseThrow().rate);
        Entry sunday = s.entries.stream().filter(e -> e.date.equals(LocalDate.of(2026, 11, 1))).findFirst().orElseThrow();
        eq(100, s.category(sunday.categoryId).orElseThrow().rate);
        eq("NWSD-2846", s.entries.stream().filter(e -> e.minutes == 75).findFirst().orElseThrow().ticket);
        check(Files.exists(dat), "arquivo antigo preservado");
        EntryService es = new EntryService(s, CLOCK);
        eq(180 - 120 + 75 + 60, es.balance());

        // reabrir não importa de novo; importar manualmente o mesmo arquivo também não duplica
        DataStore again = DataStore.open(dir);
        eq(4, again.entries.size());
        eq(0, again.importLegacy(horasextras.legacy.LegacyImporter.read(dat)));
    }

    static void persistence() throws Exception {
        Env env = new Env();
        long id = env.service.create(env.credit("2026-11-03", "18:00", "19:00", 0)).entry().id;
        env.settings.updateSettings(map("name", "Victor", "theme", "dark"));
        DataStore again = DataStore.open(env.dir);
        eq(env.store.entries.size(), again.entries.size());
        eq(id, again.entry(id).orElseThrow().id);
        eq("dark", again.settings.theme);
        eq("Victor", again.settings.name);
        check(again.nextId() > id, "nextId continua após o maior ID");
        check(Files.exists(env.dir.resolve("horas_extras.json.bak")), "cópia .bak gerada");
    }

    // ─── Lançamentos ────────────────────────────────────────────────────────

    static void suggestion() throws Exception {
        Env env = new Env();
        Map<String, Object> sunday = env.service.preview(map("date", "2026-11-01"));
        eq(env.p100.id, sunday.get("suggestedCategoryId"));
        Map<String, Object> holiday = env.service.preview(map("date", "2026-11-02"));
        eq("Finados", holiday.get("holiday"));
        eq(env.p100.id, holiday.get("suggestedCategoryId"));
        eq(env.p50.id, env.service.preview(map("date", "2026-11-04")).get("suggestedCategoryId"));
    }

    static void editDuplicateDelete() throws Exception {
        Env env = new Env();
        Entry e = env.service.create(env.credit("2026-11-03", "18:00", "19:00", 0)).entry();
        Map<String, Object> upd = env.credit("2026-11-03", "18:00", "20:15", 15);
        upd.put("description", "Deploy noturno");
        env.service.update(e.id, upd);
        Entry saved = env.store.entry(e.id).orElseThrow();
        eq(120, saved.minutes);
        eq("Deploy noturno", saved.description);

        // duplicar para domingo troca a categoria sugerida automaticamente
        Entry dup = env.service.duplicate(e.id, LocalDate.of(2026, 11, 1)).entry();
        eq(env.p100.id, dup.categoryId);
        eq(120, dup.minutes);
        env.service.delete(dup.id);
        check(env.store.entry(dup.id).isEmpty(), "excluído");
        expectError(404, () -> env.service.delete(dup.id));
    }

    static void validations() throws Exception {
        Env env = new Env();
        env.service.create(env.credit("2026-11-03", "18:00", "20:00", 0));
        expectError(409, () -> env.service.create(env.credit("2026-11-03", "19:00", "21:00", 0)));       // sobreposição
        expectError(422, () -> env.service.create(env.credit("2026-11-06", "18:00", "19:00", 0)));       // futuro
        expectError(422, () -> env.service.create(env.credit("2026-11-05", "13:00", "14:00", 0)));       // ainda não ocorreu
        expectError(422, () -> env.service.create(env.credit("2026-11-02", "18:00", "19:00", 60)));      // intervalo = período
        expectError(422, () -> env.service.create(env.credit("2026-11-02", "18:00", "18:00", 0)));       // início = fim
        Map<String, Object> noCat = env.credit("2026-11-02", "08:00", "09:00", 0);
        noCat.remove("categoryId");
        expectError(422, () -> env.service.create(noCat));
        env.service.create(debit("2026-11-04", 60));
        expectError(409, () -> env.service.create(debit("2026-11-04", 60)));                         // duplicidade
        // virada de dia: 23:00 → 01:00 é aceito e não conflita com o dia seguinte às 02:00
        env.service.create(env.credit("2026-11-01", "23:00", "01:00", 0));
        env.service.create(env.credit("2026-11-02", "02:00", "03:00", 0));
        expectError(409, () -> env.service.create(env.credit("2026-11-02", "00:30", "01:30", 0)));
    }

    static void warnings() throws Exception {
        Env env = new Env();
        eq(0, env.service.create(env.credit("2026-11-03", "18:00", "20:00", 0)).warnings().size());
        eq(1, env.service.create(env.credit("2026-11-03", "21:00", "22:00", 0)).warnings().size());
        env.settings.updateSettings(map("dailyLimitWarning", false));
        eq(0, env.service.create(env.credit("2026-11-03", "22:00", "22:30", 0)).warnings().size());
        var w = env.service.create(debit("2026-11-04", 300)).warnings();
        check(w.size() == 1 && w.get(0).contains("negativo"), "saldo negativo avisado: " + w);
    }

    static void categories() throws Exception {
        Env env = new Env();
        Category sob = env.settings.saveCategory(null, map("name", "Sobreaviso", "rate", 33, "color", "#aa5500", "auto", "WEEKDAY"));
        eq(sob.id, env.store.suggestedCategory(false).orElseThrow().id);
        eq("", env.p50.auto);   // só um tipo é a sugestão de dia comum
        expectError(422, () -> env.settings.saveCategory(null, map("name", "sobreaviso", "rate", 10)));
        Map<String, Object> in = env.credit("2026-11-03", "18:00", "19:00", 0);
        in.put("categoryId", sob.id);
        env.service.create(in);
        expectError(409, () -> env.settings.deleteCategory(sob.id));
        env.settings.deleteCategory(env.p50.id);
        check(env.store.category(env.p50.id).isEmpty(), "tipo sem uso excluído");
    }

    // ─── Painel e relatório ─────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    static void dashboard() throws Exception {
        Env env = new Env();
        env.service.create(env.credit("2026-11-03", "18:00", "20:00", 0));
        env.service.create(env.credit("2026-11-04", "18:00", "19:00", 0));
        env.service.create(env.credit("2026-11-04", "21:00", "21:30", 0));
        env.service.create(env.credit("2026-10-20", "18:00", "19:00", 0));
        env.service.create(env.credit("2025-11-20", "18:00", "19:00", 0));
        env.service.create(debit("2026-11-02", 60));
        Map<String, Object> d = env.reports.dashboard(YearMonth.of(2026, 11));
        Map<String, Object> k = (Map<String, Object>) d.get("kpi");
        eq(210, k.get("month"));
        eq(2, k.get("monthDays"));
        eq(60, k.get("prevMonth"));
        eq(270, k.get("year"));
        eq(60, k.get("prevYearToDate"));
        eq(60, k.get("monthCompensated"));
        eq(270 + 60 - 60, k.get("balance"));
        eq(12, ((List<?>) d.get("monthly")).size());
        eq(6, ((List<?>) d.get("recent")).size());
        eq("Finados", ((Map<String, Object>) d.get("holidays")).get("2026-11-02"));
    }

    @SuppressWarnings("unchecked")
    static void report() throws Exception {
        Env env = new Env();
        env.service.create(env.credit("2026-10-10", "18:00", "20:00", 0));
        env.service.create(env.credit("2026-11-01", "09:00", "11:00", 0));   // domingo → 100%
        env.service.create(env.credit("2026-11-03", "18:00", "19:00", 0));
        env.service.create(debit("2026-11-04", 30));
        Map<String, Object> rep = env.reports.report(new ReportService.Filter(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), null, null, null));
        Map<String, Object> t = (Map<String, Object>) rep.get("totals");
        eq(180, t.get("credit"));
        eq(30, t.get("debit"));
        eq(150, t.get("net"));
        eq(120, t.get("balanceBefore"));
        eq(270, t.get("balanceAfter"));
        eq(120 * 2 + 90, t.get("weighted"));   // 2h a 100% + 1h a 50%
        eq(2, ((List<?>) rep.get("byCategory")).size());
    }

    // ─── Backup ─────────────────────────────────────────────────────────────

    static void backupRestore() throws Exception {
        Env env = new Env();
        env.service.create(env.credit("2026-11-03", "18:00", "19:00", 0));
        String snapshot = env.store.toJson();
        env.service.create(env.credit("2026-11-04", "18:00", "19:00", 0));
        eq(2, env.store.entries.size());

        try {
            env.store.restore("{\"foo\": 1}");
            throw new AssertionError("conteúdo inválido aceito");
        } catch (IllegalArgumentException expected) { }
        eq(2, env.store.entries.size());   // nada mudou

        eq(1, env.store.restore(snapshot));
        eq(1, DataStore.open(env.dir).entries.size());
        check(env.store.backups().stream().anyMatch(b -> b.name().startsWith("antes-da-restauracao_")), "cópia anterior guardada");
        // novo lançamento após restaurar não reutiliza IDs
        long id = env.service.create(env.credit("2026-11-04", "18:00", "19:00", 0)).entry().id;
        check(env.store.entries.stream().filter(e -> e.id == id).count() == 1, "ID único");
    }

    static void dailyBackup() throws Exception {
        Path dir = Files.createTempDirectory("he-bkp");
        DataStore.open(dir);
        DataStore.open(dir);   // na abertura de um banco existente
        Path today = dir.resolve("backups").resolve("automatico_" + LocalDate.now() + ".json");
        check(Files.exists(today), "backup do dia criado");
        Files.createDirectories(dir.resolve("backups"));
        for (int i = 1; i <= 40; i++)
            Files.writeString(dir.resolve("backups").resolve("automatico_2020-01-" + String.format("%02d", Math.min(i, 28)) + "_" + i + ".json"), "{}");
        DataStore.open(dir);
        long autos;
        try (var st = Files.list(dir.resolve("backups"))) {
            autos = st.filter(p -> p.getFileName().toString().startsWith("automatico_")).count();
        }
        eq(DataStore.KEEP_BACKUPS, autos);
        check(Files.exists(today), "o mais recente é mantido");
    }

    // ─── Exportações ────────────────────────────────────────────────────────

    static void csvExport() throws Exception {
        Env env = new Env();
        Map<String, Object> in = env.credit("2026-11-03", "18:00", "19:30", 0);
        in.put("description", "=HYPERLINK(\"x\"); teste");
        env.service.create(in);
        env.service.create(debit("2026-11-04", 60));
        String csv = new String(ReportExporter.entriesCsv(env.reports.views(env.reports.query(ReportService.Filter.all()))), StandardCharsets.UTF_8);
        check(csv.startsWith("﻿"), "BOM");
        check(csv.contains("\"'=HYPERLINK(\"\"x\"\"); teste\""), "fórmula neutralizada: " + csv);
        check(csv.contains(";-1h00;-1,00;"), "compensação negativa sem aspas");
        check(csv.contains("Hora extra 50%"), "tipo de hora extra");
    }

    static void pdfExport() throws Exception {
        Env env = new Env();
        LocalDate d = LocalDate.of(2026, 1, 5);
        for (int i = 0; i < 70; i++, d = d.plusDays(3))
            env.service.create(env.credit(d.toString(), "18:00", "19:00", 0));
        var bos = new java.io.ByteArrayOutputStream();
        ReportExporter.reportPdf(env.reports.report(ReportService.Filter.all()), bos);
        String head = new String(bos.toByteArray(), 0, 8, StandardCharsets.ISO_8859_1);
        check(head.startsWith("%PDF-1."), "cabeçalho PDF");
        String all = new String(bos.toByteArray(), StandardCharsets.ISO_8859_1);
        check(all.contains("/Count 3") || all.contains("/Count 4"), "várias páginas");
        String txt = new String(ReportExporter.reportTxt(env.reports.report(ReportService.Filter.all())), StandardCharsets.UTF_8);
        check(txt.contains("Saldo acumulado: +70h00"), "texto com saldo");
    }

    /** Mesma quantidade de lançamentos: com descrições longas, as linhas crescem e ocupam mais páginas. */
    static void pdfLongDescription() throws Exception {
        check(pdfPages("Curta") == 1, "descrições curtas cabem em uma página");
        check(pdfPages("Alinhamento com o integrador que se estendeu além do previsto. ".repeat(7)) > 1,
            "descrições longas ocupam mais linhas");
    }

    static int pdfPages(String description) throws Exception {
        Env env = new Env();
        LocalDate d = LocalDate.of(2026, 1, 5);
        for (int i = 0; i < 12; i++, d = d.plusDays(3)) {
            Map<String, Object> e = new java.util.HashMap<>(env.credit(d.toString(), "18:00", "19:00", 0));
            e.put("description", description);
            env.service.create(e);
        }
        var bos = new java.io.ByteArrayOutputStream();
        ReportExporter.reportPdf(env.reports.report(ReportService.Filter.all()), bos);
        return bos.toString(StandardCharsets.ISO_8859_1).split("/Type /Page /", -1).length - 1;
    }

    // ─── Ambiente ───────────────────────────────────────────────────────────

    static final class Env {
        final Path dir = Files.createTempDirectory("he-test");
        final DataStore store = DataStore.open(dir);
        final EntryService service = new EntryService(store, CLOCK);
        final ReportService reports = new ReportService(store, service);
        final SettingsService settings = new SettingsService(store);
        final Category p50 = store.suggestedCategory(false).orElseThrow();
        final Category p100 = store.suggestedCategory(true).orElseThrow();

        Env() throws Exception { }

        Map<String, Object> credit(String date, String start, String end, int brk) {
            OvertimeCalculator calc = service.calculator();
            long cat = calc.isFullRateDay(LocalDate.parse(date)) ? p100.id : p50.id;
            return map("type", "CREDITO", "date", date, "start", start, "end", end, "breakMinutes", brk,
                "categoryId", cat, "description", "Atendimento");
        }
    }

    static Map<String, Object> debit(String date, int minutes) {
        return map("type", "DEBITO", "date", date, "minutes", minutes, "description", "Folga");
    }

    static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** Grava um horas_extras.dat como a versão 1 (classes do pacote padrão em src/test/java). */
    static void writeLegacy(Path dat) throws Exception {
        Class<?> oe = Class.forName("OvertimeEntry");
        @SuppressWarnings({"unchecked", "rawtypes"})
        Object credito = Enum.valueOf((Class) Class.forName("EntryType"), "CREDITO");
        @SuppressWarnings({"unchecked", "rawtypes"})
        Object debito = Enum.valueOf((Class) Class.forName("EntryType"), "DEBITO");
        var ctor = oe.getConstructor(String.class, String.class, LocalDate.class, LocalTime.class, double.class, String.class, Class.forName("EntryType"));
        List<Object> list = new ArrayList<>();
        list.add(ctor.newInstance("ALECE", "NWSD-2974", LocalDate.of(2026, 5, 18), LocalTime.of(23, 0), 3.0, "Atualização", credito));
        list.add(ctor.newInstance("", "", LocalDate.of(2026, 5, 21), LocalTime.MIDNIGHT, 2.0, "Consulta", debito));
        list.add(ctor.newInstance("CARACOL", "nwsd-2846", LocalDate.of(2026, 7, 16), LocalTime.of(18, 20), 1.25, "XML", credito));
        list.add(ctor.newInstance("", "", LocalDate.of(2026, 11, 1), LocalTime.of(9, 0), 1.0, "Domingo", credito));
        try (ObjectOutputStream out = new ObjectOutputStream(Files.newOutputStream(dat))) {
            out.writeObject(list);
        }
    }

    // ─── Mini framework ─────────────────────────────────────────────────────

    interface Body { void run() throws Exception; }

    static void test(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("  ok    " + name);
        } catch (Throwable t) {
            failed++;
            System.out.println("  FALHA " + name + " -> " + t);
            for (StackTraceElement el : t.getStackTrace()) {
                if (el.getClassName().startsWith("horasextras")) { System.out.println("        em " + el); break; }
            }
        }
    }

    static void check(boolean cond, String what) {
        if (!cond) throw new AssertionError(what);
    }

    static void eq(Object expected, Object actual) {
        boolean same = expected instanceof Number a && actual instanceof Number b
            ? a.longValue() == b.longValue() : java.util.Objects.equals(expected, actual);
        if (!same) throw new AssertionError("esperado <" + expected + "> mas foi <" + actual + ">");
    }

    static void expectError(int status, Body body) throws Exception {
        try {
            body.run();
        } catch (ApiException e) {
            if (e.status != status) throw new AssertionError("esperado erro " + status + " mas foi " + e.status + ": " + e.getMessage());
            return;
        }
        throw new AssertionError("esperado erro " + status + ", mas a operação foi aceita");
    }
}
