import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.time.*;
import java.time.format.*;
import java.util.*;
import java.util.List;
import java.util.stream.*;
import javax.swing.*;
import javax.swing.border.*;
import javax.swing.table.*;

public class OvertimeApp {

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {}
            new MainFrame().setVisible(true);
        });
    }
}

// ─── Tipo de lançamento ──────────────────────────────────────────────────────

enum EntryType {
    CREDITO, // horas extras trabalhadas (soma ao saldo)
    DEBITO   // horas utilizadas/compensadas (subtrai do saldo)
}

// ─── Model ───────────────────────────────────────────────────────────────────

class OvertimeEntry implements Serializable {
    private static final long serialVersionUID = 1L;
    private static long idCounter = 1;

    private final long id;
    private String clientName;
    private String ticketNumber;
    private LocalDate date;
    private LocalTime startTime;
    private double hoursWorked;
    private String notes;
    private EntryType type; // pode vir null em registros antigos (.dat) -> tratado como CREDITO

    public OvertimeEntry(String clientName, String ticketNumber, LocalDate date,
                         LocalTime startTime, double hoursWorked, String notes) {
        this(clientName, ticketNumber, date, startTime, hoursWorked, notes, EntryType.CREDITO);
    }

    public OvertimeEntry(String clientName, String ticketNumber, LocalDate date,
                         LocalTime startTime, double hoursWorked, String notes, EntryType type) {
        this.id = idCounter++;
        this.clientName = clientName;
        this.ticketNumber = ticketNumber;
        this.date = date;
        this.startTime = startTime;
        this.hoursWorked = hoursWorked;
        this.notes = notes;
        this.type = type == null ? EntryType.CREDITO : type;
    }

    public long getId()              { return id; }
    public String getClientName()    { return clientName; }
    public String getTicketNumber()  { return ticketNumber; }
    public LocalDate getDate()       { return date; }
    public LocalTime getStartTime()  { return startTime; }
    public double getHoursWorked()   { return hoursWorked; }
    public String getNotes()         { return notes; }

    // Trata registros antigos (serializados antes da existência do campo "type") como CREDITO
    public EntryType getType()       { return type == null ? EntryType.CREDITO : type; }
    public boolean isDebit()         { return getType() == EntryType.DEBITO; }

    // Horas com sinal: positivo para crédito, negativo para débito — usado em totais/saldo
    public double getSignedHours()   { return isDebit() ? -hoursWorked : hoursWorked; }

    public void setClientName(String v)   { clientName = v; }
    public void setTicketNumber(String v) { ticketNumber = v; }
    public void setDate(LocalDate v)      { date = v; }
    public void setStartTime(LocalTime v) { startTime = v; }
    public void setHoursWorked(double v)  { hoursWorked = v; }
    public void setNotes(String v)        { notes = v; }
    public void setType(EntryType v)      { type = v == null ? EntryType.CREDITO : v; }

    public LocalTime getEndTime() {
        long totalMinutes = (long)(hoursWorked * 60);
        return startTime.plusMinutes(totalMinutes);
    }
}

// ─── Data Store ──────────────────────────────────────────────────────────────

class DataStore {
    private static final String FILE = "horas_extras.dat";
    private List<OvertimeEntry> entries = new ArrayList<>();

    @SuppressWarnings("unchecked")
    public DataStore() {
        File f = new File(FILE);
        if (f.exists()) {
            try (ObjectInputStream ois = new ObjectInputStream(new FileInputStream(f))) {
                entries = (List<OvertimeEntry>) ois.readObject();
            } catch (Exception ignored) {}
        }
    }

    public void save() {
        try (ObjectOutputStream oos = new ObjectOutputStream(new FileOutputStream(FILE))) {
            oos.writeObject(entries);
        } catch (Exception ex) {
            ex.printStackTrace();
        }
    }

    public List<OvertimeEntry> getAll()                     { return entries; }
    public void add(OvertimeEntry e)                        { entries.add(e); save(); }
    public void remove(OvertimeEntry e)                     { entries.remove(e); save(); }

    public double getSaldoTotal() {
        return entries.stream().mapToDouble(OvertimeEntry::getSignedHours).sum();
    }

    public List<OvertimeEntry> getByMonthYear(int month, int year) {
        return entries.stream()
            .filter(e -> e.getDate().getMonthValue() == month && e.getDate().getYear() == year)
            .sorted(Comparator.comparing(OvertimeEntry::getDate))
            .collect(Collectors.toList());
    }

    public List<OvertimeEntry> getByYear(int year) {
        return entries.stream()
            .filter(e -> e.getDate().getYear() == year)
            .sorted(Comparator.comparing(OvertimeEntry::getDate))
            .collect(Collectors.toList());
    }

    // Soma o saldo (créditos - débitos) de tudo que aconteceu ANTES da data informada.
    // Usado para mostrar o saldo acumulado/disponível no início de um relatório (mensal ou anual).
    public double getSaldoAntes(LocalDate startDate) {
        return entries.stream()
            .filter(e -> e.getDate().isBefore(startDate))
            .mapToDouble(OvertimeEntry::getSignedHours)
            .sum();
    }
}

// ─── Main Frame ──────────────────────────────────────────────────────────────

class MainFrame extends JFrame {
    private final DataStore store = new DataStore();
    private final JTabbedPane tabs = new JTabbedPane();

    private EntriesPanel entriesPanel;
    private ReportPanel reportPanel;

    public MainFrame() {
        setTitle("Horas Extras — Sistema de Lançamento");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(960, 600);
        setMinimumSize(new Dimension(860, 520));
        setLocationRelativeTo(null);

        entriesPanel = new EntriesPanel(store, this::onDataChanged);
        reportPanel  = new ReportPanel(store);

        tabs.addTab("  \uD83D\uDCCB  Lançamentos  ", entriesPanel);
        tabs.addTab("  \uD83D\uDCCA  Relatório    ", reportPanel);
        tabs.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));

        add(tabs);
    }

    private void onDataChanged() {
        entriesPanel.refresh();
        reportPanel.refresh();
    }
}

// ─── Entries Panel ───────────────────────────────────────────────────────────

class EntriesPanel extends JPanel {
    private final DataStore store;
    private final Runnable onChanged;
    private final DefaultTableModel tableModel;
    private final JTable table;
    private final JLabel lblSaldo = new JLabel();
    private List<OvertimeEntry> currentList = new ArrayList<>();

    private static final String[] COLUMNS = {
        "Data", "Tipo", "Chamado", "Cliente", "Início", "Término", "Horas", "Observação"
    };

    public EntriesPanel(DataStore store, Runnable onChanged) {
        this.store = store;
        this.onChanged = onChanged;
        setLayout(new BorderLayout(0, 0));

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        toolbar.setBackground(UIManager.getColor("Panel.background"));

        JButton btnNew = new JButton("\uFF0B  Novo Crédito");
        btnNew.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        btnNew.setBackground(new Color(25, 100, 200));
        btnNew.setForeground(Color.WHITE);
        btnNew.setFocusPainted(false);
        btnNew.setBorderPainted(false);
        btnNew.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnNew.addActionListener(e -> openForm(null, EntryType.CREDITO));
        toolbar.add(btnNew);

        JButton btnDebit = new JButton("\u2212  Novo Débito");
        btnDebit.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        btnDebit.setBackground(new Color(200, 80, 30));
        btnDebit.setForeground(Color.WHITE);
        btnDebit.setFocusPainted(false);
        btnDebit.setBorderPainted(false);
        btnDebit.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btnDebit.addActionListener(e -> openForm(null, EntryType.DEBITO));
        toolbar.add(btnDebit);

        JButton btnEdit = new JButton("\u270F  Editar");
        btnEdit.addActionListener(e -> editSelected());
        toolbar.add(btnEdit);

        JButton btnDelete = new JButton("\uD83D\uDDD1  Excluir");
        btnDelete.setForeground(new Color(180, 40, 40));
        btnDelete.addActionListener(e -> deleteSelected());
        toolbar.add(btnDelete);

        add(toolbar, BorderLayout.NORTH);

        tableModel = new DefaultTableModel(COLUMNS, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = new JTable(tableModel);
        table.setRowHeight(26);
        table.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 13));
        table.getTableHeader().setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setGridColor(new Color(220, 220, 220));
        table.setShowVerticalLines(false);

        int[] widths = {90, 80, 110, 160, 70, 70, 70, 180};
        for (int i = 0; i < widths.length; i++)
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);

        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable t, Object v,
                    boolean sel, boolean foc, int row, int col) {
                Component c = super.getTableCellRendererComponent(t, v, sel, foc, row, col);
                if (!sel) {
                    c.setBackground(row % 2 == 0 ? Color.WHITE : new Color(247, 249, 252));
                    setForeground(Color.BLACK);
                }
                boolean isDebitRow = row >= 0 && row < currentList.size() && currentList.get(row).isDebit();
                if ((col == 1 || col == 6) && !sel) {
                    c.setForeground(isDebitRow ? new Color(180, 60, 20) : new Color(20, 120, 60));
                }
                return c;
            }
        });

        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel summary = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 6));
        summary.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(210, 210, 210)));
        lblSaldo.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 13));
        summary.add(lblSaldo);
        add(summary, BorderLayout.SOUTH);

        refresh();
    }

    public void refresh() {
        tableModel.setRowCount(0);
        currentList = store.getAll();
        DateTimeFormatter dateFmt  = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        DateTimeFormatter timeFmt  = DateTimeFormatter.ofPattern("HH:mm");
        for (OvertimeEntry e : currentList) {
            String sinal = e.isDebit() ? "-" : "+";
            tableModel.addRow(new Object[]{
                e.getDate().format(dateFmt),
                e.isDebit() ? "Débito" : "Crédito",
                e.isDebit() ? "—" : e.getTicketNumber(),
                e.isDebit() ? "—" : e.getClientName(),
                e.isDebit() ? "—" : e.getStartTime().format(timeFmt),
                e.isDebit() ? "—" : e.getEndTime().format(timeFmt),
                String.format("%s%.1f h", sinal, e.getHoursWorked()),
                e.getNotes()
            });
        }
        double saldo = store.getSaldoTotal();
        lblSaldo.setText(String.format("Saldo total: %s%.1f h", saldo < 0 ? "-" : "", Math.abs(saldo)));
        lblSaldo.setForeground(saldo < 0 ? new Color(180, 40, 40) : new Color(20, 120, 60));
    }

    private void openForm(OvertimeEntry existing, EntryType defaultType) {
        EntryForm form = new EntryForm((JFrame) SwingUtilities.getWindowAncestor(this), existing, defaultType);
        form.setVisible(true);
        OvertimeEntry result = form.getResult();
        if (result != null) {
            if (existing != null) {
                existing.setClientName(result.getClientName());
                existing.setTicketNumber(result.getTicketNumber());
                existing.setDate(result.getDate());
                existing.setStartTime(result.getStartTime());
                existing.setHoursWorked(result.getHoursWorked());
                existing.setNotes(result.getNotes());
                existing.setType(result.getType());
                store.save();
            } else {
                store.add(result);
            }
            onChanged.run();
        }
    }

    private void editSelected() {
        int row = table.getSelectedRow();
        if (row < 0) { JOptionPane.showMessageDialog(this, "Selecione um lançamento para editar."); return; }
        OvertimeEntry e = currentList.get(row);
        openForm(e, e.getType());
    }

    private void deleteSelected() {
        int row = table.getSelectedRow();
        if (row < 0) { JOptionPane.showMessageDialog(this, "Selecione um lançamento para excluir."); return; }
        int confirm = JOptionPane.showConfirmDialog(this,
            "Deseja excluir este lançamento?", "Confirmar exclusão",
            JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm == JOptionPane.YES_OPTION) {
            store.remove(currentList.get(row));
            onChanged.run();
        }
    }
}

// ─── Entry Form (Dialog) ─────────────────────────────────────────────────────

class EntryForm extends JDialog {
    // Padrão opcional — usado apenas se quiser reativar a validação no futuro
    // private static final Pattern TICKET_PATTERN = Pattern.compile("^NWSD-\\d{4}$");

    private final EntryType type;

    private final JTextField fieldClient   = new JTextField(25);
    private final JTextField fieldTicket   = new JTextField(12);
    private final JTextField fieldDate     = new JTextField(10);
    private final JTextField fieldStart    = new JTextField(6);
    private final JSpinner   spinnerHours;
    private final JTextField fieldNotes    = new JTextField(30);

    private OvertimeEntry result = null;

    public EntryForm(JFrame parent, OvertimeEntry existing, EntryType defaultType) {
        super(parent, "", true);
        this.type = existing != null ? existing.getType() : (defaultType == null ? EntryType.CREDITO : defaultType);
        setTitle(existing == null
            ? (type == EntryType.DEBITO ? "Novo Débito de Horas" : "Novo Lançamento (Crédito)")
            : (type == EntryType.DEBITO ? "Editar Débito de Horas" : "Editar Lançamento (Crédito)"));
        setResizable(false);

        SpinnerNumberModel hoursModel = new SpinnerNumberModel(1.0, 0.5, 24.0, 0.5);
        spinnerHours = new JSpinner(hoursModel);
        spinnerHours.setEditor(new JSpinner.NumberEditor(spinnerHours, "0.0"));

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(new EmptyBorder(20, 24, 8, 24));
        GridBagConstraints lc = new GridBagConstraints();
        lc.anchor = GridBagConstraints.WEST;
        lc.insets = new Insets(6, 0, 6, 12);
        GridBagConstraints fc = new GridBagConstraints();
        fc.fill = GridBagConstraints.HORIZONTAL;
        fc.weightx = 1;
        fc.insets = new Insets(6, 0, 6, 0);
        fc.gridwidth = GridBagConstraints.REMAINDER;

        // Débito é só "usei X horas do banco" — sem cliente, chamado ou horário.
        // Crédito mantém todos os campos (é um registro de horas extras trabalhadas).
        Object[][] rows = (type == EntryType.DEBITO)
            ? new Object[][]{
                {"Data * (dd/MM/yyyy)",            fieldDate},
                {"Tempo utilizado (horas) *",      spinnerHours},
                {"Observação (ex: fui ao médico)", fieldNotes}
              }
            : new Object[][]{
                {"Cliente *",                fieldClient},
                {"Chamado (NWSD-XXXX)",      fieldTicket},   // campo opcional
                {"Data * (dd/MM/yyyy)",      fieldDate},
                {"Horário início * (HH:mm)", fieldStart},
                {"Horas *",                  spinnerHours},
                {"Observação",               fieldNotes}
              };

        for (Object[] row : rows) {
            lc.gridy = form.getComponentCount() / 2;
            fc.gridy = lc.gridy;
            form.add(new JLabel((String) row[0]), lc);
            form.add((Component) row[1], fc);
        }

        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern("HH:mm");
        if (existing != null) {
            fieldClient.setText(existing.getClientName());
            fieldTicket.setText(existing.getTicketNumber());
            fieldDate.setText(existing.getDate().format(dateFmt));
            fieldStart.setText(existing.getStartTime().format(timeFmt));
            spinnerHours.setValue(existing.getHoursWorked());
            fieldNotes.setText(existing.getNotes());
        } else {
            fieldDate.setText(LocalDate.now().format(dateFmt));
        }

        fieldTicket.addKeyListener(new KeyAdapter() {
            @Override public void keyReleased(KeyEvent e) {
                int pos = fieldTicket.getCaretPosition();
                String txt = fieldTicket.getText().toUpperCase();
                fieldTicket.setText(txt);
                fieldTicket.setCaretPosition(Math.min(pos, txt.length()));
            }
        });

        JButton btnSave   = new JButton("Salvar");
        JButton btnCancel = new JButton("Cancelar");
        btnSave.setBackground(new Color(25, 100, 200));
        btnSave.setForeground(Color.WHITE);
        btnSave.setFocusPainted(false);
        btnSave.setBorderPainted(false);
        btnSave.addActionListener(e -> save());
        btnCancel.addActionListener(e -> dispose());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 12));
        buttons.add(btnCancel);
        buttons.add(btnSave);

        setLayout(new BorderLayout());
        add(form, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(parent);
    }

    private void save() {
        String dateStr = fieldDate.getText().trim();
        double hours    = (Double) spinnerHours.getValue();
        String notes    = fieldNotes.getText().trim();

        String client, ticket, startStr;
        if (type == EntryType.DEBITO) {
            // Débito não tem cliente/chamado/horário — só data, horas e observação.
            client   = "";
            ticket   = "";
            startStr = "00:00";
            if (dateStr.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Preencha a data.", "Validação", JOptionPane.WARNING_MESSAGE);
                return;
            }
        } else {
            client   = fieldClient.getText().trim();
            ticket   = fieldTicket.getText().trim();
            startStr = fieldStart.getText().trim();
            if (client.isEmpty() || dateStr.isEmpty() || startStr.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Preencha todos os campos obrigatórios (*).",
                    "Validação", JOptionPane.WARNING_MESSAGE);
                return;
            }
        }

        LocalDate date;
        LocalTime start;
        try {
            date = LocalDate.parse(dateStr, DateTimeFormatter.ofPattern("dd/MM/yyyy"));
        } catch (DateTimeParseException ex) {
            JOptionPane.showMessageDialog(this, "Data inválida. Use dd/MM/yyyy.", "Validação", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            start = LocalTime.parse(startStr, DateTimeFormatter.ofPattern("HH:mm"));
        } catch (DateTimeParseException ex) {
            JOptionPane.showMessageDialog(this, "Horário inválido. Use HH:mm.", "Validação", JOptionPane.WARNING_MESSAGE);
            return;
        }

        result = new OvertimeEntry(client, ticket, date, start, hours, notes, type);
        dispose();
    }

    public OvertimeEntry getResult() { return result; }
}

// ─── PDF Generator ───────────────────────────────────────────────────────────

class PdfGenerator {

    // A4 dimensions in points (1 point = 1/72 inch)
    private static final float PAGE_WIDTH  = 595f;
    private static final float PAGE_HEIGHT = 842f;
    private static final float MARGIN      = 50f;
    private static final float CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN;

    // Colors
    private static final Color COLOR_HEADER_BG  = new Color(25, 100, 200);
    private static final Color COLOR_TITLE       = Color.WHITE;
    private static final Color COLOR_ROW_ODD     = new Color(247, 249, 252);
    private static final Color COLOR_ROW_EVEN    = Color.WHITE;
    private static final Color COLOR_TEXT        = new Color(30, 30, 30);
    private static final Color COLOR_MUTED       = new Color(100, 100, 100);
    private static final Color COLOR_DIVIDER     = new Color(210, 210, 220);
    private static final Color COLOR_TOTAL_BG    = new Color(235, 242, 255);
    private static final Color COLOR_CREDIT      = new Color(20, 120, 60);
    private static final Color COLOR_DEBIT       = new Color(180, 60, 20);

    // Column definitions: label, relative weight
    private static final String[] COL_LABELS  = {"Data", "Tipo", "Chamado", "Cliente", "Início", "Término", "Horas", "Observação"};
    private static final float[]  COL_WEIGHTS = {0.10f,  0.09f,  0.11f,     0.17f,    0.08f,    0.08f,     0.08f,  0.29f};

    public static void generate(File file, String title, List<OvertimeEntry> list, double saldoAnterior) throws Exception {
        try (OutputStream out = new FileOutputStream(file)) {
            writePdf(out, title, list, saldoAnterior);
        }
    }

    private static void writePdf(OutputStream out, String title, List<OvertimeEntry> entries, double saldoAnterior) throws Exception {
        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern("HH:mm");

        List<Object[]> rows = new ArrayList<>(); // {String[] cells, Boolean isDebit}
        double saldo = 0, creditTotal = 0, debitTotal = 0;
        Map<String, Double> byClient = new LinkedHashMap<>();
        Map<String, Double> byTicket = new LinkedHashMap<>();

        for (OvertimeEntry e : entries) {
            boolean debit = e.isDebit();
            String sinal = debit ? "-" : "+";
            String[] cells = new String[]{
                e.getDate().format(dateFmt),
                debit ? "Débito" : "Crédito",
                debit ? "—" : e.getTicketNumber(),
                debit ? "—" : truncate(e.getClientName(), 20),
                debit ? "—" : e.getStartTime().format(timeFmt),
                debit ? "—" : e.getEndTime().format(timeFmt),
                String.format("%s%.1f h", sinal, e.getHoursWorked()),
                truncate(e.getNotes(), 30)
            };
            rows.add(new Object[]{cells, debit});

            saldo += e.getSignedHours();
            if (debit) debitTotal += e.getHoursWorked(); else creditTotal += e.getHoursWorked();
            if (!e.getClientName().isEmpty())
                byClient.merge(e.getClientName(), e.getSignedHours(), Double::sum);
            if (!e.getTicketNumber().isEmpty())
                byTicket.merge(e.getTicketNumber(), e.getSignedHours(), Double::sum);
        }

        List<java.awt.image.BufferedImage> pages = new ArrayList<>();
        int DPI = 150;
        int pxW = Math.round(PAGE_WIDTH  / 72f * DPI);
        int pxH = Math.round(PAGE_HEIGHT / 72f * DPI);
        float scale = DPI / 72f;

        java.awt.image.BufferedImage page1 = new java.awt.image.BufferedImage(pxW, pxH, java.awt.image.BufferedImage.TYPE_INT_RGB);
        Graphics2D g = page1.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.scale(scale, scale);

        drawPage1(g, title, rows, saldo, creditTotal, debitTotal, saldoAnterior, byClient, byTicket, entries.size(), entries.isEmpty());
        g.dispose();
        pages.add(page1);

        List<byte[]> jpegs = new ArrayList<>();
        for (java.awt.image.BufferedImage img : pages) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(img, "jpeg", bos);
            jpegs.add(bos.toByteArray());
        }

        new PdfWriter().write(jpegs, pages, PAGE_WIDTH, PAGE_HEIGHT, out);
    }

    private static float drawPage1(Graphics2D g, String title,
            List<Object[]> rows, double saldo, double creditTotal, double debitTotal, double saldoAnterior,
            Map<String, Double> byClient, Map<String, Double> byTicket,
            int count, boolean empty) {

        g.setColor(Color.WHITE);
        g.fillRect(0, 0, (int)PAGE_WIDTH, (int)PAGE_HEIGHT);

        float y = MARGIN;

        g.setColor(COLOR_HEADER_BG);
        g.fillRoundRect((int)MARGIN, (int)y, (int)CONTENT_WIDTH, 48, 10, 10);
        g.setColor(COLOR_TITLE);
        g.setFont(new Font("SansSerif", Font.BOLD, 16));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(title, MARGIN + 16, y + 30);
        y += 60;

        String genAt = "Gerado em: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        g.setColor(COLOR_MUTED);
        g.setFont(new Font("SansSerif", Font.PLAIN, 9));
        fm = g.getFontMetrics();
        g.drawString(genAt, PAGE_WIDTH - MARGIN - fm.stringWidth(genAt), y - 46);

        // Saldo anterior (acumulado antes do período do relatório)
        g.setColor(COLOR_TOTAL_BG);
        g.fillRoundRect((int)MARGIN, (int)y, (int)CONTENT_WIDTH, 24, 6, 6);
        g.setColor(saldoAnterior < 0 ? COLOR_DEBIT : COLOR_CREDIT);
        g.setFont(new Font("SansSerif", Font.BOLD, 10));
        g.drawString(String.format("Saldo anterior (acumulado até o início do período): %s%.1f horas",
            saldoAnterior < 0 ? "-" : "+", Math.abs(saldoAnterior)), MARGIN + 10, y + 16);
        y += 34;

        if (empty) {
            g.setColor(COLOR_TEXT);
            g.setFont(new Font("SansSerif", Font.ITALIC, 12));
            g.drawString("Nenhum lançamento encontrado para o período selecionado.", MARGIN, y + 20);
            y += 40;
            g.setColor(saldoAnterior < 0 ? COLOR_DEBIT : COLOR_CREDIT);
            g.setFont(new Font("SansSerif", Font.BOLD, 11));
            g.drawString(String.format("SALDO DISPONÍVEL: %s%.1f horas (sem movimento neste período)",
                saldoAnterior < 0 ? "-" : "+", Math.abs(saldoAnterior)), MARGIN, y + 4);
            return y + 30;
        }

        float[] colW = new float[COL_WEIGHTS.length];
        for (int i = 0; i < colW.length; i++) colW[i] = CONTENT_WIDTH * COL_WEIGHTS[i];

        float rowH = 22f;

        g.setColor(new Color(50, 80, 130));
        g.fillRect((int)MARGIN, (int)y, (int)CONTENT_WIDTH, (int)rowH);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 9));
        fm = g.getFontMetrics();
        float cx = MARGIN + 4;
        for (int i = 0; i < COL_LABELS.length; i++) {
            g.drawString(COL_LABELS[i], cx + 2, y + rowH - 6);
            cx += colW[i];
        }
        y += rowH;

        g.setFont(new Font("SansSerif", Font.PLAIN, 9));
        for (int r = 0; r < rows.size(); r++) {
            String[] cells = (String[]) rows.get(r)[0];
            boolean debit = (Boolean) rows.get(r)[1];

            g.setColor(r % 2 == 0 ? COLOR_ROW_EVEN : COLOR_ROW_ODD);
            g.fillRect((int)MARGIN, (int)y, (int)CONTENT_WIDTH, (int)rowH);
            g.setColor(COLOR_DIVIDER);
            g.drawLine((int)MARGIN, (int)(y + rowH - 1), (int)(MARGIN + CONTENT_WIDTH), (int)(y + rowH - 1));
            fm = g.getFontMetrics();
            cx = MARGIN + 4;
            for (int c = 0; c < cells.length; c++) {
                g.setColor((c == 1 || c == 6) ? (debit ? COLOR_DEBIT : COLOR_CREDIT) : COLOR_TEXT);
                String cell = clipText(g, cells[c], colW[c] - 6);
                g.drawString(cell, cx + 2, y + rowH - 6);
                cx += colW[c];
            }
            y += rowH;

            if (y > PAGE_HEIGHT - 180) break;
        }

        y += 10;

        double saldoDisponivel = saldoAnterior + saldo;

        g.setColor(COLOR_TOTAL_BG);
        g.fillRoundRect((int)MARGIN, (int)y, (int)CONTENT_WIDTH, 28, 6, 6);
        g.setColor(COLOR_HEADER_BG);
        g.setFont(new Font("SansSerif", Font.BOLD, 10));
        g.drawString(String.format("%d lançamento(s)   —   Crédito: %.1fh   Débito: %.1fh   Saldo do período: %s%.1f h",
            count, creditTotal, debitTotal, saldo < 0 ? "-" : "+", Math.abs(saldo)),
            MARGIN + 12, y + 18);
        y += 32;

        g.setColor(COLOR_TOTAL_BG);
        g.fillRoundRect((int)MARGIN, (int)y, (int)CONTENT_WIDTH, 28, 6, 6);
        g.setColor(saldoDisponivel < 0 ? COLOR_DEBIT : COLOR_CREDIT);
        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        g.drawString(String.format("SALDO DISPONÍVEL (anterior %s%.1fh + período %s%.1fh): %s%.1f horas",
            saldoAnterior < 0 ? "-" : "+", Math.abs(saldoAnterior),
            saldo < 0 ? "-" : "+", Math.abs(saldo),
            saldoDisponivel < 0 ? "-" : "+", Math.abs(saldoDisponivel)),
            MARGIN + 12, y + 18);
        y += 40;

        float colHalf = CONTENT_WIDTH / 2 - 8;
        drawSummaryBox(g, "Saldo por Cliente", byClient, MARGIN, y, colHalf);
        drawSummaryBox(g, "Saldo por Chamado", byTicket, MARGIN + colHalf + 16, y, colHalf);

        return y;
    }

    private static void drawSummaryBox(Graphics2D g, String boxTitle,
            Map<String, Double> data, float x, float y, float w) {
        float lineH = 18f;
        float boxH = 28f + data.size() * lineH + 10;

        g.setColor(new Color(245, 247, 252));
        g.fillRoundRect((int)x, (int)y, (int)w, (int)boxH, 8, 8);
        g.setColor(COLOR_DIVIDER);
        g.drawRoundRect((int)x, (int)y, (int)w, (int)boxH, 8, 8);

        g.setColor(new Color(50, 80, 130));
        g.setFont(new Font("SansSerif", Font.BOLD, 10));
        g.drawString(boxTitle, x + 10, y + 18);

        g.setFont(new Font("SansSerif", Font.PLAIN, 9));
        float ry = y + 30;
        List<Map.Entry<String, Double>> sorted = data.entrySet().stream()
            .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
            .collect(Collectors.toList());

        for (Map.Entry<String, Double> en : sorted) {
            g.setColor(COLOR_TEXT);
            String label = clipText(g, en.getKey(), w - 70);
            g.drawString(label, x + 10, ry + 12);
            double v = en.getValue();
            String val = String.format("%s%.1f h", v < 0 ? "-" : "+", Math.abs(v));
            FontMetrics fm = g.getFontMetrics();
            g.setColor(v < 0 ? COLOR_DEBIT : COLOR_CREDIT);
            g.drawString(val, x + w - fm.stringWidth(val) - 10, ry + 12);
            ry += lineH;
        }
    }

    private static String clipText(Graphics2D g, String text, float maxW) {
        FontMetrics fm = g.getFontMetrics();
        if (fm.stringWidth(text) <= maxW) return text;
        while (text.length() > 1 && fm.stringWidth(text + "...") > maxW)
            text = text.substring(0, text.length() - 1);
        return text + "...";
    }

    private static String truncate(String s, int max) {
        return s == null ? "" : (s.length() > max ? s.substring(0, max - 1) + "…" : s);
    }
}

// ─── Minimal PDF Writer ───────────────────────────────────────────────────────

class PdfWriter {
    private void addStr(List<byte[]> parts, String s) throws Exception {
        parts.add(s.getBytes("ISO-8859-1"));
    }

    private int byteSize(List<byte[]> parts) {
        int total = 0;
        for (byte[] b : parts) total += b.length;
        return total;
    }

    public void write(List<byte[]> jpegs, List<java.awt.image.BufferedImage> imgs,
                      float pageW, float pageH, OutputStream finalOut) throws Exception {
        int n = jpegs.size();
        List<byte[]> parts = new ArrayList<>();

        addStr(parts, "%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n");

        List<Integer> byteOffsets = new ArrayList<>();
        int curOffset = byteSize(parts);

        byteOffsets.add(curOffset);
        addStr(parts, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
        curOffset = byteSize(parts);

        byteOffsets.add(curOffset);
        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < n; i++) {
            if (i > 0) kids.append(" ");
            kids.append((3 + i * 3) + " 0 R");
        }
        addStr(parts, "2 0 obj\n<< /Type /Pages /Kids [" + kids + "] /Count " + n + " >>\nendobj\n");
        curOffset = byteSize(parts);

        for (int i = 0; i < n; i++) {
            int pageId    = 3 + i * 3;
            int contentId = 4 + i * 3;
            int imageId   = 5 + i * 3;
            int imgW = imgs.get(i).getWidth();
            int imgH = imgs.get(i).getHeight();

            byteOffsets.add(curOffset);
            String pageStr = pageId + " 0 obj\n"
                + "<< /Type /Page /Parent 2 0 R"
                + " /MediaBox [0 0 " + (int)pageW + " " + (int)pageH + "]"
                + " /Resources << /XObject << /Im" + i + " " + imageId + " 0 R >> >>"
                + " /Contents " + contentId + " 0 R >>\nendobj\n";
            addStr(parts, pageStr);
            curOffset = byteSize(parts);

            byteOffsets.add(curOffset);
            String streamStr = "q " + (int)pageW + " 0 0 " + (int)pageH + " 0 0 cm /Im" + i + " Do Q";
            byte[] streamBytes = streamStr.getBytes("ISO-8859-1");
            addStr(parts, contentId + " 0 obj\n<< /Length " + streamBytes.length + " >>\nstream\n");
            parts.add(streamBytes);
            addStr(parts, "\nendstream\nendobj\n");
            curOffset = byteSize(parts);

            byteOffsets.add(curOffset);
            byte[] jpeg = jpegs.get(i);
            addStr(parts, imageId + " 0 obj\n"
                + "<< /Type /XObject /Subtype /Image"
                + " /Width " + imgW + " /Height " + imgH
                + " /ColorSpace /DeviceRGB /BitsPerComponent 8"
                + " /Filter /DCTDecode /Length " + jpeg.length + " >>\nstream\n");
            parts.add(jpeg);
            addStr(parts, "\nendstream\nendobj\n");
            curOffset = byteSize(parts);
        }

        int xrefOffset = curOffset;
        int totalXref = 2 + n * 3 + 1;
        StringBuilder xref = new StringBuilder();
        xref.append("xref\n0 ").append(totalXref).append("\n");
        xref.append("0000000000 65535 f \n");
        for (int off : byteOffsets) {
            xref.append(String.format("%010d 00000 n \n", off));
        }
        xref.append("trailer\n<< /Size ").append(totalXref)
            .append(" /Root 1 0 R >>\nstartxref\n").append(xrefOffset).append("\n%%EOF\n");
        addStr(parts, xref.toString());

        for (byte[] part : parts) finalOut.write(part);
    }
}

// ─── Report Panel ────────────────────────────────────────────────────────────

class ReportPanel extends JPanel {
    private final DataStore store;
    private final JComboBox<String> comboMonth;
    private final JComboBox<Integer> comboYear;
    private final JRadioButton rbMonth = new JRadioButton("Por mês", true);
    private final JRadioButton rbYear  = new JRadioButton("Por ano");
    private final JTextArea   textArea = new JTextArea();

    private List<OvertimeEntry> lastList = new ArrayList<>();
    private String lastTitle = "";
    private double lastSaldoAnterior = 0; // saldo acumulado de tudo antes do período do relatório

    private static final String[] MONTH_NAMES = {
        "Janeiro","Fevereiro","Março","Abril","Maio","Junho",
        "Julho","Agosto","Setembro","Outubro","Novembro","Dezembro"
    };

    public ReportPanel(DataStore store) {
        this.store = store;
        setLayout(new BorderLayout(0, 0));

        JPanel filterBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 10));
        filterBar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(210, 210, 210)));

        ButtonGroup bg = new ButtonGroup();
        bg.add(rbMonth); bg.add(rbYear);
        filterBar.add(rbMonth);
        filterBar.add(rbYear);

        comboMonth = new JComboBox<>(MONTH_NAMES);
        comboMonth.setSelectedIndex(LocalDate.now().getMonthValue() - 1);
        filterBar.add(comboMonth);

        int curYear = LocalDate.now().getYear();
        Integer[] years = new Integer[6];
        for (int i = 0; i < 6; i++) years[i] = curYear - i;
        comboYear = new JComboBox<>(years);
        filterBar.add(comboYear);

        JButton btnGenerate = new JButton("  Gerar Relatório  ");
        btnGenerate.setBackground(new Color(25, 100, 200));
        btnGenerate.setForeground(Color.WHITE);
        btnGenerate.setFocusPainted(false);
        btnGenerate.setBorderPainted(false);
        btnGenerate.addActionListener(e -> generate());
        filterBar.add(btnGenerate);

        JButton btnExportTxt = new JButton("\uD83D\uDCBE  Exportar .txt");
        btnExportTxt.addActionListener(e -> exportTxt());
        filterBar.add(btnExportTxt);

        JButton btnExportPdf = new JButton("\uD83D\uDCC4  Exportar PDF");
        btnExportPdf.setBackground(new Color(200, 50, 50));
        btnExportPdf.setForeground(Color.WHITE);
        btnExportPdf.setFocusPainted(false);
        btnExportPdf.setBorderPainted(false);
        btnExportPdf.addActionListener(e -> exportPdf());
        filterBar.add(btnExportPdf);

        rbYear.addActionListener(e -> comboMonth.setEnabled(false));
        rbMonth.addActionListener(e -> comboMonth.setEnabled(true));

        add(filterBar, BorderLayout.NORTH);

        textArea.setEditable(false);
        textArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        textArea.setMargin(new Insets(12, 16, 12, 16));
        textArea.setBackground(new Color(252, 253, 255));
        add(new JScrollPane(textArea), BorderLayout.CENTER);

        generate();
    }

    public void refresh() { generate(); }

    private void generate() {
        int year  = (Integer) comboYear.getSelectedItem();
        int month = comboMonth.getSelectedIndex() + 1;

        lastList = rbYear.isSelected()
            ? store.getByYear(year)
            : store.getByMonthYear(month, year);

        LocalDate periodStart = rbYear.isSelected()
            ? LocalDate.of(year, 1, 1)
            : LocalDate.of(year, month, 1);
        lastSaldoAnterior = store.getSaldoAntes(periodStart);

        lastTitle = rbYear.isSelected()
            ? "RELATÓRIO ANUAL — " + year
            : "RELATÓRIO MENSAL — " + MONTH_NAMES[month - 1].toUpperCase() + "/" + year;

        StringBuilder sb = new StringBuilder();
        DateTimeFormatter dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        DateTimeFormatter timeFmt = DateTimeFormatter.ofPattern("HH:mm");

        String sep = "═".repeat(88);
        String div = "─".repeat(88);

        sb.append(sep).append("\n");
        sb.append("  ").append(lastTitle).append("\n");
        sb.append(sep).append("\n");
        sb.append(String.format("  Saldo anterior (acumulado até o início do período): %s%.1f horas%n",
            lastSaldoAnterior < 0 ? "-" : "+", Math.abs(lastSaldoAnterior)));
        sb.append(sep).append("\n\n");

        if (lastList.isEmpty()) {
            sb.append("  Nenhum lançamento encontrado para o período selecionado.\n\n");
            sb.append(String.format("  SALDO DISPONÍVEL: %s%.1f horas (sem movimento neste período)%n",
                lastSaldoAnterior < 0 ? "-" : "+", Math.abs(lastSaldoAnterior)));
        } else {
            sb.append(String.format("  %-12s %-8s %-12s %-20s %-8s %-8s %7s  %s%n",
                "Data", "Tipo", "Chamado", "Cliente", "Início", "Término", "Horas", "Observação"));
            sb.append("  ").append(div).append("\n");

            double saldo = 0, creditTotal = 0, debitTotal = 0;
            Map<String, Double> byClient = new LinkedHashMap<>();
            Map<String, Double> byTicket = new LinkedHashMap<>();

            for (OvertimeEntry e : lastList) {
                String client = e.isDebit() ? "—" : (e.getClientName().length() > 18
                    ? e.getClientName().substring(0, 17) + "…"
                    : e.getClientName());
                String chamado = e.isDebit() ? "—" : e.getTicketNumber();
                String inicio  = e.isDebit() ? "—" : e.getStartTime().format(timeFmt);
                String termino = e.isDebit() ? "—" : e.getEndTime().format(timeFmt);
                String obs = e.getNotes().length() > 30
                    ? e.getNotes().substring(0, 29) + "…"
                    : e.getNotes();
                String sinal = e.isDebit() ? "-" : "+";

                sb.append(String.format("  %-12s %-8s %-12s %-20s %-8s %-8s %6s%1.1f h  %s%n",
                    e.getDate().format(dateFmt),
                    e.isDebit() ? "Débito" : "Crédito",
                    chamado,
                    client,
                    inicio,
                    termino,
                    sinal,
                    e.getHoursWorked(),
                    obs));

                saldo += e.getSignedHours();
                if (e.isDebit()) debitTotal += e.getHoursWorked(); else creditTotal += e.getHoursWorked();
                if (!e.getClientName().isEmpty())
                    byClient.merge(e.getClientName(), e.getSignedHours(), Double::sum);
                if (!e.getTicketNumber().isEmpty())
                    byTicket.merge(e.getTicketNumber(), e.getSignedHours(), Double::sum);
            }

            sb.append("  ").append(div).append("\n");
            sb.append(String.format("  %s lançamento(s)  —  Crédito: %.1f h   Débito: %.1f h   Saldo do período: %s%.1f h%n",
                lastList.size(), creditTotal, debitTotal, saldo < 0 ? "-" : "", Math.abs(saldo)));

            double saldoDisponivel = lastSaldoAnterior + saldo;
            sb.append(String.format("  Saldo anterior: %s%.1f h   +   Saldo do período: %s%.1f h   =   SALDO DISPONÍVEL: %s%.1f horas%n%n",
                lastSaldoAnterior < 0 ? "-" : "+", Math.abs(lastSaldoAnterior),
                saldo < 0 ? "-" : "+", Math.abs(saldo),
                saldoDisponivel < 0 ? "-" : "+", Math.abs(saldoDisponivel)));

            sb.append("  SALDO POR CLIENTE:\n");
            byClient.entrySet().stream()
                .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                .forEach(en -> sb.append(String.format("    %-30s  %s%.1f h%n",
                    en.getKey(), en.getValue() < 0 ? "-" : "+", Math.abs(en.getValue()))));

            if (!byTicket.isEmpty()) {
                sb.append("\n  SALDO POR CHAMADO:\n");
                byTicket.entrySet().stream()
                    .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
                    .forEach(en -> sb.append(String.format("    %-14s  %s%.1f h%n",
                        en.getKey(), en.getValue() < 0 ? "-" : "+", Math.abs(en.getValue()))));
            }
        }

        sb.append("\n").append(sep).append("\n");
        sb.append("  Gerado em: ").append(LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))).append("\n");
        sb.append(sep).append("\n");

        textArea.setText(sb.toString());
        textArea.setCaretPosition(0);
    }

    private void exportTxt() {
        String content = textArea.getText();
        if (content == null || content.isBlank()) {
            JOptionPane.showMessageDialog(this, "Gere um relatório antes de exportar.");
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File("relatorio_horas_extras.txt"));
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            try (PrintWriter pw = new PrintWriter(chooser.getSelectedFile(), "UTF-8")) {
                pw.print(content);
                JOptionPane.showMessageDialog(this, "Arquivo exportado com sucesso!");
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Erro ao exportar: " + ex.getMessage(),
                    "Erro", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void exportPdf() {
        if (lastList == null) {
            JOptionPane.showMessageDialog(this, "Gere um relatório antes de exportar.");
            return;
        }

        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new File("relatorio_horas_extras.pdf"));
        javax.swing.filechooser.FileNameExtensionFilter filter =
            new javax.swing.filechooser.FileNameExtensionFilter("Arquivos PDF (*.pdf)", "pdf");
        chooser.setFileFilter(filter);

        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            File file = chooser.getSelectedFile();
            if (!file.getName().toLowerCase().endsWith(".pdf"))
                file = new File(file.getAbsolutePath() + ".pdf");

            final File finalFile = file;
            setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

            SwingWorker<Void, Void> worker = new SwingWorker<>() {
                Exception error;
                @Override protected Void doInBackground() {
                    try {
                        PdfGenerator.generate(finalFile, lastTitle, lastList, lastSaldoAnterior);
                    } catch (Exception ex) {
                        error = ex;
                    }
                    return null;
                }
                @Override protected void done() {
                    setCursor(Cursor.getDefaultCursor());
                    if (error != null) {
                        JOptionPane.showMessageDialog(ReportPanel.this,
                            "Erro ao gerar PDF: " + error.getMessage(), "Erro", JOptionPane.ERROR_MESSAGE);
                    } else {
                        JOptionPane.showMessageDialog(ReportPanel.this,
                            "PDF exportado com sucesso!\n" + finalFile.getAbsolutePath());
                    }
                }
            };
            worker.execute();
        }
    }
}