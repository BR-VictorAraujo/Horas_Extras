package horasextras.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import horasextras.App;
import horasextras.domain.ApiException;
import horasextras.domain.EntryService;
import horasextras.domain.ReportService;
import horasextras.domain.SettingsService;
import horasextras.export.ReportExporter;
import horasextras.json.Json;
import horasextras.legacy.LegacyImporter;
import horasextras.legacy.OvertimeEntry;
import horasextras.model.EntryType;
import horasextras.store.DataStore;

import java.awt.Desktop;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servidor HTTP local (somente 127.0.0.1): API JSON em {@code /api/*} e a interface (recursos em {@code /web}).
 * Todas as operações sobre os dados são serializadas no {@link DataStore}.
 */
public class WebServer {

    private static final Logger LOG = Logger.getLogger(WebServer.class.getName());
    private static final int MAX_BODY = 20 * 1024 * 1024;
    private static final Pattern ID_PATH = Pattern.compile("^/api/([a-z-]+)/(\\d+)(/[a-z-]+)?$");

    private final DataStore store;
    private final EntryService entries;
    private final ReportService reports;
    private final SettingsService settings;
    private final Clock clock;
    private HttpServer server;

    public WebServer(DataStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
        this.entries = new EntryService(store, clock);
        this.reports = new ReportService(store, entries);
        this.settings = new SettingsService(store);
    }

    public void start(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 50);
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newFixedThreadPool(6, r -> {
            Thread t = new Thread(r, "http");
            t.setDaemon(true);
            return t;
        }));
        server.start();
    }

    public int port() { return server.getAddress().getPort(); }

    public void stop() {
        if (server != null) server.stop(0);
    }

    // ─── Despacho ───────────────────────────────────────────────────────────

    private void handle(HttpExchange ex) throws IOException {
        try (ex) {
            String path = ex.getRequestURI().getPath();
            try {
                // só atende pelo próprio computador (protege contra páginas maliciosas usando DNS rebinding)
                String host = ex.getRequestHeaders().getFirst("Host");
                if (host == null || !host.matches("(localhost|127\\.0\\.0\\.1)(:\\d+)?"))
                    throw new ApiException(403, "Acesso permitido apenas neste computador.");
                if (path.startsWith("/api/")) api(ex, path);
                else staticFile(ex, path);
            } catch (ApiException e) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("error", e.getMessage());
                if (!e.fieldErrors.isEmpty()) body.put("fields", e.fieldErrors);
                json(ex, e.status, body);
            } catch (IllegalArgumentException e) {
                json(ex, 400, Map.of("error", e.getMessage() == null ? "Requisição inválida." : e.getMessage()));
            } catch (DataStore.StorageException e) {
                LOG.log(Level.SEVERE, "Falha ao gravar dados", e);
                json(ex, 500, Map.of("error", e.getMessage()));
            } catch (Exception e) {
                LOG.log(Level.SEVERE, "Erro inesperado em " + path, e);
                json(ex, 500, Map.of("error", "Erro inesperado. Tente novamente."));
            }
        }
    }

    private void api(HttpExchange ex, String path) throws IOException {
        String method = ex.getRequestMethod();
        if (!method.equals("GET") && !"fetch".equals(ex.getRequestHeaders().getFirst("X-Requested-With")))
            throw new ApiException(403, "Requisição recusada.");   // impede envio de formulários de outros sites

        if (path.equals("/api/ping")) {
            json(ex, 200, Map.of("app", App.APP_ID, "version", App.VERSION));
            return;
        }
        Map<String, String> q = query(ex);
        Matcher m = ID_PATH.matcher(path);
        Long id = m.matches() ? Long.parseLong(m.group(2)) : null;
        String resource = m.matches() ? m.group(1) + "/:id" + (m.group(3) == null ? "" : m.group(3)) : path.substring(5);
        String route = method + " " + resource;

        synchronized (store) {
            switch (route) {
                case "GET meta" -> json(ex, 200, meta());
                case "PUT settings" -> json(ex, 200, settings.updateSettings(body(ex)).toMap());
                case "GET dashboard" -> json(ex, 200, reports.dashboard(month(q.get("month"))));

                case "GET entries" -> json(ex, 200, Map.of("items", reports.views(reports.query(filter(q)))));
                case "GET entries/export.csv" -> download(ex, "horas_extras.csv", "text/csv; charset=utf-8",
                    ReportExporter.entriesCsv(reports.views(reports.query(filter(q)))));
                case "POST entries" -> saved(ex, 201, entries.create(body(ex)));
                case "POST entries/preview" -> json(ex, 200, entries.preview(body(ex)));
                case "PUT entries/:id" -> saved(ex, 200, entries.update(id, body(ex)));
                case "DELETE entries/:id" -> { entries.delete(id); ok(ex); }
                case "POST entries/:id/duplicate" -> {
                    LocalDate d = date((String) body(ex).get("date"));
                    if (d == null) throw new ApiException(422, "Informe a data.", Map.of("date", "Informe a data."));
                    saved(ex, 201, entries.duplicate(id, d));
                }

                case "GET categories" -> json(ex, 200, Map.of("items", settings.categories()));
                case "POST categories" -> json(ex, 201, settings.saveCategory(null, body(ex)).toMap());
                case "PUT categories/:id" -> json(ex, 200, settings.saveCategory(id, body(ex)).toMap());
                case "DELETE categories/:id" -> { settings.deleteCategory(id); ok(ex); }

                case "GET holidays" -> json(ex, 200, settings.holidays(intParam(q, "year", LocalDate.now(clock).getYear())));
                case "POST holidays" -> json(ex, 201, settings.addHoliday(body(ex)).toMap());
                case "DELETE holidays/:id" -> { settings.deleteHoliday(id); ok(ex); }

                case "GET report" -> json(ex, 200, reports.report(filter(q)));
                case "GET report/export.pdf" -> {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    ReportExporter.reportPdf(reports.report(filter(q)), bos);
                    download(ex, "relatorio_horas_extras.pdf", "application/pdf", bos.toByteArray());
                }
                case "GET report/export.csv" -> download(ex, "relatorio_horas_extras.csv", "text/csv; charset=utf-8",
                    ReportExporter.reportCsv(reports.report(filter(q))));
                case "GET report/export.txt" -> download(ex, "relatorio_horas_extras.txt", "text/plain; charset=utf-8",
                    ReportExporter.reportTxt(reports.report(filter(q))));

                case "GET backup" -> download(ex, "backup_horas_extras.json", "application/json; charset=utf-8",
                    store.toJson().getBytes(StandardCharsets.UTF_8));
                case "GET backups" -> json(ex, 200, Map.of("items", store.backups().stream().map(b -> Map.<String, Object>of(
                    "name", b.name(), "size", b.size(), "modified", b.modified().toString())).toList(),
                    "folder", store.backupDir().toString()));
                case "POST restore" -> {
                    String name = q.get("name");
                    String json = name != null ? store.readBackup(name) : new String(readBody(ex, MAX_BODY), StandardCharsets.UTF_8);
                    int n;
                    try {
                        n = store.restore(stripBom(json));
                    } catch (IllegalArgumentException e) {
                        throw new ApiException(422, e.getMessage() == null || e.getMessage().startsWith("JSON")
                            ? "Arquivo inválido. Selecione um backup do Horas Extras (.json)." : e.getMessage());
                    }
                    json(ex, 200, Map.of("entries", n));
                }
                case "POST import-legacy" -> importLegacy(ex);
                case "POST open-folder" -> {
                    Path dir = "backups".equals(q.get("which")) ? store.backupDir() : store.file().getParent();
                    Files.createDirectories(dir);
                    try {
                        Desktop.getDesktop().open(dir.toFile());
                    } catch (Exception e) {
                        throw new ApiException(500, "Não foi possível abrir a pasta: " + dir);
                    }
                    ok(ex);
                }
                default -> throw new ApiException(404, "Recurso não encontrado.");
            }
        }
    }

    // ─── Rotas ──────────────────────────────────────────────────────────────

    private Map<String, Object> meta() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("version", App.VERSION);
        m.put("settings", store.settings.toMap());
        m.put("categories", store.categories.stream().map(c -> c.toMap()).toList());
        m.put("balance", entries.balance());
        m.put("entryCount", store.entries.size());
        m.put("dataFile", store.file().toString());
        m.put("today", LocalDate.now(clock).toString());
        return m;
    }

    private void importLegacy(HttpExchange ex) throws IOException {
        byte[] data = readBody(ex, MAX_BODY);
        Path tmp = Files.createTempFile("horas_extras_import", ".dat");
        try {
            Files.write(tmp, data);
            List<OvertimeEntry> legacy;
            try {
                legacy = LegacyImporter.read(tmp);
            } catch (Exception e) {
                throw new ApiException(422, "Arquivo não reconhecido. Selecione o arquivo horas_extras.dat da versão anterior.");
            }
            int before = legacy.size();
            int n = store.importLegacy(legacy);
            store.save();
            json(ex, 200, Map.of("imported", n, "skipped", before - n));
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void saved(HttpExchange ex, int status, EntryService.SaveResult r) throws IOException {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", r.entry().id);
        out.put("warnings", r.warnings());
        json(ex, status, out);
    }

    // ─── Parâmetros ─────────────────────────────────────────────────────────

    static ReportService.Filter filter(Map<String, String> q) {
        String type = q.getOrDefault("type", "");
        EntryType t;
        try {
            t = type.isBlank() ? null : EntryType.valueOf(type.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo inválido: " + type);
        }
        return new ReportService.Filter(date(q.get("from")), date(q.get("to")), t, longParam(q, "categoryId"), q.get("q"));
    }

    private static String stripBom(String s) {
        return s.startsWith("﻿") ? s.substring(1) : s;
    }

    private static LocalDate date(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return LocalDate.parse(s);
        } catch (Exception e) {
            throw new IllegalArgumentException("Data inválida: " + s);
        }
    }

    private YearMonth month(String s) {
        if (s == null || s.isBlank()) return YearMonth.now(clock);
        try {
            return YearMonth.parse(s);
        } catch (Exception e) {
            throw new IllegalArgumentException("Mês inválido: " + s);
        }
    }

    private static Long longParam(Map<String, String> q, String k) {
        String v = q.get(k);
        if (v == null || v.isBlank()) return null;
        try {
            return Long.parseLong(v);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Parâmetro inválido: " + k);
        }
    }

    private static int intParam(Map<String, String> q, String k, int def) {
        Long v = longParam(q, k);
        return v == null ? def : v.intValue();
    }

    private static Map<String, String> query(HttpExchange ex) {
        Map<String, String> m = new LinkedHashMap<>();
        String raw = ex.getRequestURI().getRawQuery();
        if (raw == null) return m;
        for (String pair : raw.split("&")) {
            int i = pair.indexOf('=');
            if (i <= 0) continue;
            m.put(URLDecoder.decode(pair.substring(0, i), StandardCharsets.UTF_8),
                  URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    private static Map<String, Object> body(HttpExchange ex) throws IOException {
        return Json.parseObject(new String(readBody(ex, MAX_BODY), StandardCharsets.UTF_8));
    }

    private static byte[] readBody(HttpExchange ex, int max) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            byte[] data = in.readNBytes(max + 1);
            if (data.length > max) throw new ApiException(413, "Conteúdo muito grande.");
            return data;
        }
    }

    // ─── Respostas ──────────────────────────────────────────────────────────

    private static void ok(HttpExchange ex) throws IOException {
        json(ex, 200, Map.of("ok", true));
    }

    private static void json(HttpExchange ex, int status, Object body) throws IOException {
        send(ex, status, "application/json; charset=utf-8", Json.write(body).getBytes(StandardCharsets.UTF_8));
    }

    private static void download(HttpExchange ex, String name, String type, byte[] data) throws IOException {
        String stamped = name.replace(".", "_" + LocalDate.now().format(java.time.format.DateTimeFormatter.BASIC_ISO_DATE) + ".");
        ex.getResponseHeaders().set("Content-Disposition",
            "attachment; filename=\"" + stamped + "\"; filename*=UTF-8''" + URLEncoder.encode(stamped, StandardCharsets.UTF_8));
        send(ex, 200, type, data);
    }

    private static void send(HttpExchange ex, int status, String type, byte[] data) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        ex.getResponseHeaders().set("X-Frame-Options", "DENY");
        ex.sendResponseHeaders(status, data.length == 0 ? -1 : data.length);
        if (data.length > 0) try (OutputStream os = ex.getResponseBody()) { os.write(data); }
    }

    // ─── Arquivos estáticos ─────────────────────────────────────────────────

    private static final Map<String, String> TYPES = Map.of(
        "html", "text/html; charset=utf-8", "css", "text/css; charset=utf-8", "js", "text/javascript; charset=utf-8",
        "svg", "image/svg+xml", "png", "image/png", "ico", "image/x-icon", "woff2", "font/woff2", "json", "application/json");

    private void staticFile(HttpExchange ex, String path) throws IOException {
        if (!ex.getRequestMethod().equals("GET") && !ex.getRequestMethod().equals("HEAD"))
            throw new ApiException(405, "Método não permitido.");
        if (path.equals("/") || !path.contains(".")) path = "/index.html";   // rotas da interface
        if (path.contains("..")) throw new ApiException(404, "Não encontrado.");
        try (InputStream in = WebServer.class.getResourceAsStream("/web" + path)) {
            if (in == null) {
                send(ex, 404, "text/plain; charset=utf-8", "Não encontrado".getBytes(StandardCharsets.UTF_8));
                return;
            }
            String ext = path.substring(path.lastIndexOf('.') + 1);
            if (path.equals("/index.html"))
                ex.getResponseHeaders().set("Content-Security-Policy",
                    "default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'");
            send(ex, 200, TYPES.getOrDefault(ext, "application/octet-stream"), in.readAllBytes());
        }
    }
}
