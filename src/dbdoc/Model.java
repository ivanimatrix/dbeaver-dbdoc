package dbdoc;

import java.util.ArrayList;
import java.util.List;

/** Modelo independiente del motor y del formato de salida. */
public final class Model {
    public record Column(String name, String type, boolean required, String defaultValue,
                         String extra, String comment) {}
    /** type: PK, UNIQUE, FK, CHECK */
    public record Constraint(String name, String type, List<String> columns, String targetTable,
                             List<String> targetColumns, String onDelete, String onUpdate, String check) {}
    public record Index(String name, boolean unique, List<String> columns) {}

    public static final class Table {
        public String name, schema, comment;
        public boolean view;
        public final List<Column> columns = new ArrayList<>();
        public final List<Constraint> constraints = new ArrayList<>();
        public final List<Index> indexes = new ArrayList<>();
    }

    public static final class Database {
        public String title, name, engine, note;
        public boolean includeToc;
        public String author, organization, version;
        public boolean detailed;
        public byte[] diagram;
        public int diagramWidth, diagramHeight;
        public final List<Table> tables = new ArrayList<>();
        public final List<String> warnings = new ArrayList<>();
    }
}
