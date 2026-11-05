package horasextras.desktop;

import horasextras.App;
import horasextras.web.WebServer;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.util.List;

/**
 * Janela usada quando não há Edge/Chrome para abrir o programa em janela própria: a interface abre no
 * navegador padrão e esta janela indica que o programa está em execução. Fechá-la encerra o Horas Extras.
 */
public final class ControlWindow {

    private ControlWindow() {}

    public static void show(String url, Path dataDir, WebServer server) {
        SwingUtilities.invokeLater(() -> build(url, dataDir, server));
    }

    public static void fatal(boolean headless, String message) {
        System.err.println(message);
        if (headless) return;
        lookAndFeel();
        JOptionPane.showMessageDialog(null, message, App.NAME, JOptionPane.ERROR_MESSAGE);
        System.exit(1);
    }

    private static void lookAndFeel() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ignored) { }
    }

    private static void build(String url, Path dataDir, WebServer server) {
        lookAndFeel();
        JFrame f = new JFrame(App.NAME);
        f.setIconImages(Logo.windowIcons());
        f.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        f.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { confirmExit(f, server); }
        });

        JPanel root = new JPanel(new BorderLayout(16, 0));
        root.setBackground(Color.WHITE);
        root.setBorder(BorderFactory.createEmptyBorder(20, 22, 16, 22));
        root.add(new JLabel(new ImageIcon(Logo.image(56))), BorderLayout.WEST);

        JPanel info = new JPanel();
        info.setOpaque(false);
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(App.NAME);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 17f));
        JLabel status = new JLabel("● Em execução  ·  versão " + App.VERSION);
        status.setForeground(new Color(0x12, 0x7A, 0x3A));
        JLabel hint = new JLabel("<html><span style='color:#5f6b7a'>O Horas Extras foi aberto no seu navegador.<br>"
            + "Mantenha esta janela aberta enquanto usa; fechá-la encerra o programa.</span></html>");
        for (JLabel l : List.of(title, status, hint)) l.setAlignmentX(0f);
        info.add(title);
        info.add(Box.createVerticalStrut(4));
        info.add(status);
        info.add(Box.createVerticalStrut(10));
        info.add(hint);
        root.add(info, BorderLayout.CENTER);

        JButton open = new JButton("Abrir novamente");
        open.addActionListener(e -> AppWindow.openBrowser(url));
        JButton folder = new JButton("Pasta de dados");
        folder.addActionListener(e -> {
            try { Desktop.getDesktop().open(dataDir.toFile()); } catch (Exception ex) {
                JOptionPane.showMessageDialog(f, dataDir.toString(), "Pasta de dados", JOptionPane.INFORMATION_MESSAGE);
            }
        });
        JButton exit = new JButton("Encerrar");
        exit.addActionListener(e -> confirmExit(f, server));
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 0));
        buttons.add(folder);
        buttons.add(exit);
        buttons.add(open);
        root.add(buttons, BorderLayout.SOUTH);

        f.setContentPane(root);
        f.getRootPane().setDefaultButton(open);
        f.pack();
        f.setResizable(false);
        f.setLocationRelativeTo(null);
        f.setVisible(true);
    }

    private static void confirmExit(JFrame f, WebServer server) {
        int r = JOptionPane.showConfirmDialog(f, "Encerrar o Horas Extras?",
            App.NAME, JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (r == JOptionPane.YES_OPTION) {
            server.stop();
            System.exit(0);
        }
    }
}
