package dbdoc;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

import static dbdoc.HtmlRenderer.*;

/** Documento formal del Modelo Entidad-Relación (sin diagrama). */
public final class MerRenderer {
    private static final String EXTRA_CSS = """
        h3{color:#0d47a1;margin-top:28px;break-after:avoid}
        h2{border-bottom:1px solid #90a4c8;padding-bottom:4px}
        .portada{min-height:60vh;display:flex;flex-direction:column;justify-content:center}
        p,li{line-height:1.6;font-size:13px}
        .firma td{height:48px}
        @media print{.portada{min-height:85vh;break-after:page}.salto{break-before:page}}
        """;

    /** Relación binaria deducida de una clave foránea. */
    private record Relation(String code, Model.Table child, String childName, Model.Constraint fk,
                            boolean optional, boolean one, boolean identifying) {}

    public static String render(Model.Database db) {
        List<Model.Table> all = new ArrayList<>(db.tables);
        boolean schemas = all.stream().map(t -> t.schema).distinct().count() > 1;
        all.sort(Comparator.comparing(t -> label(t, schemas), String.CASE_INSENSITIVE_ORDER));
        List<Model.Table> entities = all.stream().filter(t -> !t.view).toList();
        List<Model.Table> views = all.stream().filter(t -> t.view).toList();

        List<Relation> relations = new ArrayList<>();
        for (Model.Table t : entities) {
            for (Model.Constraint fk : of(t, "FK")) {
                boolean optional = fk.columns().stream().anyMatch(c -> !required(t, c));
                boolean one = t.constraints.stream().anyMatch(k -> (k.type().equals("PK") || k.type().equals("UNIQUE"))
                        && !k.columns().isEmpty() && fk.columns().containsAll(k.columns()))
                    || t.indexes.stream().anyMatch(i -> i.unique() && !i.columns().isEmpty()
                        && fk.columns().containsAll(i.columns()));
                boolean identifying = !fk.columns().isEmpty() && primaryKey(t).containsAll(fk.columns());
                relations.add(new Relation(String.format("R-%02d", relations.size() + 1), t, label(t, schemas),
                    fk, optional, one, identifying));
            }
        }

        if (!db.detailed) return narrative(db, entities, relations, schemas);

        StringBuilder h = new StringBuilder("<!DOCTYPE html><html lang=\"" + Messages.language()
            + "\"><head><meta charset=\"utf-8\"><title>").append(esc(db.title)).append(" - ").append(esc(db.name))
            .append("</title><style>").append(CSS).append(EXTRA_CSS).append("</style></head><body>")
            .append("<button class=\"imprimir\" onclick=\"window.print()\">").append(Messages.get("print_button"))
            .append("</button>");

        String date = LocalDate.now().format(DateTimeFormatter.ofPattern(Messages.get("date.format"), Messages.current()));
        h.append("<div class=\"portada\"><h1>").append(esc(db.title)).append("</h1><h2>").append(esc(db.name))
            .append("</h2><h3>").append(esc(db.organization)).append("</h3><p>").append(Messages.get("message.engine"))
            .append(": ").append(esc(db.engine)).append("<br>").append(Messages.get("dialog.version")).append(": ")
            .append(esc(db.version)).append("<br>").append(date).append("</p><p>").append(esc(db.note))
            .append("</p></div>");

        h.append("<h2>").append(Messages.get("mer.control")).append("</h2>");
        open(h, Messages.list("mer.control.cols"));
        row(h, esc(db.version), date, esc(db.author), Messages.get("mer.control.first"));
        h.append("</table>");

        String[] sections = Messages.list("mer.sections");
        h.append("<h2>").append(Messages.get("message.toc")).append("</h2><ol class=\"indice\">");
        for (int i = 0; i < sections.length; i++) {
            h.append("<li><a href=\"#s").append(i + 1).append("\">").append(sections[i]).append("</a></li>");
        }
        h.append("</ol>");

        // 1. Introducción
        section(h, 1, sections, true);
        paragraph(h, Messages.format("mer.intro", bold(db.name), bold(db.engine)));
        paragraph(h, Messages.format("mer.scope", entities.size(), relations.size(), views.size()));
        paragraph(h, Messages.get("mer.limits"));

        // 2. Convenciones
        section(h, 2, sections, false);
        h.append("<ul>");
        for (String item : Messages.list("mer.conventions")) h.append("<li>").append(item).append("</li>");
        h.append("</ul>");

        // 3. Catálogo de entidades
        section(h, 3, sections, false);
        open(h, Messages.list("mer.entity.cols"));
        for (int i = 0; i < entities.size(); i++) {
            Model.Table t = entities.get(i);
            row(h, code(i), "<a href=\"#e" + i + "\">" + esc(label(t, schemas)) + "</a>", kind(t),
                describe(t.comment));
        }
        h.append("</table>");

        // 4. Detalle de entidades
        section(h, 4, sections, true);
        for (int i = 0; i < entities.size(); i++) {
            Model.Table t = entities.get(i);
            String name = label(t, schemas);
            h.append("<h3 id=\"e").append(i).append("\">").append(code(i)).append(" · ").append(esc(name))
                .append("</h3><p>").append(describe(t.comment)).append("</p><p><strong>")
                .append(Messages.get("mer.type")).append(":</strong> ").append(kind(t)).append("<br><strong>")
                .append(Messages.get("mer.identifier")).append(":</strong> ")
                .append(primaryKey(t).isEmpty() ? Messages.get("mer.none") : esc(join(primaryKey(t)))).append("</p>");
            open(h, Messages.list("mer.attribute.cols"));
            for (Model.Column c : t.columns) {
                List<String> roles = new ArrayList<>();
                if (primaryKey(t).contains(c.name())) roles.add("PK");
                if (of(t, "FK").stream().anyMatch(k -> k.columns().contains(c.name()))) roles.add("FK");
                if (of(t, "UNIQUE").stream().anyMatch(k -> k.columns().contains(c.name()))) roles.add("UK");
                row(h, esc(c.name()), esc(c.type()), join(roles), Messages.get(c.required() ? "yes" : "no"),
                    describe(c.comment()));
            }
            h.append("</table>");
            List<String> own = relations.stream()
                .filter(r -> r.child() == t || r.fk().targetTable().equals(name))
                .map(Relation::code).toList();
            paragraph(h, "<strong>" + Messages.get("mer.relations") + ":</strong> "
                + (own.isEmpty() ? Messages.get("mer.none") : join(own)));
        }

        // 5. Relaciones
        section(h, 5, sections, true);
        if (relations.isEmpty()) paragraph(h, Messages.get("mer.none"));
        for (Relation r : relations) {
            String parent = bold(r.fk().targetTable()), child = bold(r.childName());
            h.append("<h3>").append(r.code()).append(" · ").append(esc(r.fk().targetTable())).append(" — ")
                .append(esc(r.childName())).append("</h3>");
            paragraph(h, Messages.format(r.one() ? "mer.parent_one" : "mer.parent_many", parent, child) + " "
                + Messages.format(r.optional() ? "mer.child_optional" : "mer.child_required", child, parent));
            open(h, Messages.list("mer.relation.cols"));
            row(h, r.one() ? "1:1" : "1:N", r.optional() ? "(0,1)" : "(1,1)", r.one() ? "(0,1)" : "(0,N)",
                Messages.get(r.identifying() ? "mer.identifying" : "mer.non_identifying"),
                esc(join(r.fk().columns()) + " → " + join(r.fk().targetColumns())),
                "ON DELETE " + esc(r.fk().onDelete() == null ? "NO ACTION" : r.fk().onDelete())
                    + "<br>ON UPDATE " + esc(r.fk().onUpdate() == null ? "NO ACTION" : r.fk().onUpdate()));
            h.append("</table>");
        }

        // 6. Relaciones muchos a muchos
        section(h, 6, sections, false);
        List<Model.Table> associative = entities.stream().filter(MerRenderer::associative).toList();
        if (associative.isEmpty()) paragraph(h, Messages.get("mer.none"));
        for (Model.Table t : associative) {
            paragraph(h, Messages.format("mer.many_to_many", bold(label(t, schemas)),
                bold(join(of(t, "FK").stream().map(Model.Constraint::targetTable).toList()))));
        }

        // 7. Reglas de unicidad y validación
        section(h, 7, sections, false);
        List<String> rules = new ArrayList<>();
        for (Model.Table t : entities) {
            String table = bold(label(t, schemas));
            for (Model.Constraint c : of(t, "UNIQUE")) {
                rules.add(Messages.format("rule.unique", bold(join(c.columns())), table));
            }
            for (Model.Constraint c : of(t, "CHECK")) {
                if (c.check() == null) continue;
                String subject = label(t, schemas) + (c.columns().isEmpty() ? "" : "." + join(c.columns()));
                rules.add(Messages.format("rule.check", bold(subject), esc(c.check())));
            }
        }
        if (rules.isEmpty()) paragraph(h, Messages.get("mer.none"));
        else {
            h.append("<ul>");
            rules.forEach(r -> h.append("<li>").append(r).append("</li>"));
            h.append("</ul>");
        }

        // 8. Vistas
        section(h, 8, sections, false);
        if (views.isEmpty()) paragraph(h, Messages.get("mer.none"));
        else {
            open(h, Messages.list("mer.view.cols"));
            views.forEach(v -> row(h, esc(label(v, schemas)), describe(v.comment)));
            h.append("</table>");
        }

        // 9. Observaciones
        section(h, 9, sections, false);
        open(h, Messages.list("mer.note.cols"));
        row(h, Messages.get("mer.without_pk"), names(entities.stream().filter(t -> primaryKey(t).isEmpty()), schemas));
        row(h, Messages.get("mer.isolated"), names(entities.stream().filter(t -> relations.stream()
            .noneMatch(r -> r.child() == t || r.fk().targetTable().equals(label(t, schemas)))), schemas));
        row(h, Messages.get("mer.without_description"),
            names(entities.stream().filter(t -> t.comment == null || t.comment.isBlank()), schemas));
        h.append("</table>");
        if (!db.warnings.isEmpty()) {
            paragraph(h, "<strong>" + Messages.get("message.reading_warnings") + "</strong>");
            db.warnings.forEach(w -> paragraph(h, esc(w)));
        }

        // Modelo gráfico
        graphic(h, db);

        // 10. Aprobación
        section(h, 10, sections, false);
        h.append("<div class=\"firma\">");
        open(h, Messages.list("mer.approval.cols"));
        for (String role : Messages.list("mer.approval.roles")) row(h, role, "", "", "");
        h.append("</table></div></body></html>");
        return h.toString();
    }

    /** Formato narrativo: descripción, entidades, relaciones, consideraciones y modelo gráfico. */
    private static String narrative(Model.Database db, List<Model.Table> entities, List<Relation> relations,
                                    boolean schemas) {
        StringBuilder h = new StringBuilder("<!DOCTYPE html><html lang=\"" + Messages.language()
            + "\"><head><meta charset=\"utf-8\"><title>").append(esc(db.title)).append("</title><style>")
            .append(CSS).append(EXTRA_CSS).append("p{text-align:justify;font-size:14px}</style></head><body>")
            .append("<button class=\"imprimir\" onclick=\"window.print()\">")
            .append(Messages.get("print_button")).append("</button><h1>").append(esc(db.title)).append("</h1>");
        String signature = join(java.util.stream.Stream.of(db.name, db.organization, db.author, db.version)
            .filter(s -> s != null && !s.isBlank()).toList());
        paragraph(h, esc(signature));
        if (db.note != null && !db.note.isBlank()) paragraph(h, esc(db.note));

        h.append("<h2>").append(Messages.get("mer.overview")).append("</h2>");
        paragraph(h, Messages.format("mer.intro", bold(db.name), bold(db.engine)));
        paragraph(h, Messages.format("mer.manages",
            bold(join(entities.stream().map(t -> label(t, schemas)).toList())), relations.size()));

        for (Model.Table t : entities) {
            String name = label(t, schemas);
            h.append("<h2>").append(Messages.format(associative(t) ? "mer.junction_title" : "mer.entity_title",
                esc(name))).append("</h2>");
            StringBuilder text = new StringBuilder(t.comment == null || t.comment.isBlank()
                ? Messages.format("mer.represents", bold(name)) : esc(t.comment.strip()));
            if (!text.toString().matches("(?s).*[.。!?]$")) text.append('.');
            List<String> attributes = t.columns.stream().map(c -> esc(c.name())
                + (c.comment() == null || c.comment().isBlank() ? "" : " (" + esc(c.comment().strip()) + ")")).toList();
            text.append(' ').append(Messages.format("mer.stores", join(attributes)));
            List<String> pk = primaryKey(t);
            text.append(' ').append(pk.isEmpty() ? Messages.get("mer.no_key")
                : Messages.format("mer.key", bold(join(pk))));
            for (Model.Constraint fk : of(t, "FK")) {
                text.append(' ').append(Messages.format("mer.foreign", bold(join(fk.columns())),
                    bold(fk.targetTable())));
            }
            paragraph(h, text.toString());
        }

        h.append("<h2>").append(Messages.get("mer.model_relations")).append("</h2>");
        if (relations.isEmpty()) paragraph(h, Messages.get("mer.no_relations"));
        for (Relation r : relations) {
            String parent = bold(r.fk().targetTable()), child = bold(r.childName());
            paragraph(h, Messages.format(r.one() ? "mer.parent_one" : "mer.parent_many", parent, child) + " "
                + Messages.format(r.optional() ? "mer.child_optional" : "mer.child_required", child, parent));
        }
        for (Model.Table t : entities.stream().filter(MerRenderer::associative).toList()) {
            paragraph(h, Messages.format("mer.many_to_many", bold(label(t, schemas)),
                bold(join(of(t, "FK").stream().map(Model.Constraint::targetTable).toList()))));
        }

        // Solo se afirma lo que se puede comprobar en el esquema (no la forma normal)
        h.append("<h2>").append(Messages.get("mer.design")).append("</h2>");
        List<String> withoutKey = entities.stream().filter(t -> primaryKey(t).isEmpty())
            .map(t -> label(t, schemas)).toList();
        paragraph(h, withoutKey.isEmpty() ? Messages.get("mer.all_keys")
            : Messages.get("mer.without_pk") + ": " + bold(join(withoutKey)) + ".");
        if (!relations.isEmpty()) paragraph(h, Messages.get("mer.integrity"));
        paragraph(h, Messages.get("mer.limits"));
        db.warnings.forEach(w -> paragraph(h, esc(w)));

        graphic(h, db);
        return h.append("</body></html>").toString();
    }

    private static void graphic(StringBuilder h, Model.Database db) {
        if (db.diagram == null) return;
        h.append("<h2 class=\"salto\">").append(Messages.get("mer.graphic")).append("</h2><img style=\"max-width:100%;")
            .append("height:auto\" alt=\"MER\" width=\"").append(db.diagramWidth).append("\" height=\"")
            .append(db.diagramHeight).append("\" src=\"data:image/png;base64,")
            .append(Base64.getEncoder().encodeToString(db.diagram)).append("\">");
    }

    private static List<String> primaryKey(Model.Table t) {
        return of(t, "PK").stream().flatMap(c -> c.columns().stream()).toList();
    }

    /** La PK está formada por las claves foráneas hacia al menos dos relaciones. */
    private static boolean associative(Model.Table t) {
        List<String> pk = primaryKey(t);
        List<Model.Constraint> inKey = of(t, "FK").stream().filter(f -> pk.containsAll(f.columns())).toList();
        if (inKey.size() >= 2 && inKey.stream().flatMap(f -> f.columns().stream()).toList().containsAll(pk)) return true;
        List<String> foreign = of(t, "FK").stream().flatMap(f -> f.columns().stream()).toList();
        return of(t, "FK").size() >= 2 && pk.size() == 1
            && t.columns.stream().allMatch(c -> foreign.contains(c.name()) || pk.contains(c.name()));
    }

    private static String kind(Model.Table t) {
        if (associative(t)) return Messages.get("mer.associative");
        boolean weak = of(t, "FK").stream().flatMap(f -> f.columns().stream()).anyMatch(primaryKey(t)::contains);
        return Messages.get(weak ? "mer.weak" : "mer.strong");
    }

    private static String code(int i) { return String.format("E-%02d", i + 1); }
    private static String describe(String s) {
        return s == null || s.isBlank() ? Messages.get("mer.no_description") : esc(s);
    }
    private static String names(java.util.stream.Stream<Model.Table> tables, boolean schemas) {
        String result = join(tables.map(t -> label(t, schemas)).toList());
        return result.isEmpty() ? Messages.get("mer.none") : esc(result);
    }
    private static void section(StringBuilder h, int n, String[] titles, boolean newPage) {
        h.append("<h2 id=\"s").append(n).append('"').append(newPage ? " class=\"salto\"" : "").append('>')
            .append(n).append(". ").append(titles[n - 1]).append("</h2>");
    }
    private static void paragraph(StringBuilder h, String html) { h.append("<p>").append(html).append("</p>"); }
}
