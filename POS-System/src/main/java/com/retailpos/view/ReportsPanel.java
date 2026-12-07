package com.retailpos.view;

import com.retailpos.model.AppSettings;
import com.retailpos.model.ReportTemplate;
import com.retailpos.repository.SettingsRepository;
import com.retailpos.service.ReportService;
import com.retailpos.service.ReportTemplateManager;
import com.retailpos.ui.Icons;
import com.retailpos.ui.C5Fonts;
import com.retailpos.ui.RetailThemeManager;
import com.retailpos.ui.C5Fonts;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.File;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

public class ReportsPanel extends JPanel implements com.retailpos.ui.Refreshable {

    private static final String[] REPORT_TYPES = {
        "Daily Sales", "Period Sales", "Profit Report", "Tax Report",
        "Best Selling Products", "Low Stock Report", "Inventory Valuation",
        "Sales by Category", "Sales by Payment Method", "Cashier Performance"
    };

    private JComboBox<String> reportTypeCombo;
    private JSpinner          fromDateSpinner, toDateSpinner;
    private DefaultTableModel resultModel;
    private JTable            resultTable;
    private JLabel            statusLabel;
    private JLabel            templateBadge;   // shows the active template name
    private ReportTemplate    activeTemplate;  // template used for the next export

    private final ReportService          reportService = ReportService.getInstance();
    private final ReportTemplateManager  templateMgr   = ReportTemplateManager.getInstance();

    // ─────────────────────────────────────────────────────────────────────────

    public ReportsPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(16, 16, 16, 16));
        setBackground(RetailThemeManager.SURFACE);
        activeTemplate = ReportTemplate.classic();   // default: Classic
        buildUI();
    }

    // ── Refreshable ───────────────────────────────────────────────────────────
    @Override public void refreshData()            { /* on-demand */ }
    @Override public int  getRefreshIntervalSeconds() { return 0; }
    @Override public String getPanelDescription()  { return "Reports — on-demand"; }

    // ─────────────────────────────────────────────────────────────────────────
    //  UI
    // ─────────────────────────────────────────────────────────────────────────

    private void buildUI() {
        // ── Toolbar ───────────────────────────────────────────────────────────
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        toolbar.setOpaque(false);
        toolbar.setBorder(javax.swing.BorderFactory.createCompoundBorder(
            javax.swing.BorderFactory.createLineBorder(RetailThemeManager.BORDER, 1),
            new EmptyBorder(8, 12, 8, 12)));

        reportTypeCombo = new JComboBox<>(REPORT_TYPES);
        reportTypeCombo.setFont(C5Fonts.inter(13));
        reportTypeCombo.setPreferredSize(new Dimension(220, 36));

        fromDateSpinner = createDateSpinner(LocalDate.now().withDayOfMonth(1));
        toDateSpinner   = createDateSpinner(LocalDate.now());

        JButton generateBtn = RetailThemeManager.primaryButton("Generate",    "reports");
        JButton exportPdf   = RetailThemeManager.secondaryButton("Export PDF",  "save");
        JButton exportExcel = RetailThemeManager.secondaryButton("Export Excel", "save");
        JButton printBtn    = RetailThemeManager.secondaryButton("Print",        "print");
        JButton templateBtn = RetailThemeManager.secondaryButton("Template",     "edit");

        generateBtn.addActionListener(e -> generateReport());
        exportPdf.addActionListener(e   -> exportPdf());
        exportExcel.addActionListener(e -> exportExcel());
        printBtn.addActionListener(e    -> printReport());
        templateBtn.addActionListener(e -> openTemplateManager());

        toolbar.add(new JLabel("Report:"));    toolbar.add(reportTypeCombo);
        toolbar.add(new JLabel("From:"));      toolbar.add(fromDateSpinner);
        toolbar.add(new JLabel("To:"));        toolbar.add(toDateSpinner);
        toolbar.add(generateBtn);
        toolbar.add(Box.createHorizontalStrut(16));
        toolbar.add(exportPdf);
        toolbar.add(exportExcel);
        toolbar.add(printBtn);
        toolbar.add(Box.createHorizontalStrut(8));
        toolbar.add(templateBtn);
        add(toolbar, BorderLayout.NORTH);

        // ── Active template badge ─────────────────────────────────────────────
        JPanel templateBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 4));
        templateBar.setOpaque(false);
        JLabel tl = new JLabel("Template:");
        tl.setFont(C5Fonts.inter(11));
        tl.setForeground(RetailThemeManager.TEXT_MUTED);
        templateBadge = new JLabel(activeTemplate.getName());
        templateBadge.setFont(C5Fonts.interSemiBold(11));
        templateBadge.setForeground(RetailThemeManager.PRIMARY);
        templateBadge.setOpaque(true);
        templateBadge.setBackground(new Color(219, 234, 254));
        templateBadge.setBorder(new EmptyBorder(2, 8, 2, 8));
        templateBar.add(tl);
        templateBar.add(templateBadge);

        // ── Results table ─────────────────────────────────────────────────────
        resultModel = new DefaultTableModel(new String[]{"Report not yet generated"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        resultTable = RetailThemeManager.styledTable(resultModel);

        // ── Status bar ────────────────────────────────────────────────────────
        statusLabel = RetailThemeManager.subLabel("Select a report type and click Generate");

        JPanel centre = new JPanel(new BorderLayout(0, 4));
        centre.setOpaque(false);
        centre.add(templateBar,                           BorderLayout.NORTH);
        centre.add(RetailThemeManager.scroll(resultTable), BorderLayout.CENTER);
        centre.add(statusLabel,                            BorderLayout.SOUTH);
        add(centre, BorderLayout.CENTER);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Template manager
    // ─────────────────────────────────────────────────────────────────────────

    private void openTemplateManager() {
        ReportTemplateDialog dlg = new ReportTemplateDialog(
            (Frame) SwingUtilities.getWindowAncestor(this));
        dlg.setVisible(true);
        ReportTemplate chosen = dlg.getSelectedTemplate();
        if (chosen != null) {
            activeTemplate = chosen;
            templateBadge.setText(chosen.getName());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Report generation
    // ─────────────────────────────────────────────────────────────────────────

    private void generateReport() {
        String type = (String) reportTypeCombo.getSelectedItem();
        LocalDate from = getDate(fromDateSpinner);
        LocalDate to   = getDate(toDateSpinner);
        if (from.isAfter(to)) {
            JOptionPane.showMessageDialog(this, "From date must be before To date");
            return;
        }
        statusLabel.setText("Generating report…");
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        new SwingWorker<Void, Void>() {
            Map<String, Object>       report     = null;
            List<Map<String, Object>> listReport = null;

            @Override protected Void doInBackground() throws Exception {
                switch (type) {
                    case "Daily Sales"             -> report     = reportService.generateDailySalesReport(from);
                    case "Period Sales"            -> report     = reportService.generatePeriodReport(from, to);
                    case "Profit Report"           -> report     = reportService.getProfitReport(from, to);
                    case "Tax Report"              -> report     = reportService.getTaxReport(from, to);
                    case "Best Selling Products"   -> listReport = reportService.getBestSellingProducts(from, to, 50);
                    case "Low Stock Report"        -> listReport = reportService.getLowStockReport();
                    case "Inventory Valuation"     -> report     = reportService.getInventoryValuationReport();
                    case "Sales by Category"       -> report     = reportService.getSalesByCategoryReport(from, to);
                    case "Sales by Payment Method" -> report     = reportService.getSalesByPaymentMethod(from, to);
                    case "Cashier Performance"     -> report     = reportService.getCashierPerformanceReport(from, to);
                }
                return null;
            }

            @Override protected void done() {
                setCursor(Cursor.getDefaultCursor());
                try {
                    get();
                    if (listReport != null && !listReport.isEmpty()) {
                        renderListReport(listReport);
                    } else if (report != null) {
                        renderMapReport(report);
                    } else {
                        statusLabel.setText("No data available for the selected period");
                    }
                } catch (Exception e) {
                    statusLabel.setText("Error: " + e.getMessage());
                    JOptionPane.showMessageDialog(ReportsPanel.this,
                        "Report generation failed: " + e.getMessage());
                }
            }
        }.execute();
    }

    private void renderListReport(List<Map<String, Object>> data) {
        if (data.isEmpty()) { statusLabel.setText("No records found"); return; }
        // Build nice column headers from the keys
        String[] rawCols = data.get(0).keySet().toArray(new String[0]);
        String[] cols = new String[rawCols.length];
        for (int i = 0; i < rawCols.length; i++) cols[i] = formatKey(rawCols[i]);
        DefaultTableModel m = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        for (Map<String, Object> row : data) {
            Object[] vals = new Object[rawCols.length];
            for (int i = 0; i < rawCols.length; i++) {
                Object v = row.get(rawCols[i]);
                if (v == null) vals[i] = "";
                else if (v instanceof Number && rawCols[i].matches("(subtotal|discount|tax|total|cash_tendered|change_given|revenue|amount|profit|cost|price|balance)"))
                    vals[i] = String.format("KES %,.2f", ((Number) v).doubleValue());
                else
                    vals[i] = v.toString();
            }
            m.addRow(vals);
        }
        // Add a totals row if the data has numeric columns we can sum
        boolean hasTotal = false;
        Object[] totals = new Object[rawCols.length];
        for (int i = 0; i < rawCols.length; i++) {
            if (rawCols[i].matches("(transactions|subtotal|discount|tax|total|cash_tendered|change_given)")) {
                double sum = 0;
                for (Map<String, Object> row : data) {
                    Object v = row.get(rawCols[i]);
                    if (v instanceof Number) sum += ((Number) v).doubleValue();
                }
                if (rawCols[i].equals("transactions"))
                    totals[i] = String.valueOf((int) sum);
                else
                    totals[i] = String.format("KES %,.2f", sum);
                hasTotal = true;
            } else {
                totals[i] = "";
            }
        }
        totals[0] = "TOTAL";
        if (hasTotal && data.size() > 1) m.addRow(totals);

        resultTable.setModel(m);
        // Bold the totals row
        if (hasTotal && data.size() > 1) {
            resultTable.setSelectionBackground(RetailThemeManager.PRIMARY);
        }
        statusLabel.setText("Showing " + data.size() + " rows");
    }

    private void renderMapReport(Map<String, Object> report) {
        for (Object value : report.values()) {
            if (value instanceof List<?> nested && !nested.isEmpty()
                    && nested.get(0) instanceof Map) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> rows = (List<Map<String, Object>>) nested;
                renderListReport(rows);
                statusLabel.setText("Report generated — " + rows.size() + " rows");
                return;
            }
        }
        DefaultTableModel m = new DefaultTableModel(new String[]{"Metric", "Value"}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        for (Map.Entry<String, Object> entry : report.entrySet()) {
            Object val = entry.getValue();
            if (val instanceof List) continue;
            String formatted = val instanceof Number
                ? String.format("%.2f", ((Number) val).doubleValue())
                : String.valueOf(val);
            m.addRow(new Object[]{formatKey(entry.getKey()), formatted});
        }
        resultTable.setModel(m);
        statusLabel.setText("Report generated for period: "
            + report.getOrDefault("from", "") + " → " + report.getOrDefault("to", ""));
    }

    private String formatKey(String key) {
        String s = key.replace("_", " ");
        return s.substring(0, 1).toUpperCase() + s.substring(1);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  PDF Export — uses active ReportTemplate
    // ─────────────────────────────────────────────────────────────────────────

    private void exportPdf() {
        if (resultTable.getRowCount() == 0) {
            JOptionPane.showMessageDialog(this,
                "Generate a report first, then export.");
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Save PDF Report");
        chooser.setSelectedFile(new File(safeFileName() + ".pdf"));
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
            "PDF files", "pdf"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;

        File dest = chooser.getSelectedFile();
        if (!dest.getName().endsWith(".pdf"))
            dest = new File(dest.getAbsolutePath() + ".pdf");

        final File finalDest = dest;
        final ReportTemplate tpl = activeTemplate;

        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                AppSettings s = loadSettings();
                writePdf(finalDest, tpl, s);
                return null;
            }
            @Override protected void done() {
                setCursor(Cursor.getDefaultCursor());
                try {
                    get();
                    JOptionPane.showMessageDialog(ReportsPanel.this,
                        "PDF exported:\n" + finalDest.getAbsolutePath(),
                        "Export Complete", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(ReportsPanel.this,
                        "PDF export failed:\n" + ex.getMessage(),
                        "Export Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    @SuppressWarnings("deprecation")
    private void writePdf(File dest, ReportTemplate tpl, AppSettings s) throws Exception {
        javax.swing.table.TableModel m = resultTable.getModel();

        // Page size
        com.itextpdf.text.Rectangle pageSize = tpl.isLandscape()
            ? com.itextpdf.text.PageSize.A4.rotate()
            : com.itextpdf.text.PageSize.A4;
        float mg = tpl.getMarginPt();

        com.itextpdf.text.Document doc =
            new com.itextpdf.text.Document(pageSize, mg, mg, mg, mg);
        com.itextpdf.text.pdf.PdfWriter writer =
            com.itextpdf.text.pdf.PdfWriter.getInstance(doc,
                new java.io.FileOutputStream(dest));

        // ── Page-number footer via page-event ─────────────────────────────────
        if (tpl.isShowPageNumbers()) {
            writer.setPageEvent(new com.itextpdf.text.pdf.PdfPageEventHelper() {
                final com.itextpdf.text.Font f =
                    new com.itextpdf.text.Font(
                        com.itextpdf.text.Font.FontFamily.HELVETICA, 7);
                @Override
                public void onEndPage(com.itextpdf.text.pdf.PdfWriter pw,
                                      com.itextpdf.text.Document d) {
                    com.itextpdf.text.pdf.PdfContentByte cb = pw.getDirectContent();
                    com.itextpdf.text.Phrase phrase =
                        new com.itextpdf.text.Phrase(
                            "Page " + pw.getPageNumber(), f);
                    com.itextpdf.text.pdf.ColumnText.showTextAligned(cb,
                        com.itextpdf.text.Element.ALIGN_RIGHT, phrase,
                        d.right(), d.bottom() - 10, 0);
                }
            });
        }

        doc.open();

        // Colour helpers
        java.awt.Color hdrBgAWT  = ReportTemplate.parseHex(tpl.getHeaderBgHex());
        java.awt.Color hdrFgAWT  = ReportTemplate.parseHex(tpl.getHeaderFgHex());
        java.awt.Color accentAWT = ReportTemplate.parseHex(tpl.getAccentHex());
        java.awt.Color totBgAWT  = ReportTemplate.parseHex(tpl.getTotalsRowBgHex());
        java.awt.Color totFgAWT  = ReportTemplate.parseHex(tpl.getTotalsRowFgHex());

        com.itextpdf.text.BaseColor hdrBg  = toBase(hdrBgAWT);
        com.itextpdf.text.BaseColor hdrFg  = toBase(hdrFgAWT);
        com.itextpdf.text.BaseColor accent = toBase(accentAWT);
        com.itextpdf.text.BaseColor totBg  = toBase(totBgAWT);
        com.itextpdf.text.BaseColor totFg  = toBase(totFgAWT);
        com.itextpdf.text.BaseColor titleFg =
            toBase(ReportTemplate.parseHex(tpl.getTitleFgHex()));

        // Fonts
        com.itextpdf.text.Font titleFont =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA,
                tpl.getTitleFontSize(),
                com.itextpdf.text.Font.BOLD,
                titleFg);
        com.itextpdf.text.Font subFont =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 11,
                com.itextpdf.text.Font.ITALIC,
                com.itextpdf.text.BaseColor.GRAY);
        com.itextpdf.text.Font metaFont =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 8,
                com.itextpdf.text.Font.NORMAL,
                com.itextpdf.text.BaseColor.GRAY);
        com.itextpdf.text.Font hdrFont =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA,
                tpl.getHeaderFontSize(),
                com.itextpdf.text.Font.BOLD, hdrFg);
        int bodyStyle = tpl.isBodyBold()
            ? com.itextpdf.text.Font.BOLD
            : com.itextpdf.text.Font.NORMAL;
        com.itextpdf.text.Font bodyFont =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA,
                tpl.getBodyFontSize(), bodyStyle);
        com.itextpdf.text.Font totFont =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA,
                tpl.getBodyFontSize(),
                com.itextpdf.text.Font.BOLD, totFg);

        // ── Logo ──────────────────────────────────────────────────────────────
        if (tpl.isShowLogo()) {
            String logoPath = tpl.getLogoPathOverride().isBlank()
                ? s.getLogoPath() : tpl.getLogoPathOverride();
            if (logoPath != null && !logoPath.isBlank()
                    && new File(logoPath).isFile()) {
                try {
                    com.itextpdf.text.Image img =
                        com.itextpdf.text.Image.getInstance(logoPath);
                    img.scaleToFit(80, 50);
                    img.setAlignment(com.itextpdf.text.Image.LEFT);
                    doc.add(img);
                } catch (Exception ignored) {}
            }
        }

        // ── Company name ──────────────────────────────────────────────────────
        String company = tpl.getCompanyNameOverride().isBlank()
            ? s.getStoreName() : tpl.getCompanyNameOverride();
        com.itextpdf.text.Paragraph companyPara =
            new com.itextpdf.text.Paragraph(company, titleFont);
        companyPara.setAlignment(com.itextpdf.text.Element.ALIGN_LEFT);
        doc.add(companyPara);

        if (!tpl.getTagline().isBlank()) {
            com.itextpdf.text.Paragraph tagline =
                new com.itextpdf.text.Paragraph(tpl.getTagline(), subFont);
            doc.add(tagline);
        }

        // ── Report title ──────────────────────────────────────────────────────
        com.itextpdf.text.Font rptTitleFont =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 13,
                com.itextpdf.text.Font.BOLD);
        com.itextpdf.text.Paragraph rptTitle =
            new com.itextpdf.text.Paragraph(
                (String) reportTypeCombo.getSelectedItem() + " Report",
                rptTitleFont);
        rptTitle.setSpacingBefore(6);
        doc.add(rptTitle);

        // ── Period + date generated ───────────────────────────────────────────
        if (tpl.isShowPeriod()) {
            doc.add(new com.itextpdf.text.Paragraph(
                "Period: " + getDate(fromDateSpinner)
                + "  →  " + getDate(toDateSpinner)
                + "   |   Currency: KES",
                metaFont));
        }
        if (tpl.isShowDateGenerated()) {
            doc.add(new com.itextpdf.text.Paragraph(
                "Generated: " + java.time.LocalDateTime.now()
                    .format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm")),
                metaFont));
        }

        doc.add(new com.itextpdf.text.Paragraph(" ")); // spacer

        // ── Table ─────────────────────────────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable pdfTable =
            new com.itextpdf.text.pdf.PdfPTable(m.getColumnCount());
        pdfTable.setWidthPercentage(100);
        pdfTable.setSpacingBefore(4);

        // Header row
        for (int c = 0; c < m.getColumnCount(); c++) {
            com.itextpdf.text.pdf.PdfPCell cell =
                new com.itextpdf.text.pdf.PdfPCell(
                    new com.itextpdf.text.Phrase(m.getColumnName(c), hdrFont));
            cell.setBackgroundColor(hdrBg);
            cell.setPadding(5);
            cell.setBorderColor(com.itextpdf.text.BaseColor.WHITE);
            pdfTable.addCell(cell);
        }

        // Data rows + column totals accumulator
        double[] totals = new double[m.getColumnCount()];
        boolean[] isNumeric = new boolean[m.getColumnCount()];
        Arrays.fill(isNumeric, true);

        for (int r = 0; r < m.getRowCount(); r++) {
            com.itextpdf.text.BaseColor rowBg =
                (tpl.isAlternateRowShading() && r % 2 == 1)
                    ? accent
                    : com.itextpdf.text.BaseColor.WHITE;

            for (int c = 0; c < m.getColumnCount(); c++) {
                Object val   = m.getValueAt(r, c);
                String text  = val == null ? "" : val.toString();
                com.itextpdf.text.pdf.PdfPCell cell =
                    new com.itextpdf.text.pdf.PdfPCell(
                        new com.itextpdf.text.Phrase(text, bodyFont));
                cell.setBackgroundColor(rowBg);
                cell.setPadding(4);
                cell.setBorderColor(new com.itextpdf.text.BaseColor(220, 220, 220));
                if (c > 0) cell.setHorizontalAlignment(
                    com.itextpdf.text.Element.ALIGN_RIGHT);
                pdfTable.addCell(cell);

                try {
                    totals[c] += Double.parseDouble(text.replace(",", ""));
                } catch (NumberFormatException ex) {
                    isNumeric[c] = false;
                }
            }
        }

        // Totals row
        if (tpl.isShowTotalsRow()) {
            for (int c = 0; c < m.getColumnCount(); c++) {
                String txt = (c == 0) ? "TOTAL"
                    : (isNumeric[c] ? String.format("%,.2f", totals[c]) : "");
                com.itextpdf.text.pdf.PdfPCell cell =
                    new com.itextpdf.text.pdf.PdfPCell(
                        new com.itextpdf.text.Phrase(txt, totFont));
                cell.setBackgroundColor(totBg);
                cell.setPadding(5);
                cell.setBorderColor(com.itextpdf.text.BaseColor.WHITE);
                if (c > 0) cell.setHorizontalAlignment(
                    com.itextpdf.text.Element.ALIGN_RIGHT);
                pdfTable.addCell(cell);
            }
        }

        doc.add(pdfTable);

        // ── Footer ────────────────────────────────────────────────────────────
        if (!tpl.getFooterText().isBlank()) {
            com.itextpdf.text.Font footerFont =
                new com.itextpdf.text.Font(
                    com.itextpdf.text.Font.FontFamily.HELVETICA, 8,
                    com.itextpdf.text.Font.ITALIC,
                    com.itextpdf.text.BaseColor.GRAY);
            com.itextpdf.text.Paragraph footer =
                new com.itextpdf.text.Paragraph(tpl.getFooterText(), footerFont);
            footer.setSpacingBefore(10);
            doc.add(footer);
        }

        // ── Watermark ─────────────────────────────────────────────────────────
        if (!tpl.getWatermarkText().isBlank()) {
            com.itextpdf.text.pdf.PdfContentByte cb =
                writer.getDirectContentUnder();
            cb.saveState();
            com.itextpdf.text.pdf.PdfGState gs =
                new com.itextpdf.text.pdf.PdfGState();
            gs.setFillOpacity(0.12f);
            cb.setGState(gs);
            cb.beginText();
            com.itextpdf.text.pdf.BaseFont bf =
                com.itextpdf.text.pdf.BaseFont.createFont(
                    com.itextpdf.text.pdf.BaseFont.HELVETICA_BOLD,
                    com.itextpdf.text.pdf.BaseFont.WINANSI, false);
            cb.setFontAndSize(bf, 60);
            cb.setColorFill(com.itextpdf.text.BaseColor.BLACK);
            cb.showTextAligned(
                com.itextpdf.text.Element.ALIGN_CENTER,
                tpl.getWatermarkText(),
                (doc.left() + doc.right()) / 2,
                (doc.bottom() + doc.top()) / 2,
                45);
            cb.endText();
            cb.restoreState();
        }

        doc.close();
    }

    private static com.itextpdf.text.BaseColor toBase(java.awt.Color c) {
        return new com.itextpdf.text.BaseColor(c.getRed(), c.getGreen(), c.getBlue());
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Excel Export — uses active ReportTemplate for header styling
    // ─────────────────────────────────────────────────────────────────────────

    private void exportExcel() {
        if (resultTable.getRowCount() == 0) {
            JOptionPane.showMessageDialog(this,
                "Generate a report first, then export.");
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Save Excel Report");
        chooser.setSelectedFile(new File(safeFileName() + ".xlsx"));
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
            "Excel workbook", "xlsx"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;

        File dest = chooser.getSelectedFile();
        if (!dest.getName().endsWith(".xlsx"))
            dest = new File(dest.getAbsolutePath() + ".xlsx");

        final File finalDest = dest;
        final ReportTemplate tpl = activeTemplate;

        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                AppSettings s = loadSettings();
                writeExcel(finalDest, tpl, s);
                return null;
            }
            @Override protected void done() {
                setCursor(Cursor.getDefaultCursor());
                try {
                    get();
                    JOptionPane.showMessageDialog(ReportsPanel.this,
                        "Excel exported:\n" + finalDest.getAbsolutePath(),
                        "Export Complete", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(ReportsPanel.this,
                        "Excel export failed:\n" + ex.getMessage(),
                        "Export Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    @SuppressWarnings("resource")
    private void writeExcel(File dest, ReportTemplate tpl, AppSettings s) throws Exception {
        javax.swing.table.TableModel m = resultTable.getModel();

        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb =
                 new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {

            org.apache.poi.ss.usermodel.Sheet sheet =
                wb.createSheet((String) reportTypeCombo.getSelectedItem());

            // ── Header colour from template ───────────────────────────────────
            java.awt.Color hdrBgAWT  = ReportTemplate.parseHex(tpl.getHeaderBgHex());
            java.awt.Color hdrFgAWT  = ReportTemplate.parseHex(tpl.getHeaderFgHex());
            java.awt.Color accentAWT = ReportTemplate.parseHex(tpl.getAccentHex());
            java.awt.Color totBgAWT  = ReportTemplate.parseHex(tpl.getTotalsRowBgHex());
            java.awt.Color totFgAWT  = ReportTemplate.parseHex(tpl.getTotalsRowFgHex());

            org.apache.poi.xssf.usermodel.XSSFCellStyle hdrStyle =
                (org.apache.poi.xssf.usermodel.XSSFCellStyle) wb.createCellStyle();
            hdrStyle.setFillForegroundColor(toXssf(wb, hdrBgAWT));
            hdrStyle.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
            hdrStyle.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.CENTER);
            hdrStyle.setBorderBottom(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            org.apache.poi.ss.usermodel.Font hdrFont = wb.createFont();
            hdrFont.setBold(true);
            hdrFont.setFontHeightInPoints((short) Math.round(tpl.getHeaderFontSize()));
            hdrFont.setColor(toXssfFont(hdrFgAWT));
            hdrStyle.setFont(hdrFont);

            org.apache.poi.xssf.usermodel.XSSFCellStyle bodyStyle =
                (org.apache.poi.xssf.usermodel.XSSFCellStyle) wb.createCellStyle();
            org.apache.poi.ss.usermodel.Font bodyFont = wb.createFont();
            bodyFont.setBold(tpl.isBodyBold());
            bodyFont.setFontHeightInPoints((short) Math.round(tpl.getBodyFontSize()));
            bodyStyle.setFont(bodyFont);

            org.apache.poi.xssf.usermodel.XSSFCellStyle altStyle =
                (org.apache.poi.xssf.usermodel.XSSFCellStyle) wb.createCellStyle();
            altStyle.setFillForegroundColor(toXssf(wb, accentAWT));
            altStyle.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
            altStyle.setFont(bodyFont);

            org.apache.poi.xssf.usermodel.XSSFCellStyle totStyle =
                (org.apache.poi.xssf.usermodel.XSSFCellStyle) wb.createCellStyle();
            totStyle.setFillForegroundColor(toXssf(wb, totBgAWT));
            totStyle.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
            org.apache.poi.ss.usermodel.Font totFont = wb.createFont();
            totFont.setBold(true);
            totFont.setColor(toXssfFont(totFgAWT));
            totFont.setFontHeightInPoints((short) Math.round(tpl.getBodyFontSize()));
            totStyle.setFont(totFont);

            // ── Meta rows (company, period) ───────────────────────────────────
            int rowIdx = 0;

            String company = tpl.getCompanyNameOverride().isBlank()
                ? s.getStoreName() : tpl.getCompanyNameOverride();
            org.apache.poi.ss.usermodel.Row metaRow = sheet.createRow(rowIdx++);
            org.apache.poi.ss.usermodel.Cell metaCell = metaRow.createCell(0);
            metaCell.setCellValue(company);
            org.apache.poi.ss.usermodel.Font titleFont = wb.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) Math.round(tpl.getTitleFontSize()));
            org.apache.poi.ss.usermodel.CellStyle titleStyle = wb.createCellStyle();
            titleStyle.setFont(titleFont);
            metaCell.setCellStyle(titleStyle);

            if (!tpl.getTagline().isBlank()) {
                sheet.createRow(rowIdx++).createCell(0).setCellValue(tpl.getTagline());
            }
            sheet.createRow(rowIdx++).createCell(0)
                .setCellValue((String) reportTypeCombo.getSelectedItem() + " Report");
            if (tpl.isShowPeriod()) {
                sheet.createRow(rowIdx++).createCell(0)
                    .setCellValue("Period: " + getDate(fromDateSpinner)
                        + " → " + getDate(toDateSpinner) + "  |  Currency: KES");
            }
            if (tpl.isShowDateGenerated()) {
                sheet.createRow(rowIdx++).createCell(0)
                    .setCellValue("Generated: " + java.time.LocalDateTime.now()
                        .format(DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm")));
            }
            rowIdx++; // blank spacer row

            // ── Column headers ────────────────────────────────────────────────
            org.apache.poi.ss.usermodel.Row header = sheet.createRow(rowIdx++);
            for (int c = 0; c < m.getColumnCount(); c++) {
                org.apache.poi.ss.usermodel.Cell cell = header.createCell(c);
                cell.setCellValue(m.getColumnName(c));
                cell.setCellStyle(hdrStyle);
            }

            // ── Data rows ─────────────────────────────────────────────────────
            double[] totals   = new double[m.getColumnCount()];
            boolean[] isNum   = new boolean[m.getColumnCount()];
            Arrays.fill(isNum, true);

            for (int r = 0; r < m.getRowCount(); r++) {
                boolean shade = tpl.isAlternateRowShading() && r % 2 == 1;
                org.apache.poi.ss.usermodel.Row row = sheet.createRow(rowIdx++);
                for (int c = 0; c < m.getColumnCount(); c++) {
                    Object val  = m.getValueAt(r, c);
                    String text = val == null ? "" : val.toString();
                    org.apache.poi.ss.usermodel.Cell cell = row.createCell(c);
                    cell.setCellStyle(shade ? altStyle : bodyStyle);
                    try {
                        double d = Double.parseDouble(text.replace(",", ""));
                        cell.setCellValue(d);
                        totals[c] += d;
                    } catch (NumberFormatException ex) {
                        cell.setCellValue(text);
                        isNum[c] = false;
                    }
                }
            }

            // ── Totals row ────────────────────────────────────────────────────
            if (tpl.isShowTotalsRow()) {
                org.apache.poi.ss.usermodel.Row totRow = sheet.createRow(rowIdx++);
                for (int c = 0; c < m.getColumnCount(); c++) {
                    org.apache.poi.ss.usermodel.Cell cell = totRow.createCell(c);
                    cell.setCellStyle(totStyle);
                    if (c == 0) cell.setCellValue("TOTAL");
                    else if (isNum[c]) cell.setCellValue(totals[c]);
                }
            }

            // ── Footer ────────────────────────────────────────────────────────
            if (!tpl.getFooterText().isBlank()) {
                rowIdx++;
                sheet.createRow(rowIdx).createCell(0)
                    .setCellValue(tpl.getFooterText());
            }

            // Auto-size columns
            for (int c = 0; c < m.getColumnCount(); c++) sheet.autoSizeColumn(c);

            // ── Watermark note (in a comment on A1) ───────────────────────────
            if (!tpl.getWatermarkText().isBlank()) {
                org.apache.poi.ss.usermodel.Drawing<?> drawing = sheet.createDrawingPatriarch();
                org.apache.poi.ss.usermodel.ClientAnchor anchor = wb.getCreationHelper()
                    .createClientAnchor();
                anchor.setCol1(0); anchor.setRow1(0);
                anchor.setCol2(3); anchor.setRow2(3);
                org.apache.poi.ss.usermodel.Comment comment =
                    drawing.createCellComment(anchor);
                comment.setString(wb.getCreationHelper()
                    .createRichTextString(tpl.getWatermarkText()));
                sheet.getRow(0).getCell(0).setCellComment(comment);
            }

            try (java.io.FileOutputStream fos = new java.io.FileOutputStream(dest)) {
                wb.write(fos);
            }
        }
    }

    private static org.apache.poi.xssf.usermodel.XSSFColor toXssf(
            org.apache.poi.xssf.usermodel.XSSFWorkbook wb, java.awt.Color c) {
        return new org.apache.poi.xssf.usermodel.XSSFColor(c, null);
    }

    private static short toXssfFont(java.awt.Color c) {
        // POI indexed colour — best effort; white/black mapped exactly
        if (c.equals(java.awt.Color.WHITE))  return org.apache.poi.ss.usermodel.IndexedColors.WHITE.getIndex();
        if (c.equals(java.awt.Color.BLACK))  return org.apache.poi.ss.usermodel.IndexedColors.BLACK.getIndex();
        return org.apache.poi.ss.usermodel.IndexedColors.AUTOMATIC.getIndex();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Print
    // ─────────────────────────────────────────────────────────────────────────

    private void printReport() {
        try {
            resultTable.print(JTable.PrintMode.FIT_WIDTH,
                new java.text.MessageFormat(
                    (String) reportTypeCombo.getSelectedItem() + " Report"),
                new java.text.MessageFormat("Page {0}"));
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Print failed: " + e.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Helpers
    // ─────────────────────────────────────────────────────────────────────────

    private JSpinner createDateSpinner(LocalDate defaultDate) {
        SpinnerDateModel model = new SpinnerDateModel();
        Calendar cal = Calendar.getInstance();
        cal.set(defaultDate.getYear(), defaultDate.getMonthValue() - 1,
            defaultDate.getDayOfMonth());
        model.setValue(cal.getTime());
        JSpinner spinner = new JSpinner(model);
        JSpinner.DateEditor editor = new JSpinner.DateEditor(spinner, "dd/MM/yyyy");
        spinner.setEditor(editor);
        spinner.setPreferredSize(new Dimension(120, 36));
        return spinner;
    }

    private LocalDate getDate(JSpinner spinner) {
        java.util.Date d = (java.util.Date) spinner.getValue();
        return d.toInstant().atZone(java.time.ZoneId.systemDefault()).toLocalDate();
    }

    private String safeFileName() {
        String report = ((String) reportTypeCombo.getSelectedItem())
            .toLowerCase().replace(" ", "_");
        String date = LocalDate.now().toString();
        return report + "_" + date;
    }

    private AppSettings loadSettings() {
        try { return new SettingsRepository().load(); }
        catch (Exception e) { return new AppSettings(); }
    }
}
