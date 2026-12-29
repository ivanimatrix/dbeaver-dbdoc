package dbdoc;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.runtime.*;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.*;
import org.eclipse.ui.handlers.HandlerUtil;
import org.jkiss.dbeaver.model.DBPDataSource;
import org.jkiss.dbeaver.model.navigator.DBNDataSource;
import org.jkiss.dbeaver.model.navigator.DBNDatabaseNode;
import org.jkiss.dbeaver.model.runtime.DefaultProgressMonitor;
import org.jkiss.dbeaver.model.struct.DBSObject;

import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

public class GenerateHandler extends AbstractHandler {
    /** true en la variante que genera el Documento MER. */
    protected boolean isMer() { return false; }

    @Override
    public Object execute(ExecutionEvent event) {
        Shell shell = HandlerUtil.getActiveShell(event);
        if (!(HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection)) return null;

        List<DBNDatabaseNode> nodes = new ArrayList<>();
        for (Object o : selection.toList()) {
            if (o instanceof DBNDatabaseNode node) nodes.add(node);
        }
        if (nodes.isEmpty()) return null;
        DBPDataSource dataSource = nodes.getFirst() instanceof DBNDataSource ds
            ? ds.getDataSourceContainer().getDataSource() : nodes.getFirst().getDataSource();
        if (dataSource == null) {
            MessageDialog.openInformation(shell, Messages.get("message.documentation"),
                Messages.get("message.connect_first"));
            return null;
        }

        String title = nodes.size() == 1 ? nodes.getFirst().getNodeDisplayName()
            : dataSource.getContainer().getName();
        OptionsDialog options = new OptionsDialog(shell, title, dataSource.getContainer().getDriver().getName(), isMer());
        if (options.open() != Window.OK) return null;

        FileDialog dialog = new FileDialog(shell, SWT.SAVE);
        String extension = options.html ? ".html" : ".docx";
        dialog.setFilterExtensions(new String[] {"*" + extension});
        dialog.setFileName(Messages.in(options.language, () -> Messages.get(isMer() ? "file.mer" : "file.dictionary")) + "-" + title.replaceAll("[^\\p{L}\\p{N}_-]+", "_") + extension);
        dialog.setOverwrite(true);
        // Carpeta personal: C:\\Users\\nombre, /home/nombre o /Users/nombre según el sistema
        dialog.setFilterPath(System.getProperty("user.home"));
        String path = dialog.open();
        if (path == null) return null;

        Display display = shell.getDisplay();
        Job job = new Job(Messages.get("job.name")) {
            @Override
            protected IStatus run(IProgressMonitor progress) {
                Model.Database db = new Model.Database();
                db.title = options.title;
                db.name = options.database;
                db.engine = options.engine;
                db.note = options.note;
                db.includeToc = options.toc;
                db.detailed = options.detailed;
                db.author = options.author;
                db.organization = options.organization;
                db.version = options.version;
                SchemaReader reader = new SchemaReader(new DefaultProgressMonitor(progress), db);
                for (DBNDatabaseNode node : nodes) {
                    DBSObject object = node instanceof DBNDataSource ? dataSource
                        : node.getObject() instanceof DBSObject o ? o : null;
                    Messages.in(options.language, () -> {
                        reader.read(object);
                        return null;
                    });
                }
                if (progress.isCanceled()) return Status.CANCEL_STATUS;
                if (db.tables.isEmpty()) {
                    String detail = db.warnings.isEmpty() ? "" : "\n\n" + db.warnings.getFirst();
                    display.asyncExec(() -> MessageDialog.openInformation(null, Messages.get("message.documentation"),
                        Messages.format("message.no_tables", detail)));
                    return Status.OK_STATUS;
                }
                if (isMer() && options.diagram) display.syncExec(() -> Diagram.draw(display, db));
                String base = path.replaceFirst("(?i)\\.(html|docx)$", "");
                String main = base + (options.html ? ".html" : ".docx");
                try {
                    String html = Messages.in(options.language,
                        () -> isMer() ? MerRenderer.render(db) : HtmlRenderer.render(db));
                    if (options.html) Files.writeString(java.nio.file.Path.of(base + ".html"), html);
                    if (options.word) {
                        Files.write(java.nio.file.Path.of(base + ".docx"), DocxWriter.convert(html, !isMer()));
                    }
                } catch (IOException e) {
                    return Status.error(Messages.get("message.save_error") + " " + main, e);
                }
                display.asyncExec(() -> showResult(main, db.warnings.size()));
                return Status.OK_STATUS;
            }
        };
        job.setUser(true);
        job.schedule();
        return null;
    }

    private static void showResult(String path, int warnings) {
        String message = Messages.get("message.generated") + "\n" + path
            + (warnings == 0 ? "" : "\n\n" + Messages.format("message.warnings", warnings))
            + "\n\n" + Messages.get("message.pdf_hint");
        int choice = new MessageDialog(null, Messages.get("message.documentation"), null, message,
            MessageDialog.INFORMATION, 0, Messages.get("message.view"), Messages.get("open_folder"), Messages.get("close")).open();
        if (choice == 0) Program.launch(path);
        if (choice == 1) Program.launch(new java.io.File(path).getAbsoluteFile().getParent());
    }
}
