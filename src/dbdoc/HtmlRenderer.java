package dbdoc;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Genera un HTML autocontenido con el formato del diccionario de datos de referencia. */
public final class HtmlRenderer {
    static final String CSS = """
        :root{color-scheme:light}
        *{print-color-adjust:exact;-webkit-print-color-adjust:exact}
        body{font-family:Arial,Helvetica,sans-serif;margin:40px;color:#333;background:#fff}
        .portada{text-align:center;margin-top:30px}
        h1{color:#0d47a1;border-bottom:3px solid #0d47a1;padding-bottom:10px}
        h2{color:#1565c0;margin-top:50px}
        table{width:100%;border-collapse:collapse;margin-top:10px;border:2px solid #0d47a1}
        th{background:#1565c0;color:#fff;padding:8px;border:1px solid #0d47a1;font-size:13px}
        td{border:1px solid #999;padding:6px;font-size:12px;overflow-wrap:anywhere}
        tr:nth-child(even){background:#f5f5f5}
        .indice li{margin-bottom:6px}
        .pk{color:#2e7d32;font-weight:bold}
        .restriccion-tipo{display:inline-block;padding:3px 8px;border-radius:4px;font-size:12px;font-weight:bold;color:#fff;border:1px solid rgba(0,0,0,.2)}
        .restriccion-tipo.pk{background:#2e7d32}.restriccion-tipo.fk{background:#c62828}
        .restriccion-tipo.uniq{background:#e65100}.restriccion-tipo.check{background:#6a1b9a}
        .restriccion-tipo.idx{background:#0277bd}
        .reglas{font-size:12px;line-height:1.6;margin:5px 0 15px;padding-left:20px}
        .imprimir{position:fixed;top:10px;right:10px;background:#1565c0;color:#fff;border:0;border-radius:4px;padding:10px 14px;cursor:pointer}
        @page{margin:14mm}
        @media print{.imprimir{display:none}body{margin:0}h2,h4{break-after:avoid}tr{break-inside:avoid}}
        """;

    public static String render(Model.Database db) {
        List<Model.Table> tables = new ArrayList<>(db.tables);
        boolean severalSchemas = tables.stream().map(t -> t.schema).distinct().count() > 1;
        Comparator<Model.Table> order = Comparator.comparing(t -> label(t, severalSchemas), String.CASE_INSENSITIVE_ORDER);
        tables.sort(order);

        StringBuilder h = new StringBuilder("<!DOCTYPE html><html lang=\"" + Messages.language() + "\"><head><meta charset=\"utf-8\"><title>")
            .append(esc(db.title)).append(" - ").append(esc(db.name)).append("</title><style>").append(CSS)
            .append("</style></head><body><button class=\"imprimir\" onclick=\"window.print()\">")
            .append(Messages.get("print_button")).append("</button><div class=\"portada\"><h1>").append(esc(db.title))
            .append("</h1><h2>").append(Messages.get("message.db_production_name")).append(" ").append(esc(db.name)).append("</h2><h3>")
            .append(Messages.get("message.engine")).append(": ").append(esc(db.engine)).append("</h3><p>").append(esc(db.note)).append("</p></div>");

        if (db.includeToc) {
            h.append("<h2>").append(Messages.get("message.toc")).append("</h2><ol class=\"indice\">");
            for (int i = 0; i < tables.size(); i++) {
                h.append("<li><a href=\"#t").append(i).append("\">").append(esc(label(tables.get(i), severalSchemas)))
                    .append("</a></li>");
            }
            h.append("</ol>");
        }
        for (int i = 0; i < tables.size(); i++) {
            table(h, tables.get(i), "t" + i, label(tables.get(i), severalSchemas));
        }
        if (!db.warnings.isEmpty()) {
            h.append("<h2>").append(Messages.get("message.reading_warnings")).append("</h2><ul>");
            db.warnings.forEach(w -> h.append("<li>").append(esc(w)).append("</li>"));
            h.append("</ul>");
        }
        LocalDateTime now = LocalDateTime.now();
        h.append("<h5>").append(Messages.format("generated",
                now.format(DateTimeFormatter.ofPattern(Messages.get("date.format"), Messages.current())),
                now.format(DateTimeFormatter.ofPattern("HH:mm:ss"))))
            .append("</h5></body></html>");
        return h.toString();
    }

    private static void table(StringBuilder h, Model.Table t, String id, String name) {
        h.append("<h2 id=\"").append(id).append("\">").append(t.view ? Messages.get("message.view_table") + ": " : Messages.get("message.table") + ": ").append(esc(name))
            .append("</h2><p><strong>").append(Messages.get("message.description")).append(":</strong> ").append(esc(t.comment)).append("</p>");

        open(h, Messages.get("message.field"), Messages.get("message.type"), Messages.get("message.nullable"), Messages.get("message.key"),
            Messages.get("message.default"), Messages.get("message.extra"), Messages.get("message.description"));
        for (Model.Column c : t.columns) {
            row(h, esc(c.name()), esc(c.type()), Messages.get(c.required() ? "no" : "yes"), key(t, c.name()),
                esc(c.defaultValue()), esc(c.extra()), esc(c.comment()));
        }
        h.append("</table>");

        Set<String> constraintNames = new HashSet<>();
        t.constraints.forEach(c -> constraintNames.add(c.name()));
        List<Model.Index> indexes = t.indexes.stream().filter(i -> !constraintNames.contains(i.name())).toList();

        if (!t.constraints.isEmpty() || !indexes.isEmpty()) {
            h.append("<h4>").append(Messages.get("message.constraints")).append("</h4>");
            open(h, Messages.get("message.name"), Messages.get("message.type"), Messages.get("message.columns"), Messages.get("message.detail"));
            for (Model.Constraint c : t.constraints) {
                String detail = "&mdash;";
                if (c.type().equals("FK")) {
                    detail = "→ " + esc(c.targetTable()) + "(" + list(c.targetColumns()) + ")"
                        + (c.onDelete() == null ? "" : " | ON DELETE " + esc(c.onDelete()))
                        + (c.onUpdate() == null ? "" : " | ON UPDATE " + esc(c.onUpdate()));
                } else if (c.type().equals("CHECK") && c.check() != null) {
                    detail = esc(c.check());
                }
                String css = c.type().equals("UNIQUE") ? "uniq" : c.type().toLowerCase(Locale.ROOT);
                row(h, esc(c.name()), badge(css, c.type()), list(c.columns()), detail);
            }
            for (Model.Index i : indexes) {
                row(h, esc(i.name()), badge("idx", Messages.get("message.index")), list(i.columns()),
                    i.unique() ? Messages.get("message.unique_index") : Messages.get("message.non_unique_index"));
            }
            h.append("</table>");
        }
        rules(h, t, name);
        foreignKeys(h, t);
    }

    private static void rules(StringBuilder h, Model.Table t, String name) {
        Set<String> rules = new LinkedHashSet<>();
        String table = bold(name);
        for (Model.Constraint c : of(t, "PK")) {
            rules.add(Messages.format("rule.pk", bold(join(c.columns())), table));
        }
        for (Model.Constraint c : of(t, "FK")) {
            String cols = join(c.columns());
            String target = bold(c.targetTable());
            rules.add(Messages.format("rule.fk", bold(name + "." + cols),
                bold(c.targetTable() + "(" + join(c.targetColumns()) + ")")));
            rules.add(Messages.format("rule.orphan", bold(cols), table));
            if (c.onDelete() != null) {
                rules.add(Messages.format("rule.on_delete", target, bold(c.onDelete()), table));
            }
            if (c.onUpdate() != null) {
                rules.add(Messages.format("rule.on_update", bold(join(c.targetColumns())), target, bold(c.onUpdate()), table));
            }
        }
        for (Model.Constraint c : of(t, "UNIQUE")) {
            rules.add(Messages.format("rule.unique", bold(join(c.columns())), table));
        }
        for (Model.Constraint c : of(t, "CHECK")) {
            if (c.check() == null) continue;
            String subject = c.columns().isEmpty() ? c.name() : join(c.columns());
            rules.add(Messages.format("rule.check", bold(subject), esc(c.check())));
        }
        for (Model.Constraint c : of(t, "FK")) {
            for (String col : c.columns()) {
                if (required(t, col)) rules.add(Messages.format("rule.not_null", bold(col)));
            }
        }
        if (rules.isEmpty()) return;
        h.append("<h4>").append(Messages.get("message.integrity_rules")).append("</h4><ul class=\"reglas\">");
        rules.forEach(r -> h.append("<li>").append(r).append("</li>"));
        h.append("</ul>");
    }

    private static void foreignKeys(StringBuilder h, Model.Table t) {
        List<Model.Constraint> keys = of(t, "FK");
        if (keys.isEmpty()) return;
        h.append("<h4>").append(Messages.get("message.foreign_keys")).append("</h4>");
        open(h, Messages.get("message.field"), Messages.get("message.referenced_table"),
            Messages.get("message.referenced_field"), Messages.get("message.cardinality"));
        for (Model.Constraint c : keys) {
            // Es 1:1 solo si las columnas de la FK contienen completa una PK o UNIQUE
            boolean unique = t.constraints.stream().anyMatch(k -> (k.type().equals("PK") || k.type().equals("UNIQUE"))
                && !k.columns().isEmpty() && c.columns().containsAll(k.columns()));
            boolean nullable = c.columns().stream().anyMatch(col -> !required(t, col));
            String cardinality = unique ? (nullable ? "1 : 0..1" : "1 : 1") : (nullable ? "1 : 0..N" : "1 : N");
            for (int i = 0; i < c.columns().size(); i++) {
                row(h, esc(c.columns().get(i)), esc(c.targetTable()),
                    i < c.targetColumns().size() ? esc(c.targetColumns().get(i)) : "", cardinality);
            }
        }
        h.append("</table>");
    }

    /** Equivalente a COLUMN_KEY de MySQL: PK, UNI o MUL. */
    private static String key(Model.Table t, String column) {
        if (of(t, "PK").stream().anyMatch(c -> c.columns().contains(column)))
            return "<span class=\"pk\">" + Messages.get("message.column_key_pk") + "</span>";
        if (of(t, "UNIQUE").stream().anyMatch(c -> c.columns().equals(List.of(column)))
            || t.indexes.stream().anyMatch(i -> i.unique() && i.columns().equals(List.of(column))))
            return Messages.get("message.column_key_uni");
        boolean first = t.indexes.stream().anyMatch(i -> !i.columns().isEmpty() && i.columns().get(0).equals(column))
            || t.constraints.stream().anyMatch(c -> !c.type().equals("CHECK") && !c.columns().isEmpty()
                && c.columns().get(0).equals(column));
        return first ? Messages.get("message.column_key_mul") : "";
    }

    static List<Model.Constraint> of(Model.Table t, String type) {
        return t.constraints.stream().filter(c -> c.type().equals(type)).toList();
    }
    static boolean required(Model.Table t, String column) {
        return t.columns.stream().anyMatch(c -> c.name().equals(column) && c.required());
    }
    static String label(Model.Table t, boolean withSchema) {
        return withSchema && t.schema != null ? t.schema + "." + t.name : t.name;
    }
    static void open(StringBuilder h, String... headers) {
        h.append("<table><thead><tr>");
        for (String s : headers) h.append("<th>").append(s).append("</th>");
        h.append("</tr></thead>");
    }
    static void row(StringBuilder h, String... cells) {
        h.append("<tr>");
        for (String s : cells) h.append("<td>").append(s).append("</td>");
        h.append("</tr>");
    }
    static String join(List<String> values) { return String.join(", ", values); }
    private static String badge(String css, String text) {
        return "<span class=\"restriccion-tipo " + css + "\">" + text + "</span>";
    }
    static String bold(String s) { return "<strong>" + esc(s) + "</strong>"; }
    private static String list(List<String> values) { return esc(String.join(", ", values)); }
    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
