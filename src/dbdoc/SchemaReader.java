package dbdoc;

import org.jkiss.dbeaver.DBException;
import org.jkiss.dbeaver.model.DBPScriptObject;
import org.jkiss.dbeaver.model.DBUtils;
import org.jkiss.dbeaver.model.runtime.DBRProgressMonitor;
import org.jkiss.dbeaver.model.struct.*;
import org.jkiss.dbeaver.model.struct.rdb.*;

import java.util.*;

/** Lee los metadatos con la API genérica de DBeaver (sin SQL propio de cada motor). */
final class SchemaReader {
    private final DBRProgressMonitor monitor;
    private final Model.Database db;
    private final Set<DBSObject> visited = new HashSet<>();

    SchemaReader(DBRProgressMonitor monitor, Model.Database db) {
        this.monitor = monitor;
        this.db = db;
    }

    void read(DBSObject object) {
        if (monitor.isCanceled() || object == null || !visited.add(object)) return;
        if (object instanceof DBSTable table) {
            readTable(table);
        } else if (object instanceof DBSObjectContainer container) {
            try {
                container.cacheStructure(monitor, DBSObjectContainer.STRUCT_ALL);
                Collection<? extends DBSObject> children = container.getChildren(monitor);
                if (children == null) return;
                for (DBSObject child : children) {
                    if (DBUtils.isSystemObject(child) || DBUtils.isHiddenObject(child)) continue;
                    read(child);
                }
            } catch (DBException | RuntimeException e) {
                warn(object, e);
            }
        }
    }

    private void readTable(DBSTable source) {
        if (source instanceof DBSSequence) return;
        monitor.subTask(Messages.get("message.reading") + " " + source.getName());
        Model.Table t = new Model.Table();
        t.name = source.getName();
        DBSObject parent = source.getParentObject();
        t.schema = parent == null ? null : parent.getName();
        t.comment = source.getDescription();
        t.view = source.isView();

        // Cada sección se lee por separado: si un motor falla en una, se conserva el resto.
        try {
            List<? extends DBSEntityAttribute> attributes = source.getAttributes(monitor);
            if (attributes != null) {
                attributes.stream()
                    .filter(a -> !DBUtils.isHiddenObject(a))
                    .sorted(Comparator.comparingInt(DBSEntityAttribute::getOrdinalPosition))
                    .forEach(a -> t.columns.add(new Model.Column(a.getName(), a.getFullTypeName(),
                        a.isRequired(), a.getDefaultValue(), extra(a), a.getDescription())));
            }
        } catch (DBException | RuntimeException e) {
            warn(source, e);
        }
        Set<String> added = new HashSet<>();
        try {
            addConstraints(t, source.getConstraints(monitor), added);
        } catch (DBException | RuntimeException e) {
            warn(source, e);
        }
        // SQL Server, DB2, MySQL... entregan las restricciones CHECK en una lista aparte
        try {
            Object checks = source.getClass().getMethod("getCheckConstraints", DBRProgressMonitor.class)
                .invoke(source, monitor);
            if (checks instanceof Collection<?> list) {
                addConstraints(t, list.stream().filter(DBSEntityConstraint.class::isInstance)
                    .map(DBSEntityConstraint.class::cast).toList(), added);
            }
        } catch (NoSuchMethodException e) {
            // este motor no tiene lista aparte
        } catch (ReflectiveOperationException | DBException | RuntimeException e) {
            warn(source, e);
        }
        try {
            Collection<? extends DBSEntityAssociation> associations = source.getAssociations(monitor);
            if (associations != null) {
                for (DBSEntityAssociation a : associations) {
                    DBSEntity target = a.getAssociatedEntity();
                    if (target == null) continue;
                    DBSObject targetParent = target.getParentObject();
                    String targetName = targetParent == null || Objects.equals(targetParent, parent)
                        ? target.getName() : targetParent.getName() + "." + target.getName();
                    String onDelete = null, onUpdate = null;
                    if (a instanceof DBSTableForeignKey fk) {
                        onDelete = rule(fk.getDeleteRule());
                        onUpdate = rule(fk.getUpdateRule());
                    }
                    t.constraints.add(new Model.Constraint(a.getName(), "FK", columns(a), targetName,
                        columns(a.getReferencedConstraint()), onDelete, onUpdate, null));
                }
            }
        } catch (DBException | RuntimeException e) {
            warn(source, e);
        }
        if (!t.view) {
            try {
                Collection<? extends DBSTableIndex> indexes = source.getIndexes(monitor);
                if (indexes != null) {
                    for (DBSTableIndex i : indexes) {
                        t.indexes.add(new Model.Index(i.getName(), i.isUnique(),
                            names(i.getAttributeReferences(monitor))));
                    }
                }
            } catch (DBException | RuntimeException e) {
                warn(source, e);
            }
        }
        db.tables.add(t);
    }

    private static String rule(DBSForeignKeyModifyRule rule) {
        if (rule == null) return null;
        String clause = rule.getClause();
        return clause == null || clause.isBlank() || clause.equalsIgnoreCase("NO ACTION") ? null : clause;
    }

    /** MySQL entrega "Extra" (auto_increment, on update...); en otros motores solo se sabe si es autogenerado. */
    private static String extra(DBSEntityAttribute attribute) {
        String value = property(attribute, "getExtraInfo");
        if (value != null) return value;
        return attribute.isAutoGenerated() ? Messages.get("message.auto_generated") : "";
    }

    private void addConstraints(Model.Table t, Collection<? extends DBSEntityConstraint> constraints,
                                Set<String> added) throws DBException {
        if (constraints == null) return;
        for (DBSEntityConstraint c : constraints) {
            DBSEntityConstraintType type = c.getConstraintType();
            String kind = type == DBSEntityConstraintType.PRIMARY_KEY ? "PK"
                : type == DBSEntityConstraintType.UNIQUE_KEY ? "UNIQUE"
                : type == DBSEntityConstraintType.CHECK ? "CHECK" : null;
            if (kind == null || !added.add(kind + ":" + c.getName())) continue;
            String check = kind.equals("CHECK") ? checkClause(c) : null;
            // Oracle declara cada NOT NULL como un CHECK: ya se ve en la columna "Nulo"
            if (check != null && check.matches("(?i)\\s*\"?[\\w$#]+\"?\\s+IS\\s+NOT\\s+NULL\\s*")) continue;
            t.constraints.add(new Model.Constraint(c.getName(), kind, columns(c), null,
                List.of(), null, null, check));
        }
    }

    private String checkClause(DBSEntityConstraint constraint) {
        if (constraint instanceof DBSTableCheckConstraint check) return check.getCheckConstraintDefinition();
        String clause = property(constraint, "getCheckClause");           // MySQL, MariaDB
        if (clause == null) clause = property(constraint, "getSearchCondition"); // Oracle
        if (clause == null && constraint instanceof DBPScriptObject script) {    // PostgreSQL y derivados
            try {
                String definition = script.getObjectDefinitionText(monitor, new HashMap<>());
                if (definition != null && definition.strip().startsWith("CHECK")) {
                    clause = definition.strip().substring(5).strip();
                }
            } catch (DBException | RuntimeException e) {
                warn(constraint, e);
            }
        }
        return clause;
    }

    /** Propiedades propias de un motor, sin depender de su plugin. */
    private static String property(Object object, String getter) {
        try {
            return object.getClass().getMethod(getter).invoke(object) instanceof String s ? s : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private List<String> columns(DBSEntityConstraint constraint) throws DBException {
        return constraint instanceof DBSEntityReferrer referrer
            ? names(referrer.getAttributeReferences(monitor)) : List.of();
    }

    private static List<String> names(List<? extends DBSEntityAttributeRef> refs) {
        List<String> result = new ArrayList<>();
        if (refs != null) {
            for (DBSEntityAttributeRef ref : refs) {
                if (ref.getAttribute() != null) result.add(ref.getAttribute().getName());
            }
        }
        return result;
    }

    private void warn(DBSObject object, Exception e) {
        db.warnings.add(object.getName() + ": " + e.getMessage());
    }
}
