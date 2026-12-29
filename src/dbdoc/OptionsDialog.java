package dbdoc;

import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.*;

final class OptionsDialog extends Dialog {
    String title;
    String author = System.getProperty("user.name", ""), organization = "", version = "1.0";
    private final boolean mer;
    String language = Messages.automaticLanguage();
    private Combo languageCombo, formatCombo;
    private Button detailedButton, diagramButton;
    boolean html = true, word, detailed, diagram;
    private Text authorText, organizationText, versionText;
    String database, engine, note;
    boolean toc;
    private Text titleText, databaseText, engineText, noteText;
    private Button tocButton;

    OptionsDialog(Shell shell, String database, String engine, boolean mer) {
        super(shell);
        this.mer = mer;
        this.title = defaultTitle(language);
        this.note = defaultNote(language);
        this.database = database;
        this.engine = engine;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(Messages.get("dialog.title"));
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite) super.createDialogArea(parent);
        Composite form = new Composite(area, SWT.NONE);
        form.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        form.setLayout(new GridLayout(2, false));
        new Label(form, SWT.NONE).setText(Messages.get("dialog.language"));
        languageCombo = new Combo(form, SWT.DROP_DOWN | SWT.READ_ONLY);
        String automatic = Messages.automaticLanguage();
        for (String[] l : Messages.LANGUAGES) {
            if (l[0].equals(automatic)) languageCombo.add(Messages.format("dialog.language.auto", l[1]), 0);
        }
        for (String[] l : Messages.LANGUAGES) languageCombo.add(l[1]);
        languageCombo.select(0);
        languageCombo.addListener(SWT.Selection, e -> changeLanguage());
        new Label(form, SWT.NONE).setText(Messages.get("dialog.format"));
        formatCombo = new Combo(form, SWT.DROP_DOWN | SWT.READ_ONLY);
        formatCombo.setItems("HTML", "Word (.docx)", "HTML + Word (.docx)");
        formatCombo.select(0);
        if (mer) {
            new Label(form, SWT.NONE);
            detailedButton = new Button(form, SWT.CHECK);
            detailedButton.setText(Messages.get("dialog.detailed"));
            new Label(form, SWT.NONE);
            diagramButton = new Button(form, SWT.CHECK);
            diagramButton.setText(Messages.get("dialog.diagram"));
            diagramButton.setSelection(true);
        }
        titleText = field(form, Messages.get("dialog.label"), title, SWT.SINGLE, 20);
        databaseText = field(form, Messages.get("dialog.database"), database, SWT.SINGLE, 20);
        engineText = field(form, Messages.get("dialog.engine"), engine, SWT.SINGLE, 20);
        if (mer) {
            organizationText = field(form, Messages.get("dialog.organization"), organization, SWT.SINGLE, 20);
            authorText = field(form, Messages.get("dialog.author"), author, SWT.SINGLE, 20);
            versionText = field(form, Messages.get("dialog.version"), version, SWT.SINGLE, 20);
        }
        noteText = field(form, Messages.get("dialog.note"), note, SWT.MULTI | SWT.WRAP | SWT.V_SCROLL, 90);
        if (!mer) {
        new Label(form, SWT.NONE);
        tocButton = new Button(form, SWT.CHECK);
        tocButton.setText(Messages.get("dialog.toc"));
        }
        return area;
    }

    private String defaultTitle(String code) {
        return Messages.in(code, () -> Messages.get(mer ? "mer.title" : "dialog.title.default"));
    }

    private String defaultNote(String code) {
        return mer ? "" : Messages.in(code, () -> Messages.get("dialog.note.default"));
    }

    /** Traduce el encabezado y la nota solo si el usuario no los ha modificado. */
    private void changeLanguage() {
        int index = languageCombo.getSelectionIndex();
        String selected = index == 0 ? Messages.automaticLanguage() : Messages.LANGUAGES[index - 1][0];
        if (titleText.getText().equals(defaultTitle(language))) titleText.setText(defaultTitle(selected));
        // El control de texto puede devolver saltos de línea distintos según el sistema
        if (noteText.getText().equals(defaultNote(language))) noteText.setText(defaultNote(selected));
        language = selected;
    }

    private static Text field(Composite form, String label, String value, int style, int height) {
        new Label(form, SWT.NONE).setText(label);
        Text text = new Text(form, SWT.BORDER | style);
        GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
        data.widthHint = 420;
        data.heightHint = height;
        text.setLayoutData(data);
        text.setText(value);
        return text;
    }

    @Override
    protected void okPressed() {
        html = formatCombo.getSelectionIndex() != 1;
        word = formatCombo.getSelectionIndex() != 0;
        detailed = detailedButton != null && detailedButton.getSelection();
        diagram = diagramButton != null && diagramButton.getSelection();
        title = titleText.getText();
        database = databaseText.getText();
        engine = engineText.getText();
        note = noteText.getText();
        toc = tocButton != null && tocButton.getSelection();
        if (mer) {
            organization = organizationText.getText();
            author = authorText.getText();
            version = versionText.getText();
        }
        super.okPressed();
    }
}
