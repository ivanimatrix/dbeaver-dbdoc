package dbdoc;

import org.eclipse.core.runtime.Platform;

import java.util.List;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

/** Mensajes en el idioma de DBeaver; si no está traducido, en inglés. */
public final class Messages {
    private static final Locale LOCALE = locale();
    /** Idiomas traducidos, con su nombre tal como se muestra en el diálogo. */
    static final String[][] LANGUAGES = {{"es", "Español"}, {"en", "English"}, {"pt", "Português"},
        {"fr", "Français"}, {"de", "Deutsch"}, {"it", "Italiano"}, {"zh", "中文"}};
    /** Idioma del documento que se está generando en este hilo; si no hay, el de DBeaver. */
    private static final ThreadLocal<Locale> DOCUMENT = new ThreadLocal<>();

    private Messages() {}

    private static Locale locale() {
        try {
            String nl = Platform.getNL();
            if (nl != null) return Locale.forLanguageTag(nl.replace('_', '-'));
        } catch (RuntimeException | LinkageError e) {
            // Fuera de Eclipse (pruebas) se usa el idioma de Java
        }
        return Locale.getDefault();
    }

    static Locale current() { return DOCUMENT.get() != null ? DOCUMENT.get() : LOCALE; }

    static String language() { return current().getLanguage(); }

    /** Idioma que corresponde a "Automático": el de DBeaver, o inglés si no está traducido. */
    static String automaticLanguage() {
        for (String[] l : LANGUAGES) {
            if (l[0].equals(LOCALE.getLanguage())) return l[0];
        }
        return "en";
    }

    /** Ejecuta la acción con los textos en el idioma indicado. */
    static <T> T in(String language, java.util.function.Supplier<T> action) {
        DOCUMENT.set(Locale.forLanguageTag(language));
        try {
            return action.get();
        } finally {
            DOCUMENT.remove();
        }
    }

    public static String get(String key) {
        try {
            return ResourceBundle.getBundle("dbdoc.messages.messages", current(), new UTF8Control()).getString(key);
        } catch (MissingResourceException e) {
            return key;
        }
    }

    /** Sustituye {0}, {1}... por los argumentos. */
    public static String format(String key, Object... args) {
        return java.util.regex.Pattern.compile("\\{(\\d)}").matcher(get(key)).replaceAll(m ->
            java.util.regex.Matcher.quoteReplacement(String.valueOf(args[Integer.parseInt(m.group(1))])));
    }

    /** Lista separada por | (encabezados de tabla). */
    static String[] list(String key) { return get(key).split("\\|"); }
}
