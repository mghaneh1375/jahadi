package four.group.jahadi.Service.Area.pdfExport;

import four.group.jahadi.DTO.Patient.PatientJourneyRow;
import four.group.jahadi.Models.Patient;
import four.group.jahadi.Service.Area.PatientJourneyStages;
import java.util.ArrayList;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import javax.imageio.ImageIO;
import java.util.Base64;
import java.util.List;
import java.util.Properties;

import static four.group.jahadi.Utility.Utility.date;
import static four.group.jahadi.Utility.Utility.escape;

/**
 * Print timeline: bundled IcoMoon glyphs, auto-height text bands and separate connectors keep paths clear of text.
 */
public final class PatientJourneyPdfBuilder {
    private static final Properties ICONS = loadIcons();
    private static final Font ICON_FONT = loadIconFont();
    private static final String TEAL = "#10b8a6";

    private PatientJourneyPdfBuilder() {
    }

    public static String html(Patient patient, String trip, String area, List<PatientJourneyRow> rows) {
        StringBuilder out = new StringBuilder("<html dir='rtl'><head><meta charset='UTF-8'><style>body{font-family:vazirmatn;direction:rtl;font-size:10pt;line-height:1.65;color:#3e4960}h2{font-size:16pt;margin-bottom:5mm}p{margin:2mm 0}.band{width:186mm;border-collapse:collapse;table-layout:fixed;page-break-inside:avoid}.band td{padding:0;vertical-align:top;border:0}.step{text-align:center;overflow-wrap:break-word}.title{font-size:11pt;font-weight:bold;line-height:1.6;margin:2mm 0 1mm}.status{font-size:8.5pt;line-height:1.6;margin-bottom:2mm}.submodule{font-size:9.5pt;color:#526078;line-height:1.7;margin:2mm 0 3mm}.step-meta{width:100%;border-collapse:collapse;table-layout:fixed;margin-top:2mm}.step-meta td{font-size:9pt;line-height:1.8;padding:1.2mm 0;vertical-align:top}.step-meta .meta-label{width:18mm;color:#778398;text-align:right;font-size:8.5pt}.step-meta .meta-value{color:#48566d;text-align:center}.identity{padding-bottom:7mm;font-size:10pt;line-height:1.8}</style></head><body>");
        out.append("<htmlpagefooter name='journeyFooter'><div style='text-align:center;direction:ltr'>{PAGENO} / {nbpg}</div></htmlpagefooter><sethtmlpagefooter name='journeyFooter' value='on'/><h2>گزارش مسیر بیمار</h2>");
        out.append("<div class='identity'><p>").append(escape(patient.getName())).append(" | شماره پرونده: ")
                .append(escape(patient.getPatientNo())).append("</p><p>اردو: ").append(escape(trip))
                .append(" | منطقه: ").append(escape(area)).append("</p></div>");
        out.append("<!--pdf-chunk-->");
        if (rows.isEmpty()) out.append("<p>مراجعه‌ای ثبت نشده است</p>");
        List<List<PatientJourneyRow>> stages = PatientJourneyStages.group(rows);
        List<PatientJourneyRow> heads = new ArrayList<>();
        stages.forEach(stage -> heads.add(stage.get(0)));
        PatientJourneyRow newestHead = rows.isEmpty() ? null : stages.stream()
            .filter(stage -> stage.contains(rows.get(0))).findFirst().orElseThrow().get(0);
        for (int start = 0; start < stages.size(); start += 3) {
            boolean continues = start + 3 < stages.size();
            boolean continued = start > 0;
            out.append("<table class='band' dir='rtl'><tr><td style='width:6mm'>");
            out.append(image(32, 90, "6mm", "16mm", g -> stroke(g, continues ? new double[][]{{32, 45}, {0, 45, 0, 77}, {0, 90}} : new double[][]{{0, 45}, {32, 45}})));
            out.append("</td><td colspan='3' style='width:174mm'>").append(iconStrip(heads, start, newestHead)).append("</td><td style='width:6mm'>");
            out.append(image(32, 90, "6mm", "16mm", g -> stroke(g, continued ? new double[][]{{32, 0}, {32, 13}, {32, 45, 0, 45}} : new double[][]{{0, 45}, {32, 45}})));
            out.append("</td></tr><tr><td style='width:6mm;").append(continues ? "border-right:0.3mm solid " + TEAL : "").append("'></td>");
            // RTL table cell order and mirrored artwork place the earliest stage on the physical left.
            for (int slot = 2; slot >= 0; slot--) {
                out.append("<td class='step' dir='rtl' style='width:58mm;padding:0 3mm 5mm'>");
                int index = start + slot;
                if (index < stages.size()) {
                    List<PatientJourneyRow> stage = stages.get(index);
                    if (stage.size() == 1) appendStep(out, stage.get(0), heads.get(index) == newestHead);
                    else {
                        out.append("<table data-parallel-group='SCREENING' dir='rtl' style='width:100%;border-collapse:collapse'>");
                        for (int branch = 0; branch < stage.size(); branch++) {
                            PatientJourneyRow row = stage.get(branch);
                            out.append("<tr><td style='border-left:0.3mm solid " + TEAL + ";padding:0 2mm 5mm'>");
                            if (branch > 0) {
                                final boolean newest = heads.get(index) == newestHead;
                                out.append(image(333, 90, "50mm", "16mm", g -> {
                                    stroke(g, new double[][]{{0,45},{333,45}});
                                    drawIcon(g, row, 166, newest);
                                }));
                            }
                            appendStep(out, row, heads.get(index) == newestHead);
                            out.append("</td></tr>");
                        }
                        out.append("</table>");
                    }
                }
                out.append("</td>");
            }
            out.append("<td style='width:6mm'></td></tr>");
            if (continues) {
                out.append("<tr><td>").append(image(32, 64, "6mm", "12mm", g -> stroke(g, new double[][]{{0, 0}, {0, 32, 32, 32}})))
                        .append("</td><td colspan='3'>").append(image(1000, 64, "174mm", "12mm", g -> stroke(g, new double[][]{{0, 32}, {1000, 32}})))
                        .append("</td><td>").append(image(32, 64, "6mm", "12mm", g -> stroke(g, new double[][]{{0, 32}, {32, 32, 32, 64}}))).append("</td></tr>");
            }
            out.append("</table><!--pdf-chunk-->");
        }
        return out.append("</body></html>").toString();
    }

    private static void appendStep(StringBuilder out, PatientJourneyRow row, boolean newest) {
        out.append("<div class='title' style='color:").append(newest ? TEAL : "#3e4960").append("'>").append(escape(row.getModuleName())).append("</div>")
                .append("<div class='status' style='color:").append(row.isRecepted() ? "#7f8998" : "#d7525c").append("'>")
                .append(row.isRecepted() ? "پذیرش شده" : "پذیرش نشده").append("</div>");
        if (row.getSubModuleName() != null)
            out.append("<div class='submodule'>").append(escape(row.getSubModuleName())).append("</div>");
        out.append("<table class='step-meta' dir='rtl'><tr><td class='meta-label'>زمان ارجاع</td><td class='meta-value' dir='ltr'>")
                .append(escape(date(row.getReferAt()))).append("</td></tr><tr><td class='meta-label'>پزشک</td><td class='meta-value'>")
                .append(escape(row.getDoctorName())).append("</td></tr>");
        if (row.getFillFormAt() != null)
            out.append("<tr><td class='meta-label'>اولین ثبت فرم</td><td class='meta-value' dir='ltr'>")
                    .append(escape(date(row.getFillFormAt()))).append("</td></tr>");
        out.append("</table>");
    }

    private static String iconStrip(List<PatientJourneyRow> rows, int start, PatientJourneyRow newestHead) {
        return image(1000, 90, "174mm", "16mm", g -> {
            stroke(g, new double[][]{{0, 45}, {1000, 45}});
            for (int slot = 0; slot < 3 && start + slot < rows.size(); slot++) {
                int center = 833 - slot * 333;
                drawIcon(g, rows.get(start + slot), center, rows.get(start + slot) == newestHead);
            }
        });
    }

    private static void drawIcon(Graphics2D g, PatientJourneyRow row, int center, boolean newest) {
                Color color = Color.decode(newest ? TEAL : "#858594");
                String glyph = ICONS.getProperty(row.getModuleIcon() == null ? "" : row.getModuleIcon(), ICONS.getProperty("icon-stethoscope"));
                g.setColor(Color.WHITE);
                g.fillOval(center - 40, 5, 80, 80);
                g.setColor(Color.decode(newest ? TEAL : "#e0e1e8"));
                g.drawOval(center - 40, 5, 80, 80);
                g.setFont(ICON_FONT.deriveFont(40f));
                g.setColor(color);
                java.awt.FontMetrics metrics = g.getFontMetrics();
                // Keep glyphs upright while the diagram artwork is mirrored horizontally.
                Graphics2D glyphGraphics = (Graphics2D) g.create();
                try {
                    glyphGraphics.translate(center * 2, 0);
                    glyphGraphics.scale(-1, 1);
                    glyphGraphics.drawString(glyph, center - metrics.stringWidth(glyph) / 2, 45 + (metrics.getAscent() - metrics.getDescent()) / 2);
                } finally {
                    glyphGraphics.dispose();
                }
    }

    private static void stroke(Graphics2D g, double[][] points) {
        Path2D path = new Path2D.Double();
        path.moveTo(points[0][0], points[0][1]);
        for (int i = 1; i < points.length; i++) {
            if (points[i].length == 4) path.quadTo(points[i][0], points[i][1], points[i][2], points[i][3]);
            else path.lineTo(points[i][0], points[i][1]);
        }
        g.setColor(Color.decode(TEAL));
        g.setStroke(new BasicStroke(1.5f));
        g.draw(path);
    }

    private static String image(int width, int height, String printWidth, String printHeight, Consumer<Graphics2D> draw) {
        BufferedImage raster = new BufferedImage(width * 3, height * 3, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = raster.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, raster.getWidth(), raster.getHeight());
            g.scale(3, 3);
            g.translate(width, 0);
            g.scale(-1, 1);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            draw.accept(g);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            ImageIO.write(raster, "png", output);
            return "<img alt='' style='width:" + printWidth + ";height:" + printHeight + "' src='data:image/png;base64," + Base64.getEncoder().encodeToString(output.toByteArray()) + "'/>";
        } catch (IOException e) {
            throw new IllegalStateException("Cannot render journey artwork", e);
        } finally {
            g.dispose();
        }
    }

    private static Font loadIconFont() {
        try (InputStream source = PatientJourneyPdfBuilder.class.getResourceAsStream("/fonts/journey-icomoon.ttf")) {
            if (source == null) throw new IllegalStateException("Missing journey icon font");
            return Font.createFont(Font.TRUETYPE_FONT, source);
        } catch (IOException | FontFormatException e) {
            throw new IllegalStateException("Cannot read journey icon font", e);
        }
    }

    private static Properties loadIcons() {
        Properties icons = new Properties();
        try (InputStream source = PatientJourneyPdfBuilder.class.getResourceAsStream("/patient-journey-icons.properties")) {
            if (source == null) throw new IllegalStateException("Missing journey icons");
            icons.load(source);
            return icons;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read journey icons", e);
        }
    }
}
