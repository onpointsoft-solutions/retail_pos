package com.retailpos.view;

import com.retailpos.model.AppSettings;
import com.retailpos.model.Sale;
import com.retailpos.repository.SettingsRepository;
import com.retailpos.service.PrintService;
import com.retailpos.ui.Icons;
import com.retailpos.ui.RetailThemeManager;
import com.retailpos.util.AuditLogger;
import com.retailpos.service.AuthService;

import javax.swing.*;
import javax.swing.border.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Receipt Customiser Panel — a split-pane Settings tab that lets the operator
 * control every field on the printed receipt and see an instant live preview.
 *
 * Left side:  all controls (grouped into sections)
 * Right side: ReceiptPreview panel that re-renders on every change
 */
public class ReceiptCustomizerPanel extends JPanel {

    private final SettingsRepository settingsRepo = new SettingsRepository();
    private AppSettings settings;

    // ── Controls ──────────────────────────────────────────────────────────────
    // Branding
    private JTextField kraField, line1Field, line2Field, websiteField;
    // Toggles
    private JCheckBox  autoPrintCb, showCustomerCb, showLoyaltyCb,
                       showVatCb, showQrCb, showBarcodeCb, showCashierCb;
    // Trailing lines
    private JSpinner   trailingSpinner;

    // Preview
    private ReceiptPreview preview;

    // ─────────────────────────────────────────────────────────────────────────

    public ReceiptCustomizerPanel() {
        setLayout(new BorderLayout(0, 0));
        setBackground(RetailThemeManager.SURFACE);
        loadSettings();
        buildUI();
    }

    private void loadSettings() {
        try { settings = settingsRepo.load(); }
        catch (Exception e) { settings = new AppSettings(); }
    }

    /** Called by SettingsPanel.saveSettings() so the customiser fields are persisted. */
    public void applyToSettings(AppSettings target) {
        target.setKraPin(kraField.getText().trim());
        target.setReceiptCustomLine1(line1Field.getText().trim());
        target.setReceiptCustomLine2(line2Field.getText().trim());
        target.setReceiptWebsite(websiteField.getText().trim());
        target.setAutoPrintReceipt(autoPrintCb.isSelected());
        target.setShowCustomerOnReceipt(showCustomerCb.isSelected());
        target.setShowLoyaltyOnReceipt(showLoyaltyCb.isSelected());
        target.setShowVatOnReceipt(showVatCb.isSelected());
        target.setShowQrOnReceipt(showQrCb.isSelected());
        target.setShowBarcodeOnReceipt(showBarcodeCb.isSelected());
        target.setShowCashierOnReceipt(showCashierCb.isSelected());
        target.setReceiptTrailingLines((int) trailingSpinner.getValue());
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  UI construction
    // ─────────────────────────────────────────────────────────────────────────

    private void buildUI() {
        preview = new ReceiptPreview();

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
            buildControlPanel(), buildPreviewPanel());
        split.setDividerLocation(420);
        split.setDividerSize(5);
        split.setBorder(null);
        split.setResizeWeight(0.5);
        add(split, BorderLayout.CENTER);
    }

    // ── Left: controls ────────────────────────────────────────────────────────

    private JScrollPane buildControlPanel() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(RetailThemeManager.SURFACE);
        p.setBorder(new EmptyBorder(16, 16, 16, 12));

        // ── Auto-print ────────────────────────────────────────────────────────
        p.add(sectionLabel("Printing"));
        autoPrintCb = check("Automatically print receipt after each sale");
        autoPrintCb.setSelected(settings.isAutoPrintReceipt());
        p.add(autoPrintCb); p.add(gap());

        // ── Business identity ─────────────────────────────────────────────────
        p.add(sectionLabel("Business Identity on Receipt"));
        p.add(fieldRow("KRA PIN / VAT Registration Number:", kraField = field()));
        kraField.setText(settings.getKraPin());
        p.add(fieldRow("Custom Line 1 (e.g. 'All Sales Final'):", line1Field = field()));
        line1Field.setText(settings.getReceiptCustomLine1());
        p.add(fieldRow("Custom Line 2:", line2Field = field()));
        line2Field.setText(settings.getReceiptCustomLine2());
        p.add(fieldRow("Website / Social Media:", websiteField = field()));
        websiteField.setText(settings.getReceiptWebsite()); p.add(gap());

        // ── Show / hide sections ──────────────────────────────────────────────
        p.add(sectionLabel("Show / Hide Sections"));
        showCashierCb  = check("Show cashier name");
        showCustomerCb = check("Show customer name and phone");
        showLoyaltyCb  = check("Show customer loyalty points balance");
        showVatCb      = check("Show VAT breakdown line");
        showQrCb       = check("Show QR code (receipt number)");
        showBarcodeCb  = check("Show barcode (receipt number)");

        showCashierCb.setSelected(settings.isShowCashierOnReceipt());
        showCustomerCb.setSelected(settings.isShowCustomerOnReceipt());
        showLoyaltyCb.setSelected(settings.isShowLoyaltyOnReceipt());
        showVatCb.setSelected(settings.isShowVatOnReceipt());
        showQrCb.setSelected(settings.isShowQrOnReceipt());
        showBarcodeCb.setSelected(settings.isShowBarcodeOnReceipt());

        p.add(showCashierCb); p.add(showCustomerCb); p.add(showLoyaltyCb);
        p.add(showVatCb);     p.add(showQrCb);        p.add(showBarcodeCb);
        p.add(gap());

        // ── Paper ─────────────────────────────────────────────────────────────
        p.add(sectionLabel("Paper Feed"));
        JPanel trailingRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        trailingRow.setOpaque(false);
        trailingRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel trailingLbl = new JLabel("Trailing blank lines (tear-off margin):");
        trailingLbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        trailingLbl.setForeground(RetailThemeManager.TEXT_MUTED);
        trailingSpinner = new JSpinner(new SpinnerNumberModel(
            settings.getReceiptTrailingLines(), 0, 10, 1));
        trailingSpinner.setPreferredSize(new Dimension(64, 32));
        trailingRow.add(trailingLbl); trailingRow.add(trailingSpinner);
        p.add(trailingRow); p.add(gap());

        // ── Save button ───────────────────────────────────────────────────────
        JButton saveBtn = RetailThemeManager.primaryButton("Save Receipt Settings", "save");
        saveBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        saveBtn.addActionListener(e -> saveReceiptSettings());
        p.add(saveBtn);
        p.add(Box.createVerticalGlue());

        // Wire all controls to refresh the preview on every change
        DocumentListener dl = previewTrigger();
        for (JTextField tf : new JTextField[]{kraField, line1Field, line2Field, websiteField})
            tf.getDocument().addDocumentListener(dl);
        for (JCheckBox cb : new JCheckBox[]{autoPrintCb, showCashierCb, showCustomerCb,
                showLoyaltyCb, showVatCb, showQrCb, showBarcodeCb})
            cb.addActionListener(e -> refreshPreview());
        trailingSpinner.addChangeListener(e -> refreshPreview());

        JScrollPane scroll = new JScrollPane(p);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    // ── Right: live preview ───────────────────────────────────────────────────

    private JPanel buildPreviewPanel() {
        JPanel wrapper = new JPanel(new BorderLayout(0, 8));
        wrapper.setBackground(new Color(230, 232, 238));
        wrapper.setBorder(new CompoundBorder(
            new MatteBorder(0, 1, 0, 0, RetailThemeManager.BORDER),
            new EmptyBorder(12, 12, 12, 12)));

        JLabel title = new JLabel("Live Preview");
        title.setFont(new Font("Segoe UI", Font.BOLD, 13));
        title.setForeground(RetailThemeManager.TEXT);
        wrapper.add(title, BorderLayout.NORTH);

        JScrollPane scroll = new JScrollPane(preview);
        scroll.setBorder(BorderFactory.createLineBorder(RetailThemeManager.BORDER, 1));
        scroll.setBackground(new Color(230, 232, 238));
        wrapper.add(scroll, BorderLayout.CENTER);

        JLabel hint = new JLabel("Preview is approximate. Actual thermal output depends on printer.");
        hint.setFont(new Font("Segoe UI", Font.ITALIC, 10));
        hint.setForeground(RetailThemeManager.TEXT_MUTED);
        wrapper.add(hint, BorderLayout.SOUTH);

        // Initial render
        refreshPreview();
        return wrapper;
    }

    // ── Save ──────────────────────────────────────────────────────────────────

    private void saveReceiptSettings() {
        try {
            loadSettings(); // reload fresh copy first
            applyToSettings(settings);
            settingsRepo.save(settings);
            try {
                AuditLogger.log(
                    AuthService.getInstance().getCurrentUser().getId(),
                    AuditLogger.SETTINGS_CHANGED, null, "Receipt settings updated");
            } catch (Exception ignored) {}
            JOptionPane.showMessageDialog(this,
                "Receipt settings saved.", "Saved", JOptionPane.INFORMATION_MESSAGE);
            refreshPreview();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this,
                "Save failed: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    // ── Preview refresh ───────────────────────────────────────────────────────

    private void refreshPreview() {
        AppSettings snap = buildSnapshot();
        preview.setSettings(snap);
    }

    /** Builds a transient AppSettings snapshot from the current control state. */
    private AppSettings buildSnapshot() {
        // Start from persisted settings so store name, address, phone, logo are included
        AppSettings snap = new AppSettings();
        try { snap = settingsRepo.load(); } catch (Exception ignored) {}
        snap.setKraPin(kraField.getText().trim());
        snap.setReceiptCustomLine1(line1Field.getText().trim());
        snap.setReceiptCustomLine2(line2Field.getText().trim());
        snap.setReceiptWebsite(websiteField.getText().trim());
        snap.setShowCashierOnReceipt(showCashierCb.isSelected());
        snap.setShowCustomerOnReceipt(showCustomerCb.isSelected());
        snap.setShowLoyaltyOnReceipt(showLoyaltyCb.isSelected());
        snap.setShowVatOnReceipt(showVatCb.isSelected());
        snap.setShowQrOnReceipt(showQrCb.isSelected());
        snap.setShowBarcodeOnReceipt(showBarcodeCb.isSelected());
        snap.setReceiptTrailingLines((int) trailingSpinner.getValue());
        return snap;
    }

    private DocumentListener previewTrigger() {
        return new DocumentListener() {
            public void insertUpdate(DocumentEvent e)  { refreshPreview(); }
            public void removeUpdate(DocumentEvent e)  { refreshPreview(); }
            public void changedUpdate(DocumentEvent e) {}
        };
    }

    // ── UI helpers ────────────────────────────────────────────────────────────

    private JLabel sectionLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.BOLD, 12));
        l.setForeground(RetailThemeManager.PRIMARY);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        l.setBorder(new EmptyBorder(10, 0, 2, 0));
        return l;
    }

    private JTextField field() {
        JTextField f = RetailThemeManager.styledField();
        f.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        f.setAlignmentX(Component.LEFT_ALIGNMENT);
        return f;
    }

    private JPanel fieldRow(String labelText, JTextField field) {
        JPanel row = new JPanel(new BorderLayout(4, 0));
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

    private Component gap() { return Box.createVerticalStrut(5); }

    private JCheckBox check(String label) {
        JCheckBox cb = new JCheckBox(label);
        cb.setOpaque(false);
        cb.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        cb.setForeground(RetailThemeManager.TEXT);
        cb.setAlignmentX(Component.LEFT_ALIGNMENT);
        return cb;
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  ReceiptPreview — Swing-painted miniature receipt
    // ═════════════════════════════════════════════════════════════════════════

    static class ReceiptPreview extends JPanel {

        private AppSettings settings;

        // Sample sale data
        private static final String[][] SAMPLE_ITEMS = {
            {"Unga Sembe 2kg",    "2", "110.00", "220.00"},
            {"Cooking Oil 1L",    "1", "175.00", "175.00"},
            {"Coca-Cola 500ml",   "3",  "55.00", "165.00"},
            {"Omo Detergent 400g","1",  "90.00",  "90.00"},
        };
        private static final double SUBTOTAL  = 650.00;
        private static final double DISCOUNT  =  50.00;
        private static final double TAX       =  96.00;
        private static final double TOTAL     = 696.00;

        ReceiptPreview() {
            setBackground(Color.WHITE);
            setPreferredSize(new Dimension(280, 600));
        }

        void setSettings(AppSettings s) {
            this.settings = s;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (settings == null) return;

            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,     RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int W   = getWidth();
            int pad = 14;
            int y   = 14;
            int lh  = 14;

            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, W, getHeight());

            Font bold   = new Font("Monospaced", Font.BOLD,  8);
            Font normal = new Font("Monospaced", Font.PLAIN, 8);
            int cols    = (W - pad * 2) / 6;   // approximate chars per line

            // ── Logo placeholder ──────────────────────────────────────────────
            if (settings.getLogoPath() != null && !settings.getLogoPath().isBlank()) {
                try {
                    Image img = javax.imageio.ImageIO.read(new java.io.File(settings.getLogoPath()));
                    if (img != null) {
                        g2.drawImage(img, pad, y, W - pad * 2, 30, null);
                        y += 36;
                    }
                } catch (Exception ignored) {
                    g2.setColor(new Color(210, 218, 230));
                    g2.fillRoundRect(pad, y, W - pad * 2, 24, 4, 4);
                    g2.setColor(Color.GRAY);
                    g2.setFont(new Font("Segoe UI", Font.PLAIN, 7));
                    g2.drawString("LOGO", W/2 - 12, y + 15);
                    y += 30;
                }
            }

            // ── Header ────────────────────────────────────────────────────────
            g2.setFont(bold); g2.setColor(Color.BLACK);
            String name = settings.getStoreName();
            g2.drawString(center(name, cols), pad, y); y += lh;
            g2.setFont(normal);
            if (!settings.getStoreAddress().isBlank()) {
                g2.drawString(center(settings.getStoreAddress(), cols), pad, y); y += lh; }
            if (!settings.getStorePhone().isBlank()) {
                g2.drawString(center("Tel: " + settings.getStorePhone(), cols), pad, y); y += lh; }
            if (!settings.getKraPin().isBlank()) {
                g2.drawString(center("KRA PIN: " + settings.getKraPin(), cols), pad, y); y += lh; }
            if (!settings.getReceiptCustomLine1().isBlank()) {
                g2.drawString(center(settings.getReceiptCustomLine1(), cols), pad, y); y += lh; }
            if (!settings.getReceiptCustomLine2().isBlank()) {
                g2.drawString(center(settings.getReceiptCustomLine2(), cols), pad, y); y += lh; }

            g2.setColor(Color.LIGHT_GRAY);
            g2.fillRect(pad, y, W - pad * 2, 1); y += 5;
            g2.setColor(Color.BLACK);

            // ── Receipt info ──────────────────────────────────────────────────
            g2.setFont(bold); g2.drawString("RECEIPT", pad, y); y += lh; g2.setFont(normal);
            g2.drawString("Receipt#: RCP-20260823-0042", pad, y); y += lh;
            g2.drawString("Date:  23 Aug 2026 14:35", pad, y); y += lh;
            if (settings.isShowCashierOnReceipt()) {
                g2.drawString("Cashier: Alice Wanjiku", pad, y); y += lh; }
            if (settings.isShowCustomerOnReceipt()) {
                g2.drawString("Customer: James Mwangi", pad, y); y += lh;
                g2.drawString("Phone: 0712100001", pad, y); y += lh;
            }

            g2.setColor(Color.LIGHT_GRAY);
            g2.fillRect(pad, y, W - pad * 2, 1); y += 5;
            g2.setColor(Color.BLACK);

            // ── Items ─────────────────────────────────────────────────────────
            g2.setFont(normal);
            for (String[] item : SAMPLE_ITEMS) {
                g2.drawString(PrintService.truncate(item[0], cols - 2), pad, y); y += lh;
                String qty = item[1] + " x " + item[2];
                String tot = item[3];
                int p2 = cols - qty.length() - tot.length();
                g2.drawString(qty + PrintService.repeat(" ", Math.max(1, p2)) + tot,
                    pad, y); y += lh;
            }

            g2.setColor(Color.LIGHT_GRAY);
            g2.fillRect(pad, y, W - pad * 2, 1); y += 5;
            g2.setColor(Color.BLACK);

            // ── Totals ────────────────────────────────────────────────────────
            g2.setFont(normal);
            g2.drawString(PrintService.padded("Subtotal:", PrintService.fmt(SUBTOTAL), cols), pad, y); y += lh;
            g2.drawString(PrintService.padded("Discount:", "-" + PrintService.fmt(DISCOUNT), cols), pad, y); y += lh;
            if (settings.isShowVatOnReceipt()) {
                g2.drawString(PrintService.padded("VAT (16%):", PrintService.fmt(TAX), cols), pad, y); y += lh; }
            g2.setFont(bold);
            g2.drawString(PrintService.padded("TOTAL KES:", PrintService.fmt(TOTAL), cols), pad, y); y += lh;
            g2.setFont(normal);
            g2.drawString(PrintService.padded("Payment:", "MPESA", cols), pad, y); y += lh;
            g2.drawString("Ref: QAB823417XY", pad, y); y += lh;

            // ── Loyalty ───────────────────────────────────────────────────────
            if (settings.isShowLoyaltyOnReceipt()) {
                g2.setColor(new Color(80, 80, 80));
                g2.drawString(PrintService.center("Loyalty Points: 320 pts", cols), pad, y); y += lh;
                g2.setColor(Color.BLACK);
            }

            g2.setColor(Color.LIGHT_GRAY);
            g2.fillRect(pad, y, W - pad * 2, 1); y += 5;
            g2.setColor(Color.BLACK);

            // ── QR placeholder ────────────────────────────────────────────────
            if (settings.isShowQrOnReceipt()) {
                g2.setColor(new Color(210, 218, 230));
                int qrSize = 40;
                int qrX = (W - qrSize) / 2;
                g2.fillRect(qrX, y, qrSize, qrSize);
                g2.setColor(Color.GRAY);
                g2.setFont(new Font("Segoe UI", Font.PLAIN, 6));
                g2.drawString("QR", qrX + qrSize/2 - 4, y + qrSize/2 + 3);
                y += qrSize + 4;
            }

            // ── Barcode placeholder ───────────────────────────────────────────
            if (settings.isShowBarcodeOnReceipt()) {
                g2.setColor(new Color(210, 218, 230));
                g2.fillRect(pad, y, W - pad * 2, 16);
                g2.setColor(Color.GRAY);
                g2.setFont(new Font("Segoe UI", Font.PLAIN, 6));
                g2.drawString("BARCODE", pad + 4, y + 11);
                y += 20;
            }

            // ── Footer ────────────────────────────────────────────────────────
            g2.setFont(normal); g2.setColor(new Color(80, 80, 80));
            if (!settings.getStoreFooter().isBlank()) {
                g2.drawString(PrintService.center(settings.getStoreFooter(), cols), pad, y); y += lh; }
            if (!settings.getReceiptWebsite().isBlank()) {
                g2.drawString(PrintService.center(settings.getReceiptWebsite(), cols), pad, y); y += lh; }

            // Trailing lines indicator
            int trailing = settings.getReceiptTrailingLines();
            if (trailing > 0) {
                g2.setColor(new Color(180, 190, 200));
                g2.setFont(new Font("Segoe UI", Font.ITALIC, 7));
                g2.drawString("↑  " + trailing + " blank line(s) for tear-off  ↑",
                    pad, y + lh * trailing / 2 + 4);
                y += lh * trailing;
            }

            g2.dispose();
            setPreferredSize(new Dimension(W, Math.max(600, y + 20)));
        }

        private static String center(String text, int cols) {
            return PrintService.center(text, cols);
        }
    }
}
