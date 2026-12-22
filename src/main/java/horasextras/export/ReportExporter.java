package horasextras.export;

import horasextras.domain.Format;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Exportações do relatório e do histórico de lançamentos: CSV (Excel), TXT e PDF.
 * Trabalha sobre as mesmas estruturas devolvidas pela API, garantindo números idênticos à tela.
 */
public final class ReportExporter {

    private ReportExporter() {}

    // ─── CSV ────────────────────────────────────────────────────────────────

    /** CSV com separador ';' e BOM UTF-8 — abre diretamente no Excel em português. */
    public static byte[] entriesCsv(List<Map<String, Object>> entries) {
        StringBuilder sb = new StringBuilder("﻿");
        row(sb, "Data", "Dia", "Lançamento", "Tipo de hora extra", "Início", "Término", "Intervalo", "Horas",
            "Horas (decimal)", "Noturnas", "Descrição", "Cliente", "Chamado");
        for (Map<String, Object> e : entries) {
            boolean credit = "CREDITO".equals(e.get("type"));
            int minutes = num(e, "minutes");
            LocalDate d = LocalDate.parse((String) e.get("date"));
            row(sb,
                Format.date(d), Format.weekday(d) + (e.get("holiday") != null ? " (feriado)" : ""),
                credit ? "Hora extra" : "Compensação", credit ? s(e, "categoryName") : "",
                credit ? s(e, "start") : "", credit ? s(e, "end") : "",
                credit && num(e, "breakMinutes") > 0 ? Format.hours(num(e, "breakMinutes")) : "",
                (credit ? "" : "-") + Format.hours(minutes),
                (credit ? "" : "-") + Format.decimal(minutes),
                credit && num(e, "night") > 0 ? Format.hours(num(e, "night")) : "",
                s(e, "description"), s(e, "client"), s(e, "ticket"));
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    public static byte[] reportCsv(Map<String, Object> rep) {
        StringBuilder sb = new StringBuilder("﻿");
        Map<String, Object> t = (Map<String, Object>) rep.get("totals");
        row(sb, s(rep, "title"));
        row(sb, "Período", period(rep));
        row(sb);
        row(sb, "Resumo", "Horas", "Decimal");
        row(sb, "Horas extras", Format.hours(num(t, "credit")), Format.decimal(num(t, "credit")));
        row(sb, "Compensações", Format.hours(num(t, "debit")), Format.decimal(num(t, "debit")));
        row(sb, "Saldo do período", Format.signedHours(num(t, "net")), Format.decimal(num(t, "net")));
        row(sb, "Saldo anterior", Format.signedHours(num(t, "balanceBefore")), Format.decimal(num(t, "balanceBefore")));
        row(sb, "Saldo acumulado", Format.signedHours(num(t, "balanceAfter")), Format.decimal(num(t, "balanceAfter")));
        row(sb, "Horas noturnas (22h-5h)", Format.hours(num(t, "night")), Format.decimal(num(t, "night")));
        row(sb, "Horas com adicional", Format.hours(num(t, "weighted")), Format.decimal(num(t, "weighted")));
        row(sb);
        row(sb, "Tipo de hora extra", "Adicional", "Lançamentos", "Horas", "Decimal");
        for (Map<String, Object> c : (List<Map<String, Object>>) rep.get("byCategory"))
            row(sb, s(c, "name"), num(c, "rate") + "%", String.valueOf(num(c, "count")),
                Format.hours(num(c, "minutes")), Format.decimal(num(c, "minutes")));
        row(sb);
        row(sb, "LANÇAMENTOS");
        String entries = new String(entriesCsv((List<Map<String, Object>>) rep.get("entries")), StandardCharsets.UTF_8);
        sb.append(entries.substring(1));
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void row(StringBuilder sb, String... cells) {
        for (int i = 0; i < cells.length; i++) {
            if (i > 0) sb.append(';');
            String c = cells[i] == null ? "" : cells[i];
            // evita injeção de fórmulas ao abrir no Excel
            if (!c.isEmpty() && "=+-@".indexOf(c.charAt(0)) >= 0 && !c.matches("^[+-]\\d+h\\d{2}$|^-\\d+,\\d{2}$"))
                c = "'" + c;
            if (c.contains(";") || c.contains("\"") || c.contains("\n") || c.contains("\r"))
                c = "\"" + c.replace("\"", "\"\"") + "\"";
            sb.append(c);
        }
        sb.append("\r\n");
    }

    // ─── TXT ────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    public static byte[] reportTxt(Map<String, Object> rep) {
        StringBuilder sb = new StringBuilder();
        String sep = "=".repeat(100), div = "-".repeat(100);
        Map<String, Object> t = (Map<String, Object>) rep.get("totals");
        sb.append(sep).append('\n').append("  ").append(s(rep, "title")).append('\n')
          .append("  Período: ").append(period(rep)).append('\n').append(sep).append("\n\n");
        sb.append(String.format("  Horas extras: %s em %d dia(s)   Noturnas: %s   Com adicional: %s%n",
            Format.hours(num(t, "credit")), num(t, "days"), Format.hours(num(t, "night")), Format.hours(num(t, "weighted"))));
        sb.append(String.format("  Compensações: %s   Saldo do período: %s%n", Format.hours(num(t, "debit")), Format.signedHours(num(t, "net"))));
        sb.append(String.format("  Saldo anterior: %s   Saldo acumulado: %s%n%n",
            Format.signedHours(num(t, "balanceBefore")), Format.signedHours(num(t, "balanceAfter"))));

        sb.append("  POR TIPO DE HORA EXTRA\n  ").append(div).append('\n');
        for (Map<String, Object> c : (List<Map<String, Object>>) rep.get("byCategory"))
            sb.append(String.format("  %-30s %5s %4d lanç. %9s%n", cut(s(c, "name"), 30), num(c, "rate") + "%",
                num(c, "count"), Format.hours(num(c, "minutes"))));

        sb.append("\n  LANÇAMENTOS\n  ").append(div).append('\n');
        sb.append(String.format("  %-10s %-3s %-18s %-5s %-5s %6s %7s  %s%n",
            "Data", "Dia", "Tipo", "Início", "Fim", "Interv", "Horas", "Descrição"));
        for (Map<String, Object> e : (List<Map<String, Object>>) rep.get("entries")) {
            boolean credit = "CREDITO".equals(e.get("type"));
            LocalDate d = LocalDate.parse(s(e, "date"));
            sb.append(String.format("  %-10s %-3s %-18s %-5s %-5s %6s %7s  %s%n",
                Format.date(d), Format.weekday(d), cut(credit ? s(e, "categoryName") : "Compensação", 18),
                credit ? s(e, "start") : "—", credit ? s(e, "end") : "—",
                credit && num(e, "breakMinutes") > 0 ? Format.hours(num(e, "breakMinutes")) : "",
                Format.signedHours(num(e, "signedMinutes")), cut(descr(e), 44)));
        }
        if (((List<?>) rep.get("entries")).isEmpty()) sb.append("  Nenhum lançamento no período.\n");
        sb.append('\n').append(sep).append("\n  Gerado em ").append(LocalDateTime.now().format(Format.DATE_TIME)).append('\n');
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    // ─── PDF ────────────────────────────────────────────────────────────────

    private static final float PAGE_W = 842f, PAGE_H = 595f, MARGIN = 36f;   // A4 paisagem, em pontos
    private static final int DPI = 150;
    private static final float LINE_H = 10.5f;   // altura de cada linha extra de texto nas tabelas
    private static final Color BRAND = new Color(0x13, 0x8A, 0x3E);
    private static final Color INK = new Color(0x1B, 0x23, 0x2E);
    private static final Color MUTED = new Color(0x5F, 0x6B, 0x7A);
    private static final Color LINE = new Color(0xE3, 0xE7, 0xEC);
    private static final Color SOFT = new Color(0xF5, 0xF7, 0xF9);
    private static final Color POS = new Color(0x13, 0x7A, 0x3A);
    private static final Color NEG = new Color(0xB4, 0x3A, 0x1E);

    @SuppressWarnings("unchecked")
    public static void reportPdf(Map<String, Object> rep, OutputStream out) throws IOException {
        PdfCanvas pdf = new PdfCanvas(s(rep, "title"), period(rep));
        Map<String, Object> t = (Map<String, Object>) rep.get("totals");

        String[][] cards = {
            {"Horas extras", Format.hours(num(t, "credit")), num(t, "days") + " dia(s) com hora extra"},
            {"Compensações", Format.hours(num(t, "debit")), "Horas usadas do saldo"},
            {"Saldo do período", Format.signedHours(num(t, "net")), "Horas extras − compensações"},
            {"Saldo acumulado", Format.signedHours(num(t, "balanceAfter")), "Anterior: " + Format.signedHours(num(t, "balanceBefore"))},
        };
        pdf.cards(cards);
        pdf.note(String.format("Horas noturnas (22h–5h): %s   ·   Horas com adicional aplicado: %s",
            Format.hours(num(t, "night")), Format.hours(num(t, "weighted"))));

        List<Map<String, Object>> cats = (List<Map<String, Object>>) rep.get("byCategory");
        pdf.section("Por tipo de hora extra");
        pdf.table(
            new String[]{"Tipo", "Adicional", "Lançamentos", "Horas", "Horas (decimal)"},
            new float[]{0.40f, 0.15f, 0.15f, 0.15f, 0.15f},
            new boolean[]{false, true, true, true, true},
            cats.stream().map(c -> new String[]{s(c, "name"), num(c, "rate") + "%", String.valueOf(num(c, "count")),
                Format.hours(num(c, "minutes")), Format.decimal(num(c, "minutes"))}).toList(),
            (r, c) -> INK, "Nenhuma hora extra no período.");

        List<Map<String, Object>> entries = (List<Map<String, Object>>) rep.get("entries");
        pdf.section("Lançamentos");
        pdf.table(
            new String[]{"Data", "Dia", "Tipo", "Início", "Término", "Intervalo", "Horas", "Descrição"},
            new float[]{0.08f, 0.05f, 0.16f, 0.06f, 0.065f, 0.07f, 0.075f, 0.44f},
            new boolean[]{false, false, false, false, false, true, true, false},
            entries.stream().map(e -> {
                boolean credit = "CREDITO".equals(e.get("type"));
                LocalDate d = LocalDate.parse(s(e, "date"));
                return new String[]{Format.date(d), Format.weekday(d),
                    credit ? s(e, "categoryName") : "Compensação", credit ? s(e, "start") : "—", credit ? s(e, "end") : "—",
                    credit && num(e, "breakMinutes") > 0 ? Format.hours(num(e, "breakMinutes")) : "",
                    Format.signedHours(num(e, "signedMinutes")), descr(e)};
            }).toList(),
            (r, c) -> c == 6 ? (r[c].startsWith("-") ? NEG : POS) : INK,
            "Nenhum lançamento encontrado para o período e filtros selecionados.");

        pdf.finish(out);
    }

    /** Desenho paginado em imagens; cada página vira uma imagem JPEG no PDF. */
    private static final class PdfCanvas {
        private final String title, subtitle;
        private final List<BufferedImage> pages = new ArrayList<>();
        private Graphics2D g;
        private float y;

        PdfCanvas(String title, String subtitle) {
            this.title = title;
            this.subtitle = subtitle;
            newPage();
        }

        private void newPage() {
            if (g != null) g.dispose();
            int w = Math.round(PAGE_W / 72f * DPI), h = Math.round(PAGE_H / 72f * DPI);
            BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
            pages.add(img);
            g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.scale(DPI / 72f, DPI / 72f);
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, (int) PAGE_W, (int) PAGE_H);

            // cabeçalho
            g.setColor(BRAND);
            g.fill(new java.awt.geom.Rectangle2D.Float(0, 0, PAGE_W, 6));
            g.setColor(INK);
            g.setFont(font(Font.BOLD, 15));
            g.drawString(title, MARGIN, MARGIN + 12);
            g.setColor(MUTED);
            g.setFont(font(Font.PLAIN, 9));
            g.drawString(subtitle, MARGIN, MARGIN + 27);
            String gen = "Gerado em " + LocalDateTime.now().format(Format.DATE_TIME);
            g.drawString(gen, PAGE_W - MARGIN - g.getFontMetrics().stringWidth(gen), MARGIN + 12);
            g.setColor(LINE);
            g.draw(new java.awt.geom.Line2D.Float(MARGIN, MARGIN + 38, PAGE_W - MARGIN, MARGIN + 38));
            y = MARGIN + 54;
        }

        private void ensure(float h) {
            if (y + h > PAGE_H - MARGIN - 14) newPage();
        }

        void cards(String[][] cards) {
            float gap = 10, w = (PAGE_W - 2 * MARGIN - gap * (cards.length - 1)) / cards.length, h = 58;
            ensure(h);
            for (int i = 0; i < cards.length; i++) {
                float x = MARGIN + i * (w + gap);
                g.setColor(SOFT);
                g.fill(new java.awt.geom.RoundRectangle2D.Float(x, y, w, h, 8, 8));
                g.setColor(MUTED);
                g.setFont(font(Font.PLAIN, 8.5f));
                g.drawString(cards[i][0].toUpperCase(), x + 12, y + 16);
                g.setColor(cards[i][1].startsWith("-") ? NEG : INK);
                g.setFont(font(Font.BOLD, 18));
                g.drawString(cards[i][1], x + 12, y + 37);
                g.setColor(MUTED);
                g.setFont(font(Font.PLAIN, 8));
                g.drawString(clip(cards[i][2], w - 24), x + 12, y + 50);
            }
            y += h + 12;
        }

        void note(String text) {
            ensure(16);
            g.setColor(MUTED);
            g.setFont(font(Font.PLAIN, 8.5f));
            g.drawString(text, MARGIN, y + 8);
            y += 22;
        }

        void section(String text) {
            ensure(48);
            g.setColor(INK);
            g.setFont(font(Font.BOLD, 11));
            g.drawString(text, MARGIN, y + 10);
            y += 18;
        }

        void table(String[] header, float[] weights, boolean[] right, List<String[]> rows,
                   java.util.function.BiFunction<String[], Integer, Color> color, String empty) {
            float width = PAGE_W - 2 * MARGIN, rowH = 17;
            float[] w = new float[weights.length];
            for (int i = 0; i < w.length; i++) w[i] = width * weights[i];
            Runnable head = () -> {
                g.setColor(SOFT);
                g.fill(new java.awt.geom.Rectangle2D.Float(MARGIN, y, width, rowH));
                g.setFont(font(Font.BOLD, 7.5f));
                g.setColor(MUTED);
                drawHeader(header, w, right, rowH);
                y += rowH;
            };
            ensure(rowH * 2);
            head.run();
            if (rows.isEmpty()) {
                g.setFont(font(Font.ITALIC, 8.5f));
                g.setColor(MUTED);
                g.drawString(empty, MARGIN + 6, y + 13);
                y += rowH + 14;
                return;
            }
            float bottom = PAGE_H - MARGIN - 14;
            for (String[] r : rows) {
                g.setFont(font(Font.PLAIN, 8f));
                List<List<String>> cells = new ArrayList<>();
                int total = 1;
                for (int c = 0; c < r.length; c++) {
                    cells.add(wrap(r[c], w[c] - 10));
                    total = Math.max(total, cells.get(c).size());
                }
                // a linha cresce conforme o texto e só é dividida se não couber sozinha numa página
                float full = rowH + (total - 1) * LINE_H;
                float pageRoom = bottom - (MARGIN + 54 + rowH);
                if (y + Math.min(full, pageRoom) > bottom) {
                    newPage();
                    head.run();
                }
                int from = 0;
                while (from < total) {
                    int fit = Math.max(1, 1 + (int) ((bottom - y - rowH) / LINE_H));
                    int to = Math.min(total, from + fit);
                    float h = rowH + (to - from - 1) * LINE_H;
                    g.setFont(font(Font.PLAIN, 8f));
                    drawLines(r, cells, from, to, w, right, rowH, color);
                    g.setColor(LINE);
                    g.setStroke(new BasicStroke(0.5f));
                    g.draw(new java.awt.geom.Line2D.Float(MARGIN, y + h, MARGIN + width, y + h));
                    y += h;
                    from = to;
                    if (from < total) {
                        newPage();
                        head.run();
                    }
                }
            }
            y += 16;
        }

        private void drawHeader(String[] cells, float[] w, boolean[] right, float rowH) {
            float x = MARGIN;
            FontMetrics fm = g.getFontMetrics();
            g.setColor(MUTED);
            for (int c = 0; c < cells.length; c++) {
                String text = clip(cells[c].toUpperCase(), w[c] - 10);
                g.drawString(text, right[c] ? x + w[c] - 5 - fm.stringWidth(text) : x + 5, y + rowH - 5.5f);
                x += w[c];
            }
        }

        /** Desenha as linhas de texto {@code from} (inclusive) a {@code to} (exclusive) de cada célula. */
        private void drawLines(String[] row, List<List<String>> cells, int from, int to, float[] w, boolean[] right,
                               float rowH, java.util.function.BiFunction<String[], Integer, Color> color) {
            float x = MARGIN;
            FontMetrics fm = g.getFontMetrics();
            for (int c = 0; c < cells.size(); c++) {
                List<String> lines = cells.get(c);
                g.setColor(color.apply(row, c));
                for (int i = from; i < Math.min(to, lines.size()); i++) {
                    String text = lines.get(i);
                    g.drawString(text, right[c] ? x + w[c] - 5 - fm.stringWidth(text) : x + 5,
                        y + rowH - 5.5f + (i - from) * LINE_H);
                }
                x += w[c];
            }
        }

        /** Quebra o texto em linhas que cabem em {@code max}, entre palavras; palavras maiores que a coluna são partidas. */
        private List<String> wrap(String text, float max) {
            FontMetrics fm = g.getFontMetrics();
            List<String> lines = new ArrayList<>();
            for (String paragraph : (text == null ? "" : text).split("\\R")) {
                String line = "";
                for (String word : paragraph.trim().split("\\s+")) {
                    String joined = line.isEmpty() ? word : line + " " + word;
                    if (fm.stringWidth(joined) <= max) {
                        line = joined;
                        continue;
                    }
                    if (!line.isEmpty()) lines.add(line);
                    while (fm.stringWidth(word) > max && word.length() > 1) {
                        int n = word.length() - 1;
                        while (n > 1 && fm.stringWidth(word.substring(0, n)) > max) n--;
                        lines.add(word.substring(0, n));
                        word = word.substring(n);
                    }
                    line = word;
                }
                if (!line.isEmpty()) lines.add(line);
            }
            return lines.isEmpty() ? List.of("") : lines;
        }

        private String clip(String text, float max) {
            FontMetrics fm = g.getFontMetrics();
            if (text == null) return "";
            text = text.replace('\n', ' ');
            if (fm.stringWidth(text) <= max) return text;
            while (text.length() > 1 && fm.stringWidth(text + "…") > max) text = text.substring(0, text.length() - 1);
            return text + "…";
        }

        void finish(OutputStream out) throws IOException {
            g.dispose();
            List<PdfWriter.Page> out2 = new ArrayList<>();
            for (int i = 0; i < pages.size(); i++) {
                BufferedImage img = pages.get(i);
                Graphics2D pg = img.createGraphics();
                pg.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                pg.scale(DPI / 72f, DPI / 72f);
                pg.setFont(font(Font.PLAIN, 8));
                pg.setColor(MUTED);
                String footer = "Horas Extras · Página " + (i + 1) + " de " + pages.size();
                pg.drawString(footer, PAGE_W - MARGIN - pg.getFontMetrics().stringWidth(footer), PAGE_H - MARGIN + 10);
                pg.dispose();
                out2.add(new PdfWriter.Page(jpeg(img), img.getWidth(), img.getHeight()));
            }
            PdfWriter.write(out2, PAGE_W, PAGE_H, out);
        }

        private static byte[] jpeg(BufferedImage img) throws IOException {
            ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
            ImageWriteParam p = writer.getDefaultWriteParam();
            p.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            p.setCompressionQuality(0.9f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (MemoryCacheImageOutputStream ios = new MemoryCacheImageOutputStream(bos)) {
                writer.setOutput(ios);
                writer.write(null, new IIOImage(img, null, null), p);
            } finally {
                writer.dispose();
            }
            return bos.toByteArray();
        }
    }

    private static Font font(int style, float size) {
        return new Font(Font.SANS_SERIF, style, 1).deriveFont(size);
    }

    // ─── Utilidades ─────────────────────────────────────────────────────────

    private static String period(Map<String, Object> rep) {
        Function<String, String> f = v -> v == null ? null : Format.date(LocalDate.parse(v));
        String from = f.apply((String) rep.get("from")), to = f.apply((String) rep.get("to"));
        if (from == null && to == null) return "Todo o período";
        if (from == null) return "Até " + to;
        if (to == null) return "A partir de " + from;
        return from + " a " + to;
    }

    /** Descrição com cliente/chamado, quando houver. */
    private static String descr(Map<String, Object> e) {
        StringBuilder sb = new StringBuilder(s(e, "description"));
        String extra = String.join(" · ", java.util.stream.Stream.of(s(e, "client"), s(e, "ticket")).filter(x -> !x.isBlank()).toList());
        if (!extra.isEmpty()) sb.append(sb.length() > 0 ? " — " : "").append(extra);
        return sb.toString();
    }

    private static String s(Map<String, Object> m, String k) {
        Object v = m.get(k);
        return v == null ? "" : String.valueOf(v);
    }

    private static int num(Map<String, Object> m, String k) {
        return m.get(k) instanceof Number n ? n.intValue() : 0;
    }

    private static String cut(String s, int max) {
        return s.length() > max ? s.substring(0, max - 1) + "…" : s;
    }
}
