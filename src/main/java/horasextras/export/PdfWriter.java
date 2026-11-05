package horasextras.export;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Gerador PDF mínimo (sem dependências): cada página é uma imagem JPEG em tamanho integral.
 * Mantido da versão 1.0, agora com suporte a várias páginas e sem tabelas intermediárias.
 */
final class PdfWriter {

    record Page(byte[] jpeg, int pixelWidth, int pixelHeight) {}

    private PdfWriter() {}

    static void write(List<Page> pages, float pageW, float pageH, OutputStream out) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        List<Integer> offsets = new ArrayList<>();
        int n = pages.size();

        ascii(buf, "%PDF-1.4\n%âãÏÓ\n");
        offsets.add(buf.size());
        ascii(buf, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");

        StringBuilder kids = new StringBuilder();
        for (int i = 0; i < n; i++) kids.append(i > 0 ? " " : "").append(3 + i * 3).append(" 0 R");
        offsets.add(buf.size());
        ascii(buf, "2 0 obj\n<< /Type /Pages /Kids [" + kids + "] /Count " + n + " >>\nendobj\n");

        for (int i = 0; i < n; i++) {
            Page p = pages.get(i);
            int pageId = 3 + i * 3, contentId = pageId + 1, imageId = pageId + 2;

            offsets.add(buf.size());
            ascii(buf, pageId + " 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + (int) pageW + " " + (int) pageH + "]"
                + " /Resources << /XObject << /Im" + i + " " + imageId + " 0 R >> >> /Contents " + contentId + " 0 R >>\nendobj\n");

            String stream = "q " + (int) pageW + " 0 0 " + (int) pageH + " 0 0 cm /Im" + i + " Do Q";
            offsets.add(buf.size());
            ascii(buf, contentId + " 0 obj\n<< /Length " + stream.length() + " >>\nstream\n" + stream + "\nendstream\nendobj\n");

            offsets.add(buf.size());
            ascii(buf, imageId + " 0 obj\n<< /Type /XObject /Subtype /Image /Width " + p.pixelWidth() + " /Height " + p.pixelHeight()
                + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length " + p.jpeg().length + " >>\nstream\n");
            buf.write(p.jpeg());
            ascii(buf, "\nendstream\nendobj\n");
        }

        int xref = buf.size();
        StringBuilder sb = new StringBuilder("xref\n0 ").append(offsets.size() + 1).append("\n0000000000 65535 f \n");
        for (int off : offsets) sb.append(String.format("%010d 00000 n \n", off));
        sb.append("trailer\n<< /Size ").append(offsets.size() + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        ascii(buf, sb.toString());
        buf.writeTo(out);
    }

    private static void ascii(ByteArrayOutputStream buf, String s) {
        buf.writeBytes(s.getBytes(StandardCharsets.ISO_8859_1));
    }
}
