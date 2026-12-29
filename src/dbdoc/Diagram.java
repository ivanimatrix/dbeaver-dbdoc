package dbdoc;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.*;
import org.eclipse.swt.widgets.Display;

import java.io.ByteArrayOutputStream;
import java.util.*;

/** Dibuja el modelo gráfico: tablas referenciadas a la izquierda, dependientes a la derecha. */
final class Diagram {
    private static final int BOX = 210, GAP_X = 110, GAP_Y = 36, LINE = 18, MARGIN = 20, PER_COLUMN = 6;

    static void draw(Display display, Model.Database db) {
        List<Model.Table> tables = db.tables.stream().filter(t -> !t.view).toList();
        if (tables.isEmpty()) return;
        boolean keysOnly = tables.size() > 15;
        boolean schemas = tables.stream().map(t -> t.schema).distinct().count() > 1;
        Map<String, Model.Table> byName = new HashMap<>();
        tables.forEach(t -> byName.put(HtmlRenderer.label(t, schemas), t));
        Map<Integer, List<Model.Table>> levels = new TreeMap<>();
        for (Model.Table t : tables) {
            levels.computeIfAbsent(level(t, byName, new HashSet<>()), k -> new ArrayList<>()).add(t);
        }

        Map<Model.Table, Rectangle> boxes = new LinkedHashMap<>();
        int x = MARGIN + 30, width = 0, height = 0;
        for (List<Model.Table> level : levels.values()) {
            for (int start = 0; start < level.size(); start += PER_COLUMN) {
                int y = MARGIN;
                for (Model.Table t : level.subList(start, Math.min(start + PER_COLUMN, level.size()))) {
                    Rectangle r = new Rectangle(x, y, BOX, LINE * (columns(t, keysOnly).size() + 1) + 10);
                    boxes.put(t, r);
                    y += r.height + GAP_Y;
                    width = Math.max(width, x + BOX + MARGIN + 30);
                    height = Math.max(height, y);
                }
                x += BOX + GAP_X;
            }
        }
        // Límite para que una base muy grande no agote la memoria
        if ((long) width * height > 24_000_000L) return;

        Image image = new Image(display, width, height);
        GC gc = new GC(image);
        Font normal = new Font(display, "Arial", 9, SWT.NORMAL), bold = new Font(display, "Arial", 9, SWT.BOLD);
        Color blue = new Color(21, 101, 192), white = new Color(255, 255, 255), black = new Color(30, 30, 30),
            gray = new Color(110, 110, 110);
        try {
            gc.setAntialias(SWT.ON);
            gc.setBackground(white);
            gc.fillRectangle(0, 0, width, height);
            gc.setFont(normal);
            for (Model.Table child : tables) {
                for (Model.Constraint fk : HtmlRenderer.of(child, "FK")) {
                    Model.Table parent = byName.get(fk.targetTable());
                    if (parent == null) continue;
                    Rectangle a = boxes.get(parent), b = boxes.get(child);
                    boolean one = child.constraints.stream().anyMatch(k -> (k.type().equals("PK")
                        || k.type().equals("UNIQUE")) && !k.columns().isEmpty() && fk.columns().containsAll(k.columns()));
                    // La línea llega a la altura de la columna foránea, para que no se superpongan
                    int row = 0;
                    List<Model.Column> shown = columns(child, keysOnly);
                    for (int i = 0; i < shown.size(); i++) {
                        if (fk.columns().contains(shown.get(i).name())) {
                            row = i;
                            break;
                        }
                    }
                    int ay = a.y + LINE / 2 + 4, by = b.y + LINE + 7 + row * LINE + LINE / 2;
                    boolean forward = b.x > a.x;
                    int ax = forward ? a.x + a.width : a.x, bx = b.x;
                    int middle = forward ? bx - GAP_X / 2 : Math.min(ax, bx) - 25;
                    gc.setForeground(gray);
                    gc.drawPolyline(new int[] {ax, ay, middle, ay, middle, by, bx, by});
                    gc.setForeground(black);
                    gc.drawText("1", forward ? ax + 5 : ax - 12, ay - 16, true);
                    gc.drawText(one ? "0..1" : "N", bx - (one ? 26 : 14), by - 16, true);
                }
            }
            for (var entry : boxes.entrySet()) {
                Model.Table t = entry.getKey();
                Rectangle r = entry.getValue();
                gc.setBackground(white);
                gc.fillRectangle(r);
                gc.setBackground(blue);
                gc.fillRectangle(r.x, r.y, r.width, LINE + 4);
                gc.setForeground(blue);
                gc.drawRectangle(r);
                gc.setClipping(r);
                gc.setFont(bold);
                gc.setForeground(white);
                gc.drawText(HtmlRenderer.label(t, schemas), r.x + 8, r.y + 3, true);
                gc.setFont(normal);
                gc.setForeground(black);
                int y = r.y + LINE + 7;
                for (Model.Column c : columns(t, keysOnly)) {
                    String mark = isKey(t, "PK", c) ? "PK  " : isKey(t, "FK", c) ? "FK  " : "      ";
                    gc.drawText(mark + c.name(), r.x + 8, y, true);
                    y += LINE;
                }
                gc.setClipping((Rectangle) null);
            }
        } finally {
            gc.dispose();
            normal.dispose();
            bold.dispose();
        }
        ImageLoader loader = new ImageLoader();
        loader.data = new ImageData[] {image.getImageData()};
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        loader.save(bytes, SWT.IMAGE_PNG);
        image.dispose();
        db.diagram = bytes.toByteArray();
        db.diagramWidth = width;
        db.diagramHeight = height;
    }

    private static int level(Model.Table t, Map<String, Model.Table> byName, Set<Model.Table> path) {
        if (!path.add(t) || path.size() > 8) return 0; // ciclos y cadenas muy largas
        int level = 0;
        for (Model.Constraint fk : HtmlRenderer.of(t, "FK")) {
            Model.Table parent = byName.get(fk.targetTable());
            if (parent != null && parent != t) level = Math.max(level, 1 + level(parent, byName, path));
        }
        path.remove(t);
        return level;
    }

    private static boolean isKey(Model.Table t, String type, Model.Column c) {
        return HtmlRenderer.of(t, type).stream().anyMatch(k -> k.columns().contains(c.name()));
    }

    private static List<Model.Column> columns(Model.Table t, boolean keysOnly) {
        return keysOnly ? t.columns.stream().filter(c -> isKey(t, "PK", c) || isKey(t, "FK", c)).toList() : t.columns;
    }
}
