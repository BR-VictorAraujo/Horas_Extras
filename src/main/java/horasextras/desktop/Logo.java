package horasextras.desktop;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Marca do aplicativo desenhada vetorialmente (mesma geometria de {@code web/assets/logo.svg}),
 * usada no ícone da janela e para gerar o {@code .ico} do executável/instalador.
 */
public final class Logo {

    public static final Color GREEN = new Color(0x12, 0x9E, 0x43);

    private Logo() {}

    /** Desenha a marca num quadrado de lado {@code size}, com cantos levemente arredondados. */
    public static BufferedImage image(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.scale(size / 200.0, size / 200.0);
        g.setColor(GREEN);
        g.fill(new RoundRectangle2D.Double(0, 0, 200, 200, 36, 36));
        g.setColor(Color.WHITE);
        g.fill(new Rectangle2D.Double(36, 44, 18, 112));
        g.fill(new Rectangle2D.Double(146, 44, 18, 112));
        Path2D.Double mid = new Path2D.Double();
        mid.moveTo(60, 44);
        mid.lineTo(79, 44);
        mid.lineTo(103, 112);
        mid.lineTo(140, 62);
        mid.lineTo(140, 106);
        mid.lineTo(100, 156);
        mid.closePath();
        g.fill(mid);
        g.dispose();
        return img;
    }

    public static List<BufferedImage> windowIcons() {
        List<BufferedImage> l = new ArrayList<>();
        for (int s : new int[]{16, 24, 32, 48, 64, 128, 256}) l.add(image(s));
        return l;
    }

    /** Gera um arquivo .ico com imagens PNG embutidas (formato aceito pelo Windows Vista ou superior). */
    public static void writeIco(Path file) throws IOException {
        int[] sizes = {16, 20, 24, 32, 40, 48, 64, 128, 256};
        List<byte[]> pngs = new ArrayList<>();
        for (int s : sizes) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ImageIO.write(image(s), "png", bos);
            pngs.add(bos.toByteArray());
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteBuffer header = ByteBuffer.allocate(6 + 16 * sizes.length).order(ByteOrder.LITTLE_ENDIAN);
        header.putShort((short) 0).putShort((short) 1).putShort((short) sizes.length);
        int offset = 6 + 16 * sizes.length;
        for (int i = 0; i < sizes.length; i++) {
            int s = sizes[i];
            header.put((byte) (s >= 256 ? 0 : s)).put((byte) (s >= 256 ? 0 : s)).put((byte) 0).put((byte) 0);
            header.putShort((short) 1).putShort((short) 32);
            header.putInt(pngs.get(i).length).putInt(offset);
            offset += pngs.get(i).length;
        }
        out.write(header.array());
        for (byte[] p : pngs) out.write(p);
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (DataOutputStream dos = new DataOutputStream(Files.newOutputStream(file))) {
            dos.write(out.toByteArray());
        }
    }

    /** Ferramenta de build: {@code java horasextras.desktop.Logo <saida.ico> [saida.png]}. */
    public static void main(String[] args) throws IOException {
        writeIco(Path.of(args[0]));
        if (args.length > 1) ImageIO.write(image(512), "png", Path.of(args[1]).toFile());
    }
}
