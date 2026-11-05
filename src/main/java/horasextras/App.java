package horasextras;

import horasextras.desktop.AppWindow;
import horasextras.desktop.ControlWindow;
import horasextras.store.DataStore;
import horasextras.web.WebServer;

import java.awt.GraphicsEnvironment;
import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.logging.FileHandler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/**
 * Ponto de entrada. Inicia o serviço local (somente neste computador) e abre a interface numa janela própria.
 * Fechar a janela encerra o programa.
 * <pre>
 * Opções:
 *   --data &lt;pasta&gt;   pasta dos dados (padrão: %LOCALAPPDATA%\HorasExtras)
 *   --port &lt;n&gt;       porta local (padrão: 8085)
 *   --browser         abre no navegador padrão em vez de janela própria
 *   --headless        sem janela (testes)
 * </pre>
 */
public final class App {

    public static final String APP_ID = "horas-extras";
    public static final String VERSION = "2.0.0";
    public static final String NAME = "Horas Extras";
    private static final int DEFAULT_PORT = 8085;
    private static final Logger LOG = Logger.getLogger(App.class.getName());

    private App() {}

    public static void main(String[] args) throws Exception {
        Path dataDir = dataDir(arg(args, "--data"));
        Files.createDirectories(dataDir);
        setupLogging(dataDir);
        Properties config = config(dataDir);
        int basePort = arg(args, "--port") != null ? Integer.parseInt(arg(args, "--port"))
            : Integer.parseInt(config.getProperty("port", String.valueOf(DEFAULT_PORT)).trim());
        boolean headless = has(args, "--headless") || GraphicsEnvironment.isHeadless();
        boolean useBrowser = has(args, "--browser") || "browser".equalsIgnoreCase(config.getProperty("window", "").trim());
        Path profile = dataDir.resolve("janela");

        // Instância única por pasta de dados: um segundo clique (ou duplo clique repetido) só traz a janela para a frente.
        if (!acquireInstanceLock(dataDir)) {
            LOG.info("Já existe uma instância usando " + dataDir);
            if (!headless) bringExistingToFront(basePort, useBrowser);
            return;
        }

        DataStore store;
        try {
            store = DataStore.open(dataDir, legacyDirs());
        } catch (Exception e) {
            LOG.log(Level.SEVERE, "Falha ao abrir dados", e);
            ControlWindow.fatal(headless, "Não foi possível abrir os dados em\n" + dataDir + "\n\n" + e.getMessage()
                + "\n\nSe o arquivo foi danificado, restaure um backup da pasta \"backups\".");
            return;
        }

        WebServer server = new WebServer(store, Clock.systemDefaultZone());
        int port = start(server, basePort);
        if (port < 0) {
            ControlWindow.fatal(headless, "Não foi possível iniciar: as portas " + basePort + "–" + (basePort + 9) + " estão ocupadas.");
            return;
        }
        String url = localUrl(port);
        LOG.info("Iniciado em " + url + " (dados: " + store.file() + ")");
        System.out.println(NAME + " " + VERSION + " em " + url + "  —  dados: " + store.file());
        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
        if (headless) return;

        Optional<Process> window = useBrowser ? Optional.empty() : AppWindow.findBrowser().flatMap(b -> AppWindow.open(b, url, profile));
        if (window.isEmpty()) {
            AppWindow.openBrowser(url);
            ControlWindow.show(url, dataDir, server);
            return;
        }
        Thread watcher = new Thread(() -> watch(window.get(), profile, url, dataDir, server), "janela");
        watcher.setDaemon(false);
        watcher.start();
    }

    /**
     * Encerra o programa quando a janela é fechada. O Edge/Chrome mantém o arquivo {@code lockfile} do perfil
     * aberto (e bloqueado) enquanto houver janela; isso funciona mesmo quando o navegador reinicia o próprio
     * processo ao abrir (comum na primeira execução de um perfil novo).
     */
    private static void watch(Process window, Path profile, String url, Path dataDir, WebServer server) {
        Path lock = profile.resolve("lockfile");
        try {
            long deadline = System.currentTimeMillis() + 20_000;
            while (!browserRunning(lock) && System.currentTimeMillis() < deadline) Thread.sleep(300);
            if (!browserRunning(lock)) {
                // não foi possível acompanhar a janela: oferece a janela de controle para encerrar
                LOG.info("Janela não detectada; usando janela de controle");
                ControlWindow.show(url, dataDir, server);
                return;
            }
            int misses = 0;
            while (misses < 3) {   // três verificações seguidas sem navegador = janela fechada
                Thread.sleep(1000);
                misses = browserRunning(lock) ? 0 : misses + 1;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        LOG.info("Janela fechada; encerrando");
        server.stop();
        System.exit(0);
    }

    /** O navegador está aberto se o lockfile existe e não pode ser removido (está em uso). */
    private static boolean browserRunning(Path lock) {
        if (!Files.exists(lock)) return false;
        try {
            Files.delete(lock);   // só consegue apagar se nenhum processo estiver usando o perfil
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    /** Mantida aberta durante toda a execução; o sistema a libera quando o processo termina. */
    private static java.nio.channels.FileLock instanceLock;

    private static boolean acquireInstanceLock(Path dataDir) {
        try {
            java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(dataDir.resolve(".instancia.lock"),
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE);
            instanceLock = ch.tryLock();
            if (instanceLock == null) ch.close();
            return instanceLock != null;
        } catch (java.nio.channels.OverlappingFileLockException e) {
            return false;
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Trava de instância indisponível", e);
            return true;   // sem trava, segue normalmente
        }
    }

    /** Aguarda a outra instância terminar de abrir e traz a janela dela para a frente. */
    private static void bringExistingToFront(int basePort, boolean useBrowser) {
        long deadline = System.currentTimeMillis() + 20_000;
        while (System.currentTimeMillis() < deadline) {
            for (int p = basePort; p < basePort + 10; p++) {
                if (isOurServer(p)) {
                    if (useBrowser) AppWindow.openBrowser(localUrl(p));
                    else AppWindow.activate(NAME);
                    return;
                }
            }
            try { Thread.sleep(500); } catch (InterruptedException e) { return; }
        }
    }

    private static int start(WebServer server, int basePort) throws IOException {
        for (int p = basePort; p < basePort + 10; p++) {
            try {
                server.start(p);
                return p;
            } catch (BindException e) {
                LOG.warning("Porta " + p + " ocupada");
            }
        }
        return -1;
    }

    public static String localUrl(int port) {
        return "http://localhost:" + port + "/";
    }

    /** Verifica se a porta já é atendida por outra instância deste programa. */
    private static boolean isOurServer(int port) {
        try {
            HttpURLConnection c = (HttpURLConnection) URI.create("http://localhost:" + port + "/api/ping").toURL().openConnection();
            c.setConnectTimeout(500);
            c.setReadTimeout(1500);
            try (InputStream in = c.getInputStream()) {
                return new String(in.readAllBytes()).contains("\"" + APP_ID + "\"");
            }
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Pasta de dados fora da pasta de instalação: os dados são preservados em atualizações e o programa
     * funciona mesmo instalado em "Arquivos de Programas".
     */
    static Path dataDir(String override) {
        if (override != null) return Path.of(override).toAbsolutePath();
        String env = System.getenv("HORAS_EXTRAS_DATA");
        if (env != null && !env.isBlank()) return Path.of(env).toAbsolutePath();
        String local = System.getenv("LOCALAPPDATA");
        if (local != null && !local.isBlank()) return Path.of(local, "HorasExtras");
        return Path.of(System.getProperty("user.home"), ".horas-extras");
    }

    /** Onde procurar o horas_extras.dat da versão 1 na primeira execução. */
    private static List<Path> legacyDirs() {
        List<Path> dirs = new ArrayList<>();
        dirs.add(Path.of("").toAbsolutePath());
        String appPath = System.getProperty("jpackage.app-path");   // definido pelo executável do jpackage
        if (appPath != null) dirs.add(Path.of(appPath).toAbsolutePath().getParent());
        return dirs;
    }

    /** Preferências técnicas opcionais em {@code config.properties} (port, window=browser). */
    private static Properties config(Path dir) {
        Properties p = new Properties();
        Path file = dir.resolve("config.properties");
        if (Files.exists(file)) {
            try (InputStream in = Files.newInputStream(file)) {
                p.load(in);
            } catch (Exception e) {
                LOG.log(Level.WARNING, "config.properties inválido; usando padrões", e);
            }
        }
        return p;
    }

    private static void setupLogging(Path dataDir) {
        try {
            Path logs = dataDir.resolve("logs");
            Files.createDirectories(logs);
            FileHandler fh = new FileHandler(logs.resolve("app-%g.log").toString(), 1_000_000, 3, true);
            fh.setFormatter(new SimpleFormatter());
            fh.setEncoding("UTF-8");
            Logger.getLogger("").addHandler(fh);
        } catch (IOException e) {
            System.err.println("Log em arquivo indisponível: " + e.getMessage());
        }
    }

    private static String arg(String[] args, String name) {
        for (int i = 0; i < args.length - 1; i++) if (args[i].equals(name)) return args[i + 1];
        return null;
    }

    private static boolean has(String[] args, String name) {
        for (String a : args) if (a.equals(name)) return true;
        return false;
    }
}
