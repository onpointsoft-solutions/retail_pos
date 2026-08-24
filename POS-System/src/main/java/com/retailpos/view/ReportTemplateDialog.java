package com.retailpos.view;

import com.retailpos.model.AppSettings;
import com.retailpos.model.ReportTemplate;
import com.retailpos.repository.SettingsRepository;
import com.retailpos.service.ReportTemplateManager;
import com.retailpos.ui.RetailThemeManager;
import com.retailpos.util.AppPaths;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.util.List;

/**
 * Template picker + live-preview customizer dialog.
 *
 * Layout (left → right):
 *   [Template List panel]  |  [Editor panel]  |  [Live Preview panel]
 *
 * The caller retrieves the chosen template via {@link #getSelectedTemplate()}.
 * Returns {@code null} if the user cancelled.
 */
public class ReportTemplateDialog extends JDialog {

    private final ReportTemplateManager mgr = ReportTemplateManager.getInstance();
    private AppSettings appSettings;

    // State
    private ReportTemplate workingCopy;   // currently being edited (may be null for built-ins)
    private ReportTemplate confirmed;     // the template the user confirmed for export

    // ── List panel ────────────────────────────────────────────────────────────
    private DefaultListModel<ReportTemplate> listModel;
    private JList<ReportTemplate> templateList;

    // ── Editor fields ─────────────────────────────────────────────────────────
    private JTextField  nameField;
    private JTextField  companyField;
    private JTextField  taglineField;
    private JTextField  footerField;
    private JTextField  watermarkField;
    private JLabel      headerBgSwatch, headerFgSwatch, accentSwatch,
                        titleFgSwatch,  totalsRowBgSwatch, totalsRowFgSwatch;
    private JSpinner    titleSizeSpinner, headerSizeSpinner, bodySizeSpinner;
    private JCheckBox   landscapeCb, showLogoCb, showDateCb, showPeriodCb,
                        showTotalsCb, showPageNumCb, alternateShadingCb, bodyBoldCb;

    // ── Preview ───────────────────────────────────────────────────────────────
    private TemplatePreviewPanel previewPanel;

    // ── Buttons ───────────────────────────────────────────────────────────────
    private JButton saveBtn, deleteBtn, useBtn;

    // ─────────────────────────────────────────────────────────────────────────

    public ReportTemplateDialog(Frame parent) {
        super(parent, "Report Template Manager", true);
        loadSettings();
        setSize(1100, 700);
        setMinimumSize(new Dimension(900, 580));
        setLocationRelativeTo(parent);
        setResizable(true);
        buildUI();
        refreshList();
        // Select Classic by default
        templateList.setSelectedIndex(0);
    }

    // ── Result accessor ───────────────────────────────────────────────────────

    /** Returns the template the user clicked "Use This Template", or null if cancelled. */
    public ReportTemplate getSelectedTemplate() { return confirmed; }

    // ── Settings ──────────────────────────────────────────────────────────────

    private void loadSettings() {
        try { appSettings = new SettingsRepository().load(); }
        catch (Exception e) { appSettings = new AppSettings(); }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  UI construction
    // ─────────────────────────────────────────────────────────────────────────

    private void buildUI() {
        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(RetailThemeManager.SURFACE);

        // ── Header ────────────────────────────────────────────────────────────
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(new Color(15, 23, 42));
        header.setBorder(new EmptyBorder(14, 20, 14, 20));
        JLabel title = new JLabel("Report Template Manager");
        title.setFont(new Font("Segoe UI", Font.BOLD, 20));
        title.setForeground(Color.WHITE);
        JLabel sub = new JLabel("Choose an official template or create your own branded layout");
        sub.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        sub.setForeground(new Color(148, 163, 184));
        JPanel tb = new JPanel(); tb.setOpaque(false);
        tb.setLayout(new BoxLayout(tb, BoxLayout.Y_AXIS));
        tb.add(title); tb.add(Box.createVerticalStrut(3)); tb.add(sub);
        header.add(tb, BorderLayout.WEST);
        root.add(header, BorderLayout.NORTH);

        // ── Three-column centre ───────────────────────────────────────────────
        JSplitPane leftRight = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
            buildListPanel(), buildEditorAndPreview());
        leftRight.setDividerLocation(220);
        leftRight.setDividerSize(5);
        leftRight.setBorder(null);
        root.add(leftRight, BorderLayout.CENTER);

        // ── Footer buttons ────────────────────────────────────────────────────
        JPanel footer = new JPanel(new BorderLayout(0, 0));
        footer.setBackground(RetailThemeManager.SURFACE);
        footer.setBorder(new CompoundBorder(
            new MatteBorder(1, 0, 0, 0, RetailThemeManager.BORDER),
            new EmptyBorder(10, 20, 10, 20)));

        JPanel leftBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftBtns.setOpaque(false);
        JButton cloneBtn  = RetailThemeManager.secondaryButton("Clone as New", "add");
        deleteBtn = RetailThemeManager.dangerButton("Delete", "delete");
        cloneBtn.addActionListener(e -> cloneTemplate());
        deleteBtn.addActionListener(e -> deleteTemplate());
        leftBtns.add(cloneBtn);
        leftBtns.add(deleteBtn);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        rightBtns.setOpaque(false);
        saveBtn = RetailThemeManager.secondaryButton("Save Changes");
        useBtn  = RetailThemeManager.primaryButton("Use This Template", "reports");
        JButton cancelBtn = RetailThemeManager.secondaryButton("Cancel");
        saveBtn.addActionListener(e -> saveCurrentTemplate());
        useBtn.addActionListener(e -> confirmAndClose());
        cancelBtn.addActionListener(e -> dispose());
        rightBtns.add(saveBtn);
        rightBtns.add(cancelBtn);
        rightBtns.add(useBtn);

        footer.add(leftBtns, BorderLayout.WEST);
        footer.add(rightBtns, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(useBtn);
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancel");
        getRootPane().getActionMap().put("cancel", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { dispose(); }
        });
    }

    // ── Left: template list ───────────────────────────────────────────────────

    private JPanel buildListPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setBackground(RetailThemeManager.CARD_BG);
        panel.setBorder(new CompoundBorder(
            new MatteBorder(0, 0, 0, 1, RetailThemeManager.BORDER),
            new EmptyBorder(12, 12, 12, 12)));

        JLabel lbl = new JLabel("Templates");
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lbl.setForeground(RetailThemeManager.TEXT);
        panel.add(lbl, BorderLayout.NORTH);

        listModel = new DefaultListModel<>();
        templateList = new JList<>(listModel);
        templateList.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        templateList.setBackground(RetailThemeManager.CARD_BG);
        templateList.setForeground(RetailThemeManager.TEXT);
        templateList.setSelectionBackground(RetailThemeManager.PRIMARY);
        templateList.setSelectionForeground(Color.WHITE);
        templateList.setCellRenderer(new TemplateListRenderer());
        templateList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        templateList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) onTemplateSelected();
        });

        panel.add(new JScrollPane(templateList), BorderLayout.CENTER);
        return panel;
    }

    // ── Centre + right: editor + preview ─────────────────────────────────────

    private JSplitPane buildEditorAndPreview() {
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
            buildEditorPanel(), buildPreviewPanel());
        split.setDividerLocation(420);
        split.setDividerSize(5);
        split.setBorder(null);
        return split;
    }

    private JScrollPane buildEditorPanel() {
        JPanel editor = new JPanel();
        editor.setLayout(new BoxLayout(editor, BoxLayout.Y_AXIS));
        editor.setBackground(RetailThemeManager.SURFACE);
        editor.setBorder(new EmptyBorder(16, 16, 16, 16));

        // ── Identity ──────────────────────────────────────────────────────────
        editor.add(sectionLabel("Template Name"));
        nameField = styledField();
        nameField.getDocument().addDocumentListener(previewTrigger());
        editor.add(nameField); editor.add(gap());

        // ── Branding ──────────────────────────────────────────────────────────
        editor.add(sectionLabel("Branding"));
        editor.add(fieldRow("Company name (blank = use store name)", companyField = styledField()));
        editor.add(fieldRow("Tagline / subtitle",                    taglineField  = styledField()));
        editor.add(fieldRow("Footer text",                           footerField   = styledField()));
        editor.add(gap());

        // Logo override row
        JPanel logoRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        logoRow.setOpaque(false);
        logoRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel logoLbl = new JLabel("Logo override path:");
        logoLbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        logoLbl.setForeground(RetailThemeManager.TEXT_MUTED);
        JTextField logoField = styledField();
        logoField.setPreferredSize(new Dimension(160, 32));
        JButton browseLogoBtn = RetailThemeManager.secondaryButton("Browse");
        browseLogoBtn.addActionListener(e -> {
            JFileChooser fc = new JFileChooser();
            fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                "Images", "png","jpg","jpeg","gif"));
            if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION)
                logoField.setText(fc.getSelectedFile().getAbsolutePath());
        });
        logoField.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e)  { triggerPreview(); }
            public void removeUpdate(DocumentEvent e)  { triggerPreview(); }
            public void changedUpdate(DocumentEvent e) {}
        });
        logoRow.add(logoLbl); logoRow.add(logoField); logoRow.add(browseLogoBtn);
        editor.add(logoRow); editor.add(gap());

        // ── Colours ───────────────────────────────────────────────────────────
        editor.add(sectionLabel("Colours"));
        JPanel colours = new JPanel(new GridLayout(0, 2, 10, 6));
        colours.setOpaque(false);
        colours.setAlignmentX(Component.LEFT_ALIGNMENT);

        headerBgSwatch    = swatchLabel();
        headerFgSwatch    = swatchLabel();
        accentSwatch      = swatchLabel();
        titleFgSwatch     = swatchLabel();
        totalsRowBgSwatch = swatchLabel();
        totalsRowFgSwatch = swatchLabel();

        colours.add(colourRow("Header background", headerBgSwatch));
        colours.add(colourRow("Header foreground", headerFgSwatch));
        colours.add(colourRow("Accent / row tint",  accentSwatch));
        colours.add(colourRow("Title colour",        titleFgSwatch));
        colours.add(colourRow("Totals row background", totalsRowBgSwatch));
        colours.add(colourRow("Totals row foreground", totalsRowFgSwatch));
        editor.add(colours); editor.add(gap());

        // ── Typography ────────────────────────────────────────────────────────
        editor.add(sectionLabel("Typography"));
        JPanel typoRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        typoRow.setOpaque(false); typoRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleSizeSpinner  = sizeSpinner(8, 32, 16);
        headerSizeSpinner = sizeSpinner(6, 16,  9);
        bodySizeSpinner   = sizeSpinner(6, 14,  8);
        bodyBoldCb        = new JCheckBox("Bold body");
        bodyBoldCb.setOpaque(false);
        bodyBoldCb.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        bodyBoldCb.addActionListener(e -> triggerPreview());
        typoRow.add(labelFor("Title pt:")); typoRow.add(titleSizeSpinner);
        typoRow.add(labelFor("Header pt:")); typoRow.add(headerSizeSpinner);
        typoRow.add(labelFor("Body pt:")); typoRow.add(bodySizeSpinner);
        typoRow.add(bodyBoldCb);
        editor.add(typoRow); editor.add(gap());

        // ── Layout ────────────────────────────────────────────────────────────
        editor.add(sectionLabel("Layout & Options"));
        JPanel opts = new JPanel(new GridLayout(0, 2, 8, 4));
        opts.setOpaque(false); opts.setAlignmentX(Component.LEFT_ALIGNMENT);
        landscapeCb      = check("Landscape (A4)");
        showLogoCb       = check("Show logo");
        showDateCb       = check("Show date generated");
        showPeriodCb     = check("Show period");
        showTotalsCb     = check("Show totals row");
        showPageNumCb    = check("Show page numbers");
        alternateShadingCb = check("Alternate row shading");
        opts.add(landscapeCb); opts.add(showLogoCb);
        opts.add(showDateCb);  opts.add(showPeriodCb);
        opts.add(showTotalsCb); opts.add(showPageNumCb);
        opts.add(alternateShadingCb);
        editor.add(opts); editor.add(gap());

        editor.add(fieldRow("Watermark text (blank = none)", watermarkField = styledField()));
        editor.add(Box.createVerticalGlue());

        JScrollPane scroll = new JScrollPane(editor);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    private JPanel buildPreviewPanel() {
        JPanel wrapper = new JPanel(new BorderLayout(0, 0));
        wrapper.setBackground(new Color(240, 242, 245));
        wrapper.setBorder(new CompoundBorder(
            new MatteBorder(0, 1, 0, 0, RetailThemeManager.BORDER),
            new EmptyBorder(12, 12, 12, 12)));

        JLabel lbl = new JLabel("Live Preview");
        lbl.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lbl.setForeground(RetailThemeManager.TEXT);
        lbl.setBorder(new EmptyBorder(0, 0, 8, 0));
        wrapper.add(lbl, BorderLayout.NORTH);

        previewPanel = new TemplatePreviewPanel();
        previewPanel.setPreferredSize(new Dimension(300, 400));

        JScrollPane scroll = new JScrollPane(previewPanel);
        scroll.setBorder(BorderFactory.createLineBorder(RetailThemeManager.BORDER, 1));
        scroll.setBackground(new Color(240, 242, 245));
        wrapper.add(scroll, BorderLayout.CENTER);

        JLabel hint = new JLabel("Preview is approximate — actual output may vary.");
        hint.setFont(new Font("Segoe UI", Font.ITALIC, 10));
        hint.setForeground(RetailThemeManager.TEXT_MUTED);
        hint.setBorder(new EmptyBorder(6, 0, 0, 0));
        wrapper.add(hint, BorderLayout.SOUTH);

        return wrapper;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Template list operations
    // ─────────────────────────────────────────────────────────────────────────

    private void refreshList() {
        ReportTemplate current = templateList.getSelectedValue();
        listModel.clear();
        for (ReportTemplate t : mgr.getAll()) listModel.addElement(t);
        // Restore selection
        if (current != null) {
            for (int i = 0; i < listModel.size(); i++) {
                if (listModel.get(i).getId().equals(current.getId())) {
                    templateList.setSelectedIndex(i);
                    return;
                }
            }
        }
        if (listModel.size() > 0) templateList.setSelectedIndex(0);
    }

    private void onTemplateSelected() {
        ReportTemplate t = templateList.getSelectedValue();
        if (t == null) return;

        // For built-ins, show a non-editable snapshot
        workingCopy = t.isBuiltIn() ? t : t;

        populateEditor(t);
        setEditorEnabled(!t.isBuiltIn());
        saveBtn.setEnabled(!t.isBuiltIn());
        deleteBtn.setEnabled(!t.isBuiltIn());
        triggerPreview();
    }

    private void populateEditor(ReportTemplate t) {
        nameField.setText(t.getName());
        companyField.setText(t.getCompanyNameOverride());
        taglineField.setText(t.getTagline());
        footerField.setText(t.getFooterText());
        watermarkField.setText(t.getWatermarkText());

        setSwatch(headerBgSwatch,    t.getHeaderBgHex());
        setSwatch(headerFgSwatch,    t.getHeaderFgHex());
        setSwatch(accentSwatch,      t.getAccentHex());
        setSwatch(titleFgSwatch,     t.getTitleFgHex());
        setSwatch(totalsRowBgSwatch, t.getTotalsRowBgHex());
        setSwatch(totalsRowFgSwatch, t.getTotalsRowFgHex());

        titleSizeSpinner.setValue((int) t.getTitleFontSize());
        headerSizeSpinner.setValue((int) t.getHeaderFontSize());
        bodySizeSpinner.setValue((int) t.getBodyFontSize());
        bodyBoldCb.setSelected(t.isBodyBold());

        landscapeCb.setSelected(t.isLandscape());
        showLogoCb.setSelected(t.isShowLogo());
        showDateCb.setSelected(t.isShowDateGenerated());
        showPeriodCb.setSelected(t.isShowPeriod());
        showTotalsCb.setSelected(t.isShowTotalsRow());
        showPageNumCb.setSelected(t.isShowPageNumbers());
        alternateShadingCb.setSelected(t.isAlternateRowShading());
    }

    private void setEditorEnabled(boolean enabled) {
        for (JComponent c : new JComponent[]{
            nameField, companyField, taglineField, footerField, watermarkField,
            headerBgSwatch, headerFgSwatch, accentSwatch, titleFgSwatch,
            totalsRowBgSwatch, totalsRowFgSwatch,
            titleSizeSpinner, headerSizeSpinner, bodySizeSpinner,
            landscapeCb, showLogoCb, showDateCb, showPeriodCb,
            showTotalsCb, showPageNumCb, alternateShadingCb, bodyBoldCb
        }) {
            c.setEnabled(enabled);
        }
    }

    private void cloneTemplate() {
        ReportTemplate src = templateList.getSelectedValue();
        if (src == null) return;
        String name = JOptionPane.showInputDialog(this,
            "Name for new template:", "Clone Template",
            JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.isBlank()) return;
        ReportTemplate clone = src.cloneForEditing(name.trim());
        try {
            mgr.save(clone);
            refreshList();
            // Select the new clone
            for (int i = 0; i < listModel.size(); i++) {
                if (listModel.get(i).getId().equals(clone.getId())) {
                    templateList.setSelectedIndex(i);
                    break;
                }
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Clone failed: " + ex.getMessage());
        }
    }

    private void deleteTemplate() {
        ReportTemplate t = templateList.getSelectedValue();
        if (t == null || t.isBuiltIn()) return;
        int r = JOptionPane.showConfirmDialog(this,
            "Delete template '" + t.getName() + "'?",
            "Delete Template", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (r != JOptionPane.YES_OPTION) return;
        mgr.delete(t.getId());
        refreshList();
    }

    private void saveCurrentTemplate() {
        ReportTemplate t = templateList.getSelectedValue();
        if (t == null || t.isBuiltIn()) {
            JOptionPane.showMessageDialog(this,
                "Built-in templates cannot be edited. Clone this template first.");
            return;
        }
        applyEditorToTemplate(t);
        try {
            mgr.save(t);
            JOptionPane.showMessageDialog(this, "Template saved.");
            triggerPreview();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Save failed: " + ex.getMessage());
        }
    }

    private void confirmAndClose() {
        ReportTemplate t = templateList.getSelectedValue();
        if (t == null) return;
        // If user made unsaved edits to a user template, apply them to a working copy
        if (!t.isBuiltIn()) applyEditorToTemplate(t);
        confirmed = t;
        dispose();
    }

    private void applyEditorToTemplate(ReportTemplate t) {
        t.setName(nameField.getText().trim());
        t.setCompanyNameOverride(companyField.getText().trim());
        t.setTagline(taglineField.getText().trim());
        t.setFooterText(footerField.getText().trim());
        t.setWatermarkText(watermarkField.getText().trim());
        t.setHeaderBgHex(swatchHex(headerBgSwatch));
        t.setHeaderFgHex(swatchHex(headerFgSwatch));
        t.setAccentHex(swatchHex(accentSwatch));
        t.setTitleFgHex(swatchHex(titleFgSwatch));
        t.setTotalsRowBgHex(swatchHex(totalsRowBgSwatch));
        t.setTotalsRowFgHex(swatchHex(totalsRowFgSwatch));
        t.setTitleFontSize((float)(int)(Integer) titleSizeSpinner.getValue());
        t.setHeaderFontSize((float)(int)(Integer) headerSizeSpinner.getValue());
        t.setBodyFontSize((float)(int)(Integer) bodySizeSpinner.getValue());
        t.setBodyBold(bodyBoldCb.isSelected());
        t.setLandscape(landscapeCb.isSelected());
        t.setShowLogo(showLogoCb.isSelected());
        t.setShowDateGenerated(showDateCb.isSelected());
        t.setShowPeriod(showPeriodCb.isSelected());
        t.setShowTotalsRow(showTotalsCb.isSelected());
        t.setShowPageNumbers(showPageNumCb.isSelected());
        t.setAlternateRowShading(alternateShadingCb.isSelected());
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Preview
    // ─────────────────────────────────────────────────────────────────────────

    private void triggerPreview() {
        ReportTemplate t = templateList.getSelectedValue();
        if (t == null || previewPanel == null) return;
        // Build a snapshot from the current editor state for built-ins,
        // or a live copy for user templates
        ReportTemplate snap = t.isBuiltIn() ? t : snapshot();
        previewPanel.setTemplate(snap, appSettings);
    }

    /** Creates a transient ReportTemplate from the current editor fields. */
    private ReportTemplate snapshot() {
        ReportTemplate t = new ReportTemplate();
        t.setId("preview");
        t.setName(nameField.getText());
        t.setCompanyNameOverride(companyField.getText().trim());
        t.setTagline(taglineField.getText().trim());
        t.setFooterText(footerField.getText().trim());
        t.setWatermarkText(watermarkField.getText().trim());
        t.setHeaderBgHex(swatchHex(headerBgSwatch));
        t.setHeaderFgHex(swatchHex(headerFgSwatch));
        t.setAccentHex(swatchHex(accentSwatch));
        t.setTitleFgHex(swatchHex(titleFgSwatch));
        t.setTotalsRowBgHex(swatchHex(totalsRowBgSwatch));
        t.setTotalsRowFgHex(swatchHex(totalsRowFgSwatch));
        t.setTitleFontSize((float)(int)(Integer) titleSizeSpinner.getValue());
        t.setHeaderFontSize((float)(int)(Integer) headerSizeSpinner.getValue());
        t.setBodyFontSize((float)(int)(Integer) bodySizeSpinner.getValue());
        t.setBodyBold(bodyBoldCb.isSelected());
        t.setLandscape(landscapeCb.isSelected());
        t.setShowLogo(showLogoCb.isSelected());
        t.setShowDateGenerated(showDateCb.isSelected());
        t.setShowPeriod(showPeriodCb.isSelected());
        t.setShowTotalsRow(showTotalsCb.isSelected());
        t.setShowPageNumbers(showPageNumCb.isSelected());
        t.setAlternateRowShading(alternateShadingCb.isSelected());
        return t;
    }

    private DocumentListener previewTrigger() {
        return new DocumentListener() {
            public void insertUpdate(DocumentEvent e)  { triggerPreview(); }
            public void removeUpdate(DocumentEvent e)  { triggerPreview(); }
            public void changedUpdate(DocumentEvent e) {}
        };
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  UI helper factory methods
    // ─────────────────────────────────────────────────────────────────────────

    private JLabel sectionLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.BOLD, 12));
        l.setForeground(RetailThemeManager.PRIMARY);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        l.setBorder(new EmptyBorder(8, 0, 2, 0));
        return l;
    }

    private JTextField styledField() {
        JTextField f = RetailThemeManager.styledField();
        f.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        f.setAlignmentX(Component.LEFT_ALIGNMENT);
        f.getDocument().addDocumentListener(previewTrigger());
        return f;
    }

    private JPanel fieldRow(String labelText, JTextField field) {
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
        JLabel lbl = new JLabel(labelText);
        lbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lbl.setForeground(RetailThemeManager.TEXT_MUTED);
        row.add(lbl, BorderLayout.NORTH);
        row.add(field, BorderLayout.CENTER);
        return row;
    }

    private Component gap() {
        return Box.createVerticalStrut(6);
    }

    private JLabel labelFor(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        l.setForeground(RetailThemeManager.TEXT_MUTED);
        return l;
    }

    private JSpinner sizeSpinner(int min, int max, int defaultVal) {
        JSpinner s = new JSpinner(new SpinnerNumberModel(defaultVal, min, max, 1));
        s.setPreferredSize(new Dimension(60, 32));
        s.addChangeListener(e -> triggerPreview());
        return s;
    }

    private JCheckBox check(String label) {
        JCheckBox cb = new JCheckBox(label);
        cb.setOpaque(false);
        cb.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        cb.setForeground(RetailThemeManager.TEXT);
        cb.addActionListener(e -> triggerPreview());
        return cb;
    }

    // ── Colour swatch ─────────────────────────────────────────────────────────

    private JLabel swatchLabel() {
        JLabel l = new JLabel();
        l.setOpaque(true);
        l.setPreferredSize(new Dimension(26, 22));
        l.setBorder(BorderFactory.createLineBorder(RetailThemeManager.BORDER, 1, true));
        l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        l.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (!l.isEnabled()) return;
                Color chosen = JColorChooser.showDialog(
                    ReportTemplateDialog.this, "Pick colour", l.getBackground());
                if (chosen != null) {
                    l.setBackground(chosen);
                    l.setToolTipText(ReportTemplate.toHex(chosen));
                    triggerPreview();
                }
            }
        });
        return l;
    }

    private JPanel colourRow(String label, JLabel swatch) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        row.setOpaque(false);
        JLabel lbl = new JLabel(label);
        lbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lbl.setForeground(RetailThemeManager.TEXT_MUTED);
        row.add(swatch);
        row.add(lbl);
        return row;
    }

    private void setSwatch(JLabel swatch, String hex) {
        Color c = ReportTemplate.parseHex(hex);
        swatch.setBackground(c);
        swatch.setToolTipText(ReportTemplate.toHex(c));
    }

    private String swatchHex(JLabel swatch) {
        return ReportTemplate.toHex(swatch.getBackground());
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Template list cell renderer
    // ─────────────────────────────────────────────────────────────────────────

    private static class TemplateListRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean selected, boolean cellHasFocus) {

            JLabel l = (JLabel) super.getListCellRendererComponent(
                list, value, index, selected, cellHasFocus);

            if (value instanceof ReportTemplate t) {
                l.setText(t.getName());
                l.setFont(new Font("Segoe UI",
                    t.isBuiltIn() ? Font.BOLD : Font.PLAIN, 13));
                l.setBorder(new EmptyBorder(8, 10, 8, 10));

                // Accent swatch on the left
                Color accent = ReportTemplate.parseHex(t.getAccentHex());
                l.setIcon(new Icon() {
                    @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                        g2.setColor(selected ? Color.WHITE : ReportTemplate.parseHex(t.getHeaderBgHex()));
                        g2.fill(new RoundRectangle2D.Float(x, y + 2, 10, 10, 4, 4));
                        g2.dispose();
                    }
                    @Override public int getIconWidth()  { return 14; }
                    @Override public int getIconHeight() { return 14; }
                });
                l.setIconTextGap(8);

                if (t.isBuiltIn() && !selected) {
                    l.setForeground(RetailThemeManager.PRIMARY);
                }
            }
            return l;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Live Preview Panel
    // ─────────────────────────────────────────────────────────────────────────

    static class TemplatePreviewPanel extends JPanel {

        private ReportTemplate template;
        private AppSettings    settings;

        // Sample data for the preview table
        private static final String[] SAMPLE_COLS = {"Product", "Qty", "Amount (KES)"};
        private static final String[][] SAMPLE_ROWS = {
            {"Milk 500ml", "48", "2,400.00"},
            {"Bread White", "32", "1,600.00"},
            {"Sugar 2kg",   "24", "3,120.00"},
            {"Cooking Oil 1L","18","2,700.00"},
            {"Rice 2kg",    "12", "2,400.00"},
        };
        private static final String[] TOTALS_ROW = {"TOTAL", "134", "12,220.00"};

        TemplatePreviewPanel() {
            setBackground(Color.WHITE);
            setPreferredSize(new Dimension(340, 480));
        }

        void setTemplate(ReportTemplate t, AppSettings s) {
            this.template = t;
            this.settings = s;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (template == null) return;

            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,     RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int W = getWidth();
            int pad = 20;
            int y = pad;
            int colW = (W - pad * 2) / SAMPLE_COLS.length;

            // ── White page background ──────────────────────────────────────────
            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, W, getHeight());

            // ── Logo placeholder ──────────────────────────────────────────────
            if (template.isShowLogo()) {
                String logoPath = template.getLogoPathOverride().isBlank()
                    ? (settings != null ? settings.getLogoPath() : "") : template.getLogoPathOverride();
                if (logoPath != null && !logoPath.isBlank() && new File(logoPath).exists()) {
                    try {
                        Image img = javax.imageio.ImageIO.read(new File(logoPath));
                        if (img != null) { g2.drawImage(img, pad, y, 40, 28, null); }
                    } catch (Exception ignored) {}
                } else {
                    // Draw a placeholder box
                    g2.setColor(new Color(200, 210, 220));
                    g2.fillRoundRect(pad, y, 36, 24, 4, 4);
                    g2.setColor(Color.GRAY);
                    g2.setFont(new Font("Segoe UI", Font.PLAIN, 7));
                    g2.drawString("LOGO", pad + 6, y + 15);
                }
                y += 32;
            }

            // ── Company name ──────────────────────────────────────────────────
            String company = (template.getCompanyNameOverride().isBlank())
                ? (settings != null ? settings.getStoreName() : "BizFlow POS")
                : template.getCompanyNameOverride();

            g2.setColor(ReportTemplate.parseHex(template.getTitleFgHex()));
            g2.setFont(new Font("Segoe UI", Font.BOLD, Math.round(template.getTitleFontSize() * 0.7f)));
            g2.drawString(company, pad, y + g2.getFontMetrics().getAscent());
            y += g2.getFontMetrics().getHeight() + 2;

            if (!template.getTagline().isBlank()) {
                g2.setFont(new Font("Segoe UI", Font.ITALIC, 8));
                g2.setColor(Color.GRAY);
                g2.drawString(template.getTagline(), pad, y + g2.getFontMetrics().getAscent());
                y += g2.getFontMetrics().getHeight() + 2;
            }

            // ── Report title ──────────────────────────────────────────────────
            g2.setColor(Color.DARK_GRAY);
            g2.setFont(new Font("Segoe UI", Font.BOLD, 9));
            g2.drawString("Best Selling Products  (Sample Preview)", pad, y + g2.getFontMetrics().getAscent());
            y += g2.getFontMetrics().getHeight() + 2;

            if (template.isShowPeriod()) {
                g2.setFont(new Font("Segoe UI", Font.PLAIN, 7));
                g2.setColor(Color.GRAY);
                g2.drawString("Period: 01/08/2026 → 31/08/2026", pad, y + g2.getFontMetrics().getAscent());
                y += g2.getFontMetrics().getHeight() + 2;
            }

            if (template.isShowDateGenerated()) {
                g2.setFont(new Font("Segoe UI", Font.PLAIN, 7));
                g2.setColor(Color.GRAY);
                g2.drawString("Generated: " + java.time.LocalDate.now(), pad, y + g2.getFontMetrics().getAscent());
                y += g2.getFontMetrics().getHeight() + 4;
            }

            // ── Table header ──────────────────────────────────────────────────
            int rowH = 16;
            Color hdrBg = ReportTemplate.parseHex(template.getHeaderBgHex());
            Color hdrFg = ReportTemplate.parseHex(template.getHeaderFgHex());
            g2.setColor(hdrBg);
            g2.fillRect(pad, y, W - pad * 2, rowH);
            g2.setFont(new Font("Segoe UI", Font.BOLD, Math.round(template.getHeaderFontSize() * 0.75f)));
            g2.setColor(hdrFg);
            for (int c = 0; c < SAMPLE_COLS.length; c++) {
                g2.drawString(SAMPLE_COLS[c], pad + c * colW + 3,
                    y + (rowH + g2.getFontMetrics().getAscent()) / 2 - 1);
            }
            y += rowH;

            // ── Data rows ─────────────────────────────────────────────────────
            Color accent   = ReportTemplate.parseHex(template.getAccentHex());
            Color bodyFg   = new Color(30, 30, 30);
            boolean bodyBold = template.isBodyBold();
            g2.setFont(new Font("Segoe UI", bodyBold ? Font.BOLD : Font.PLAIN,
                Math.round(template.getBodyFontSize() * 0.75f)));

            for (int r = 0; r < SAMPLE_ROWS.length; r++) {
                boolean shade = template.isAlternateRowShading() && (r % 2 == 1);
                if (shade) {
                    g2.setColor(accent);
                    g2.fillRect(pad, y, W - pad * 2, rowH);
                }
                g2.setColor(bodyFg);
                for (int c = 0; c < SAMPLE_ROWS[r].length; c++) {
                    g2.drawString(SAMPLE_ROWS[r][c], pad + c * colW + 3,
                        y + (rowH + g2.getFontMetrics().getAscent()) / 2 - 1);
                }
                y += rowH;
            }

            // ── Totals row ────────────────────────────────────────────────────
            if (template.isShowTotalsRow()) {
                Color totBg = ReportTemplate.parseHex(template.getTotalsRowBgHex());
                Color totFg = ReportTemplate.parseHex(template.getTotalsRowFgHex());
                g2.setColor(totBg);
                g2.fillRect(pad, y, W - pad * 2, rowH);
                g2.setFont(new Font("Segoe UI", Font.BOLD,
                    Math.round(template.getBodyFontSize() * 0.75f)));
                g2.setColor(totFg);
                for (int c = 0; c < TOTALS_ROW.length; c++) {
                    g2.drawString(TOTALS_ROW[c], pad + c * colW + 3,
                        y + (rowH + g2.getFontMetrics().getAscent()) / 2 - 1);
                }
                y += rowH + 6;
            }

            // ── Footer ────────────────────────────────────────────────────────
            if (!template.getFooterText().isBlank()) {
                g2.setFont(new Font("Segoe UI", Font.ITALIC, 7));
                g2.setColor(Color.GRAY);
                g2.drawString(template.getFooterText(), pad,
                    y + g2.getFontMetrics().getAscent());
                y += g2.getFontMetrics().getHeight();
            }

            // ── Watermark ────────────────────────────────────────────────────
            if (!template.getWatermarkText().isBlank()) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.12f));
                g2.setColor(Color.BLACK);
                g2.setFont(new Font("Segoe UI", Font.BOLD, 28));
                java.awt.geom.AffineTransform orig = g2.getTransform();
                g2.rotate(Math.toRadians(-30), W / 2.0, getHeight() / 2.0);
                FontMetrics wfm = g2.getFontMetrics();
                g2.drawString(template.getWatermarkText(),
                    (W - wfm.stringWidth(template.getWatermarkText())) / 2,
                    getHeight() / 2);
                g2.setTransform(orig);
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f));
            }

            // ── Page number ───────────────────────────────────────────────────
            if (template.isShowPageNumbers()) {
                g2.setFont(new Font("Segoe UI", Font.PLAIN, 7));
                g2.setColor(Color.LIGHT_GRAY);
                g2.drawString("Page 1 of 1", W - pad - 30, getHeight() - 8);
            }

            g2.dispose();
            setPreferredSize(new Dimension(W, Math.max(480, y + 40)));
        }
    }
}
