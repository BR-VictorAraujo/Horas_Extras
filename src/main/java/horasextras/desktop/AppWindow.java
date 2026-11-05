package horasextras.desktop;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Abre a interface numa janela própria, sem barra de endereços, usando o Microsoft Edge (presente em todo
 * Windows 10/11) ou o Google Chrome em "modo aplicativo". O perfil da janela fica na pasta de dados,
 * separado do navegador do usuário — por isso é possível saber quando a janela foi fechada.
 */
public final class AppWindow {

    private static final Logger LOG = Logger.getLogger(AppWindow.class.getName());

    private AppWindow() {}

    /** Navegador compatível com modo aplicativo, se houver. */
    public static Optional<Path> findBrowser() {
        List<Path> candidates = new ArrayList<>();
        for (String env : new String[]{"ProgramFiles(x86)", "ProgramFiles", "LOCALAPPDATA"}) {
            String base = System.getenv(env);
            if (base != null && !base.isBlank()) candidates.add(Path.of(base, "Microsoft", "Edge", "Application", "msedge.exe"));
        }
        for (String env : new String[]{"ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA"}) {
            String base = System.getenv(env);
            if (base != null && !base.isBlank()) candidates.add(Path.of(base, "Google", "Chrome", "Application", "chrome.exe"));
        }
        return candidates.stream().filter(Files::isRegularFile).findFirst();
    }

    /** Abre a janela e devolve o processo do navegador, ou vazio se não foi possível. */
    public static Optional<Process> open(Path browser, String url, Path profileDir) {
        try {
            Files.createDirectories(profileDir);
            Process p = new ProcessBuilder(browser.toString(),
                "--app=" + url,
                "--user-data-dir=" + profileDir.toAbsolutePath(),
                "--no-first-run", "--no-default-browser-check", "--disable-sync",
                "--disable-features=Translate",
                "--window-size=1320,860")
                .redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .start();
            return Optional.of(p);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Não foi possível abrir a janela do aplicativo", e);
            return Optional.empty();
        }
    }

    /** Traz para a frente a janela cujo título começa ou termina com {@code title}. */
    public static void activate(String title) {
        try {
            new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command",
                "$w = New-Object -ComObject WScript.Shell; [void]$w.AppActivate('" + title.replace("'", "''") + "')")
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor();
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Não foi possível ativar a janela", e);
        }
    }

    public static void openBrowser(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
                return;
            }
        } catch (Exception e) {
            LOG.log(Level.WARNING, "Desktop.browse falhou", e);
        }
        try {
            if (System.getProperty("os.name").toLowerCase().contains("win"))
                new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Não foi possível abrir o navegador", e);
        }
    }
}
