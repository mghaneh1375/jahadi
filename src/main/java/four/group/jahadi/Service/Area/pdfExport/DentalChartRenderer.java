package four.group.jahadi.Service.Area.pdfExport;

import four.group.jahadi.Models.Dental.DentalRecord;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.*;
import java.util.List;
import javax.imageio.ImageIO;

/**
 * Java2D translation of ToothChart.jsx. Coordinates, FDI order and palette are shared contracts.
 */
public final class DentalChartRenderer {
  public static final Map<String, String> COLORS = new LinkedHashMap<>();

  static {
    COLORS.put("SCALING", "#93C5FD");
    COLORS.put("FLUORIDE", "#67E8F9");
    COLORS.put("RESTORATION", "#86EFAC");
    COLORS.put("ROOT_CANAL", "#FCA5A5");
    COLORS.put("SURGERY", "#FDBA74");
    COLORS.put("SSC", "#C4B5FD");
    COLORS.put("PULPOTOMY", "#F9A8D4");
    COLORS.put("SEALANT", "#FDE68A");
  }

  private DentalChartRenderer() {}

  public static int[][] rows(String dentition) {
    int n = "CHILD".equals(dentition) ? 5 : 8, q = n == 5 ? 5 : 1;
    int[][] rows = new int[2][n * 2];
    for (int i = 0; i < n; i++) {
      rows[0][i] = q * 10 + n - i;
      rows[0][n + i] = (q + 1) * 10 + i + 1;
      rows[1][i] = (q + 3) * 10 + n - i;
      rows[1][n + i] = (q + 2) * 10 + i + 1;
    }
    return rows;
  }

  private static Path2D crown(int n) {
    Path2D p = new Path2D.Double();
    if (n <= 2) {
      p.moveTo(8, 58);
      p.curveTo(5, 50, 5, 35, 9, 30);
      p.quadTo(23, 26, 37, 30);
      p.curveTo(41, 35, 41, 50, 38, 58);
      p.quadTo(23, 65, 8, 58);
    } else if (n == 3) {
      p.moveTo(8, 58);
      p.curveTo(5, 49, 7, 36, 14, 31);
      p.lineTo(23, 25);
      p.lineTo(32, 31);
      p.curveTo(39, 36, 41, 49, 38, 58);
      p.quadTo(23, 65, 8, 58);
    } else {
      p.moveTo(5, 58);
      p.curveTo(1, 48, 2, 32, 9, 29);
      p.quadTo(15, 25, 22, 30);
      p.quadTo(30, 24, 38, 29);
      p.curveTo(45, 33, 45, 48, 41, 58);
      p.quadTo(23, 65, 5, 58);
    }
    p.closePath();
    return p;
  }

  private static Path2D roots(int n) {
    Path2D p = new Path2D.Double();
    if (n <= 3) {
      p.moveTo(10, 55);
      p.quadTo(12, 84, 22, 111);
      p.quadTo(26, 116, 28, 105);
      p.lineTo(36, 55);
    } else {
      p.moveTo(8, 55);
      p.curveTo(5, 75, 3, 94, 9, 108);
      p.quadTo(14, 112, 18, 88);
      p.lineTo(23, 72);
      p.lineTo(30, 94);
      p.quadTo(35, 113, 40, 106);
      p.quadTo(44, 82, 38, 55);
    }
    p.closePath();
    return p;
  }

  public static BufferedImage render(DentalRecord record) {
    int[][] rows = rows(record.getDentition());
    int width = rows[0].length * 50 + 20;
    int resolution = Math.max(3, (int) Math.ceil(2400d / width));
    BufferedImage image =
        new BufferedImage(width * resolution, 300 * resolution, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = image.createGraphics();
    try {
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, image.getWidth(), image.getHeight());
      g.scale(resolution, resolution);
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(
          RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      for (int row = 0; row < 2; row++)
        for (int i = 0; i < rows[row].length; i++) {
          int tooth = rows[row][i], n = tooth % 10;
          Graphics2D t = (Graphics2D) g.create();
          try {
            t.translate(10 + i * 50, row == 0 ? 18 : 158);
            t.setFont(new Font("SansSerif", Font.PLAIN, 11));
            t.setColor(Color.decode("#334155"));
            t.drawString(
                String.valueOf(tooth),
                23 - t.getFontMetrics().stringWidth(String.valueOf(tooth)) / 2f,
                row == 0 ? 0 : 133);
            Graphics2D shape = (Graphics2D) t.create();
            try {
              if (row == 0) {
                shape.translate(0, 120);
                shape.scale(1, -1);
              }
              shape.setStroke(new BasicStroke(.7f));
              shape.setPaint(
                  new LinearGradientPaint(
                      0,
                      0,
                      46,
                      0,
                      new float[] {0, .45f, 1},
                      new Color[] {
                        Color.decode("#b6a083"), Color.decode("#f8edd8"), Color.decode("#c3ab8a")
                      }));
              shape.fill(roots(n));
              shape.setColor(Color.decode("#b5a48b"));
              shape.draw(roots(n));
              shape.setPaint(
                  new LinearGradientPaint(
                      0,
                      0,
                      46,
                      0,
                      new float[] {0, .35f, .7f, 1},
                      new Color[] {
                        Color.decode("#c6b69d"),
                        Color.decode("#fffdf4"),
                        Color.decode("#f1e7d3"),
                        Color.decode("#b5a48b")
                      }));
              shape.fill(crown(n));
              shape.setColor(Color.decode("#b5a48b"));
              shape.draw(crown(n));
              Map<String, DentalRecord.Action> bands = new LinkedHashMap<>();
              for (var a : safe(record.getActions()))
                if (a.getTooth() == null || a.getTooth() == tooth)
                  bands.put(a.getType() + ":" + a.isDone(), a);
              Graphics2D fill = (Graphics2D) shape.create();
              try {
                fill.clip(crown(n));
                int b = 0;
                for (var a : bands.values()) {
                  double x = b++ * 46d / bands.size(), w = 46d / bands.size();
                  Graphics2D band = (Graphics2D) fill.create();
                  try {
                    band.clip(new Rectangle2D.Double(x, 25, w, 40));
                    band.setComposite(AlphaComposite.SrcOver.derive(.8f));
                    band.setColor(Color.decode(COLORS.getOrDefault(a.getType(), "#CBD5E1")));
                    band.fill(new Rectangle2D.Double(x, 25, w, 40));
                    if (!a.isDone()) {
                      band.setColor(Color.WHITE);
                      band.setStroke(new BasicStroke(2));
                      for (int d = -60; d < 100; d += 6)
                        band.draw(new Line2D.Double(d, 20, d + 32, 70));
                    }
                  } finally {
                    band.dispose();
                  }
                }
              } finally {
                fill.dispose();
              }
              if (n >= 4) {
                Path2D groove = new Path2D.Double();
                groove.moveTo(10, 37);
                groove.quadTo(23, 43, 35, 36);
                groove.moveTo(23, 39);
                groove.lineTo(23, 51);
                shape.setColor(new Color(163, 141, 114, 115));
                shape.draw(groove);
              }
            } finally {
              shape.dispose();
            }
            if (safe(record.getImages()).stream().anyMatch(a -> a.getTooth() == tooth)) {
              t.setColor(Color.decode("#0f766e"));
              t.fillOval(30, 8, 16, 16);
              t.setColor(Color.WHITE);
              t.drawRect(34, 12, 8, 7);
              t.drawLine(34, 19, 38, 15);
              t.drawLine(38, 15, 42, 19);
            }
          } finally {
            t.dispose();
          }
        }
    } finally {
      g.dispose();
    }
    return image;
  }

  static <T> List<T> safe(List<T> items) {
    return items == null ? Collections.emptyList() : items;
  }

  public static String png(BufferedImage image) {
    try {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      if (!ImageIO.write(image, "png", bytes)) throw new IOException("PNG encoder unavailable");
      return "data:image/png;base64," + Base64.getEncoder().encodeToString(bytes.toByteArray());
    } catch (IOException e) {
      throw new IllegalStateException("Cannot render dental artwork", e);
    }
  }
}
