package dbdoc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

/**
 * Convierte el HTML que generan los renderizadores (subconjunto conocido y con el contenido
 * escapado) en un .docx editable, sin librerías externas.
 */
public final class DocxWriter {
    private static final Pattern TOKEN = Pattern.compile("<[^>]*>|[^<]+");
    private final StringBuilder body = new StringBuilder(), runs = new StringBuilder();
    private final List<byte[]> images = new ArrayList<>();
    private String style;
    private boolean bold, header, pageBreak;
    private final int width; // ancho útil en twips
    private List<String[]> rows;
    private List<String> cells;

    private DocxWriter(boolean landscape) { width = landscape ? 14570 : 9638; }

    public static byte[] convert(String html, boolean landscape) throws IOException {
        DocxWriter w = new DocxWriter(landscape);
        w.parse(html.substring(html.indexOf("<body>") + 6).replaceAll("(?s)<(button|script)[^>]*>.*?</\\1>", ""));
        return w.zip(landscape);
    }

    private void parse(String html) {
        Matcher m = TOKEN.matcher(html);
        while (m.find()) {
            String t = m.group();
            if (!t.startsWith("<")) {
                text(unescape(t));
                continue;
            }
            boolean end = t.startsWith("</");
            String name = t.substring(end ? 2 : 1).split("[\\s>/]", 2)[0];
            switch (name) {
                case "h1", "h2", "h3", "h4", "h5", "p", "li" -> {
                    if (cells != null) break;
                    flush();
                    if (!end) {
                        pageBreak |= t.contains("salto");
                        style = switch (name) {
                            case "h1" -> "Title";
                            case "h2" -> "Heading1";
                            case "h3" -> "Heading2";
                            case "h4" -> "Heading3";
                            case "li" -> "ListBullet";
                            default -> null;
                        };
                    }
                }
                case "strong" -> bold = !end;
                case "br" -> runs.append("<w:r><w:br/></w:r>");
                case "table" -> {
                    if (!end) {
                        flush();
                        rows = new ArrayList<>();
                    } else {
                        table();
                    }
                }
                case "tr" -> {
                    if (!end) {
                        cells = new ArrayList<>();
                        header = false;
                    } else {
                        rows.add(cells.toArray(String[]::new));
                        cells = null;
                    }
                }
                case "th", "td" -> {
                    if (!end) {
                        header = name.equals("th");
                        runs.setLength(0);
                    } else {
                        cells.add((header ? "H" : "D") + runs);
                        runs.setLength(0);
                    }
                }
                case "img" -> image(t);
                default -> { }
            }
        }
        flush();
    }

    private void text(String s) {
        if (s.isBlank() && runs.isEmpty()) return;
        boolean head = cells != null && header;
        runs.append("<w:r>");
        if (bold || head) {
            runs.append("<w:rPr><w:b/>").append(head ? "<w:color w:val=\"FFFFFF\"/>" : "").append("</w:rPr>");
        }
        runs.append("<w:t xml:space=\"preserve\">").append(xml(s.replace('\n', ' '))).append("</w:t></w:r>");
    }

    private void flush() {
        if (runs.isEmpty() || cells != null) return;
        body.append("<w:p><w:pPr>");
        if (style != null) body.append("<w:pStyle w:val=\"").append(style).append("\"/>");
        if (pageBreak) body.append("<w:pageBreakBefore/>");
        body.append("</w:pPr>").append(runs).append("</w:p>");
        runs.setLength(0);
        style = null;
        pageBreak = false;
    }

    private void table() {
        if (rows.isEmpty()) return;
        int columns = rows.getFirst().length;
        body.append("<w:tbl><w:tblPr><w:tblStyle w:val=\"Grid\"/><w:tblW w:w=\"5000\" w:type=\"pct\"/></w:tblPr><w:tblGrid>")
            .append(("<w:gridCol w:w=\"" + width / columns + "\"/>").repeat(columns)).append("</w:tblGrid>");
        for (String[] row : rows) {
            boolean head = row.length > 0 && row[0].startsWith("H");
            body.append("<w:tr>").append(head ? "<w:trPr><w:tblHeader/></w:trPr>" : "");
            for (String cell : row) {
                body.append("<w:tc><w:tcPr>")
                    .append(head ? "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"1565C0\"/>" : "")
                    .append("</w:tcPr><w:p><w:pPr><w:pStyle w:val=\"Cell\"/></w:pPr>")
                    .append(cell.substring(1)).append("</w:p></w:tc>");
            }
            body.append("</w:tr>");
        }
        body.append("</w:tbl><w:p/>");
        rows = null;
    }

    private void image(String tag) {
        Matcher m = Pattern.compile("width=\"(\\d+)\" height=\"(\\d+)\" src=\"data:image/png;base64,([^\"]+)\"").matcher(tag);
        if (!m.find()) return;
        flush();
        images.add(Base64.getDecoder().decode(m.group(3)));
        int id = images.size();
        double w = Integer.parseInt(m.group(1)) * 9525.0, h = Integer.parseInt(m.group(2)) * 9525.0;
        double scale = Math.min(1, Math.min(width * 635.0 / w, 7_800_000 / h));
        String size = "cx=\"" + (long) (w * scale) + "\" cy=\"" + (long) (h * scale) + "\"";
        body.append("<w:p><w:r><w:drawing><wp:inline><wp:extent ").append(size).append("/><wp:docPr id=\"")
            .append(id).append("\" name=\"Diagram ").append(id).append("\"/><a:graphic><a:graphicData uri=\"")
            .append("http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic><pic:nvPicPr><pic:cNvPr id=\"")
            .append(id).append("\" name=\"image").append(id).append(".png\"/><pic:cNvPicPr/></pic:nvPicPr>")
            .append("<pic:blipFill><a:blip r:embed=\"img").append(id).append("\"/><a:stretch><a:fillRect/></a:stretch>")
            .append("</pic:blipFill><pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext ").append(size)
            .append("/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>")
            .append("</a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>");
    }

    private static String style(String id, String name, int size, String color, boolean bold, int before, String extra) {
        return "<w:style w:type=\"paragraph\" w:styleId=\"" + id + "\"><w:name w:val=\"" + name + "\"/>"
            + (id.equals("Normal") ? "" : "<w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/>")
            + "<w:qFormat/><w:pPr>" + extra + "<w:spacing w:before=\"" + before + "\" w:after=\"120\"/></w:pPr><w:rPr>"
            + (bold ? "<w:b/>" : "") + "<w:color w:val=\"" + color + "\"/><w:sz w:val=\"" + size + "\"/></w:rPr></w:style>";
    }

    private byte[] zip(boolean landscape) throws IOException {
        String w = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
        String rel = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
        String pkg = "http://schemas.openxmlformats.org/package/2006/relationships";
        String type = "application/vnd.openxmlformats-officedocument.wordprocessingml.";
        StringBuilder border = new StringBuilder();
        for (String side : new String[] {"top", "left", "bottom", "right", "insideH", "insideV"}) {
            border.append("<w:").append(side).append(" w:val=\"single\" w:sz=\"4\" w:color=\"999999\"/>");
        }
        String styles = "<w:styles xmlns:w=\"" + w + "\"><w:docDefaults><w:rPrDefault><w:rPr>"
            + "<w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Calibri\" w:eastAsia=\"SimSun\"/>"
            + "</w:rPr></w:rPrDefault></w:docDefaults>"
            + style("Normal", "Normal", 22, "222222", false, 0, "")
            + style("Title", "Title", 40, "0D47A1", true, 0, "")
            + style("Heading1", "heading 1", 30, "1565C0", true, 360, "<w:keepNext/><w:outlineLvl w:val=\"0\"/>")
            + style("Heading2", "heading 2", 26, "0D47A1", true, 240, "<w:keepNext/><w:outlineLvl w:val=\"1\"/>")
            + style("Heading3", "heading 3", 23, "0D47A1", true, 160, "<w:keepNext/><w:outlineLvl w:val=\"2\"/>")
            + style("ListBullet", "List Bullet", 22, "222222", false, 0,
                "<w:numPr><w:numId w:val=\"1\"/></w:numPr>")
            + style("Cell", "Table Text", 17, "222222", false, 20, "")
            + "<w:style w:type=\"table\" w:styleId=\"Grid\"><w:name w:val=\"Table Grid\"/><w:tblPr><w:tblBorders>"
            + border + "</w:tblBorders></w:tblPr></w:style></w:styles>";
        String numbering = "<w:numbering xmlns:w=\"" + w + "\"><w:abstractNum w:abstractNumId=\"0\"><w:lvl w:ilvl=\"0\">"
            + "<w:start w:val=\"1\"/><w:numFmt w:val=\"bullet\"/><w:lvlText w:val=\"•\"/><w:pPr>"
            + "<w:ind w:left=\"720\" w:hanging=\"360\"/></w:pPr></w:lvl></w:abstractNum>"
            + "<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num></w:numbering>";
        String page = landscape ? "w:w=\"16838\" w:h=\"11906\" w:orient=\"landscape\"" : "w:w=\"11906\" w:h=\"16838\"";
        String document = "<w:document xmlns:w=\"" + w + "\" xmlns:r=\"" + rel + "\""
            + " xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\""
            + " xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\""
            + " xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><w:body>" + body
            + "<w:sectPr><w:pgSz " + page + "/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\""
            + " w:left=\"1134\" w:header=\"567\" w:footer=\"567\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>";

        Map<String, String> parts = new LinkedHashMap<>();
        parts.put("[Content_Types].xml", "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
            + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
            + "<Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"png\" ContentType=\"image/png\"/>"
            + "<Override PartName=\"/word/document.xml\" ContentType=\"" + type + "document.main+xml\"/>"
            + "<Override PartName=\"/word/styles.xml\" ContentType=\"" + type + "styles+xml\"/>"
            + "<Override PartName=\"/word/numbering.xml\" ContentType=\"" + type + "numbering+xml\"/></Types>");
        parts.put("_rels/.rels", "<Relationships xmlns=\"" + pkg + "\"><Relationship Id=\"r1\" Type=\"" + rel
            + "/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
        StringBuilder links = new StringBuilder("<Relationships xmlns=\"" + pkg + "\"><Relationship Id=\"s\" Type=\""
            + rel + "/styles\" Target=\"styles.xml\"/><Relationship Id=\"n\" Type=\"" + rel
            + "/numbering\" Target=\"numbering.xml\"/>");
        for (int i = 1; i <= images.size(); i++) {
            links.append("<Relationship Id=\"img").append(i).append("\" Type=\"").append(rel)
                .append("/image\" Target=\"media/image").append(i).append(".png\"/>");
        }
        parts.put("word/_rels/document.xml.rels", links.append("</Relationships>").toString());
        parts.put("word/document.xml", document);
        parts.put("word/styles.xml", styles);
        parts.put("word/numbering.xml", numbering);

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (var part : parts.entrySet()) {
                zip.putNextEntry(new ZipEntry(part.getKey()));
                zip.write(part.getValue().getBytes(StandardCharsets.UTF_8));
            }
            for (int i = 0; i < images.size(); i++) {
                zip.putNextEntry(new ZipEntry("word/media/image" + (i + 1) + ".png"));
                zip.write(images.get(i));
            }
        }
        return bytes.toByteArray();
    }

    private static String unescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
            .replace("&mdash;", "—").replace("&amp;", "&");
    }

    private static String xml(String s) {
        return s.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "")
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
