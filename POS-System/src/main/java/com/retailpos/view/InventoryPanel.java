package com.retailpos.view;

import com.retailpos.model.*;
import com.retailpos.repository.CategoryRepository;
import com.retailpos.repository.InventoryRepository;
import com.retailpos.service.AuthService;
import com.retailpos.service.InventoryService;
import com.retailpos.service.ProductService;
import com.retailpos.service.ReportService;
import com.retailpos.ui.Icons;
import com.retailpos.ui.C5Fonts;
import com.retailpos.ui.RetailThemeManager;
import com.retailpos.ui.C5Fonts;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class InventoryPanel extends JPanel implements com.retailpos.ui.Refreshable {
    private DefaultTableModel movementsModel;
    private DefaultTableModel lowStockModel;
    private DefaultTableModel deadStockModel;   // ← Dead Stock (innovative feature)
    private SpinnerNumberModel deadStockThresholdModel;
    private final InventoryService inventoryService = InventoryService.getInstance();
    private final ProductService   productService   = ProductService.getInstance();
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public InventoryPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(16, 16, 16, 16));
        setBackground(RetailThemeManager.SURFACE);
        buildUI();
        loadData();
    }

    private void buildUI() {
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        toolbar.setOpaque(false);
        JButton adjBtn  = RetailThemeManager.primaryButton("Adjust Stock", "inventory");
        JButton damBtn  = RetailThemeManager.dangerButton("Record Damaged", "delete");
        JButton expBtn  = RetailThemeManager.secondaryButton("Record Expired");
        JButton refreshBtn = RetailThemeManager.secondaryButton("Refresh", "refresh");
        adjBtn.addActionListener(e -> showAdjustDialog());
        damBtn.addActionListener(e -> showDamagedDialog());
        expBtn.addActionListener(e -> showExpiredDialog());
        refreshBtn.addActionListener(e -> loadData());
        toolbar.add(adjBtn); toolbar.add(damBtn); toolbar.add(expBtn); toolbar.add(refreshBtn);
        add(toolbar, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(C5Fonts.interSemiBold(13));

        // Recent movements
        String[] movCols = {"Date", "Product", "Type", "Quantity", "Reason", "Batch#", "User"};
        movementsModel = new DefaultTableModel(movCols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable movTable = RetailThemeManager.styledTable(movementsModel);
        tabs.addTab("Recent Movements", RetailThemeManager.scroll(movTable));

        // Low stock
        String[] lsCols = {"Product", "SKU", "Current Stock", "Minimum Stock", "Deficit"};
        lowStockModel = new DefaultTableModel(lsCols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable lsTable = RetailThemeManager.styledTable(lowStockModel);
        tabs.addTab("Low Stock Alerts", RetailThemeManager.scroll(lsTable));

        // ── Dead Stock tab ────────────────────────────────────────────────────
        // Controls bar
        JPanel dsControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        dsControls.setOpaque(false);
        deadStockThresholdModel = new SpinnerNumberModel(60, 7, 365, 1);
        JSpinner thresholdSpinner = new JSpinner(deadStockThresholdModel);
        thresholdSpinner.setPreferredSize(new Dimension(70, 32));
        JLabel threshLbl = new JLabel("Days since last sale:");
        threshLbl.setFont(C5Fonts.inter(12));

        JButton findDeadBtn      = RetailThemeManager.primaryButton("Find Dead Stock", "inventory");
        JButton applyPricesBtn   = RetailThemeManager.secondaryButton("Apply Suggested Prices");
        JButton clearanceCatBtn  = RetailThemeManager.secondaryButton("Create Clearance Category");
        JButton exportDeadBtn    = RetailThemeManager.secondaryButton("Export Excel", "save");

        findDeadBtn.addActionListener(e ->
            loadDeadStock((int) deadStockThresholdModel.getValue()));
        applyPricesBtn.addActionListener(e -> applyLiquidationPrices());
        clearanceCatBtn.addActionListener(e -> createClearanceCategory());
        exportDeadBtn.addActionListener(e -> exportDeadStockExcel());

        dsControls.add(threshLbl);
        dsControls.add(thresholdSpinner);
        dsControls.add(Box.createHorizontalStrut(8));
        dsControls.add(findDeadBtn);
        dsControls.add(applyPricesBtn);
        dsControls.add(clearanceCatBtn);
        dsControls.add(exportDeadBtn);

        // Dead stock table
        String[] dsCols = {
            "Product", "SKU", "Stock", "Last Sold", "Days Idle",
            "Holding Cost (KES)", "Suggested Price (KES)"
        };
        deadStockModel = new DefaultTableModel(dsCols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable dsTable = RetailThemeManager.styledTable(deadStockModel);
        dsTable.setDefaultRenderer(Object.class, new DeadStockRowRenderer());

        JPanel deadStockPanel = new JPanel(new BorderLayout(0, 0));
        deadStockPanel.setOpaque(false);
        deadStockPanel.add(dsControls, BorderLayout.NORTH);
        deadStockPanel.add(RetailThemeManager.scroll(dsTable), BorderLayout.CENTER);

        JLabel dsHint = new JLabel(
            "  Red rows = over 90 days idle. Suggested price = cost + 5% to recover holding cost.");
        dsHint.setFont(C5Fonts.inter(Font.ITALIC, 11));
        dsHint.setForeground(RetailThemeManager.TEXT_MUTED);
        deadStockPanel.add(dsHint, BorderLayout.SOUTH);

        tabs.addTab("Dead Stock", Icons.get("inventory", 14), deadStockPanel);

        add(tabs, BorderLayout.CENTER);
    }

    private void loadData() {
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                // Recent movements (last 200)
                List<InventoryMovement> movements = new InventoryRepository()
                    .findByDateRange(java.time.LocalDateTime.now().minusDays(30), java.time.LocalDateTime.now());
                SwingUtilities.invokeLater(() -> {
                    movementsModel.setRowCount(0);
                    for (InventoryMovement m : movements) {
                        movementsModel.addRow(new Object[]{
                            m.getCreatedAt() != null ? DT.format(m.getCreatedAt()) : "",
                            m.getProductName(), m.getType(), m.getQuantity(),
                            m.getReason(), m.getBatchNumber(), m.getUserId()
                        });
                    }
                });
                // Low stock
                List<Product> lowStock = productService.getLowStock();
                SwingUtilities.invokeLater(() -> {
                    lowStockModel.setRowCount(0);
                    for (Product p : lowStock) {
                        lowStockModel.addRow(new Object[]{
                            p.getName(), p.getSku(), p.getCurrentStock(),
                            p.getMinimumStock(), p.getMinimumStock() - p.getCurrentStock()
                        });
                    }
                });
                return null;
            }
            @Override protected void done() {}
        }.execute();
    }

    @Override public void refreshData() { loadData(); }
    @Override public int getRefreshIntervalSeconds() { return 60; }
    @Override public String getPanelDescription() { return "Inventory — stock movements"; }

    private void showAdjustDialog() {
        String productName = JOptionPane.showInputDialog(this, "Enter product name or SKU:");
        if (productName == null || productName.isBlank()) return;
        List<Product> results = productService.search(productName);
        if (results.isEmpty()) { JOptionPane.showMessageDialog(this, "Product not found"); return; }
        Product p = results.get(0);
        String qtyStr = JOptionPane.showInputDialog(this, "New stock quantity for '" + p.getName() + "' (current: " + p.getCurrentStock() + "):");
        if (qtyStr == null || qtyStr.isBlank()) return;
        String reason = JOptionPane.showInputDialog(this, "Reason for adjustment (required):");
        if (reason == null || reason.isBlank()) { JOptionPane.showMessageDialog(this, "Reason is required"); return; }
        try {
            int newQty = Integer.parseInt(qtyStr.trim());
            inventoryService.recordAdjustment(p.getId(), newQty, reason, AuthService.getInstance().getCurrentUser().getId());
            loadData(); JOptionPane.showMessageDialog(this, "Adjustment recorded successfully");
        } catch (NumberFormatException e) { JOptionPane.showMessageDialog(this, "Invalid quantity"); }
        catch (Exception e) { JOptionPane.showMessageDialog(this, "Error: " + e.getMessage()); }
    }

    private void showDamagedDialog() {
        String productName = JOptionPane.showInputDialog(this, "Enter product name or SKU:");
        if (productName == null || productName.isBlank()) return;
        List<Product> results = productService.search(productName);
        if (results.isEmpty()) { JOptionPane.showMessageDialog(this, "Product not found"); return; }
        Product p = results.get(0);
        String qtyStr = JOptionPane.showInputDialog(this, "Quantity of damaged units for '" + p.getName() + "':");
        if (qtyStr == null) return;
        try {
            int qty = Integer.parseInt(qtyStr.trim());
            inventoryService.recordDamaged(p.getId(), qty, AuthService.getInstance().getCurrentUser().getId());
            loadData(); JOptionPane.showMessageDialog(this, "Damaged goods recorded");
        } catch (NumberFormatException e) { JOptionPane.showMessageDialog(this, "Invalid quantity"); }
        catch (Exception e) { JOptionPane.showMessageDialog(this, "Error: " + e.getMessage()); }
    }

    private void showExpiredDialog() {
        String productName = JOptionPane.showInputDialog(this, "Enter product name or SKU:");
        if (productName == null || productName.isBlank()) return;
        List<Product> results = productService.search(productName);
        if (results.isEmpty()) { JOptionPane.showMessageDialog(this, "Product not found"); return; }
        Product p = results.get(0);
        String qtyStr = JOptionPane.showInputDialog(this, "Quantity of expired units for '" + p.getName() + "':");
        if (qtyStr == null) return;
        String batchNo = JOptionPane.showInputDialog(this, "Batch number (optional):");
        try {
            int qty = Integer.parseInt(qtyStr.trim());
            inventoryService.recordExpired(p.getId(), qty, batchNo, AuthService.getInstance().getCurrentUser().getId());
            loadData(); JOptionPane.showMessageDialog(this, "Expired goods recorded");
        } catch (NumberFormatException e) { JOptionPane.showMessageDialog(this, "Invalid quantity"); }
        catch (Exception e) { JOptionPane.showMessageDialog(this, "Error: " + e.getMessage()); }
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  DEAD STOCK DETECTOR — innovative feature
    // ─────────────────────────────────────────────────────────────────────────

    /** Loads dead stock products into the table using the configured threshold. */
    private void loadDeadStock(int days) {
        deadStockModel.setRowCount(0);
        new SwingWorker<List<Map<String, Object>>, Void>() {
            @Override protected List<Map<String, Object>> doInBackground() throws Exception {
                return ReportService.getInstance().getDeadStockProducts(days);
            }
            @Override protected void done() {
                try {
                    List<Map<String, Object>> rows = get();
                    for (Map<String, Object> r : rows) {
                        deadStockModel.addRow(new Object[]{
                            r.get("product_name"),
                            r.get("sku"),
                            r.get("current_stock"),
                            r.get("last_sold"),
                            r.get("days_since_last_sale"),
                            String.format("%.2f", ((Number) r.getOrDefault("holding_cost",   0)).doubleValue()),
                            String.format("%.2f", ((Number) r.getOrDefault("suggested_price",0)).doubleValue())
                        });
                    }
                    if (rows.isEmpty()) {
                        JOptionPane.showMessageDialog(InventoryPanel.this,
                            "No dead stock found for the last " + days + " days. 🎉",
                            "Dead Stock", JOptionPane.INFORMATION_MESSAGE);
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(InventoryPanel.this,
                        "Error loading dead stock: " + ex.getMessage());
                }
            }
        }.execute();
    }

    /**
     * Applies the suggested liquidation price to every product currently
     * shown in the dead stock table (buying_price × 1.05).
     */
    private void applyLiquidationPrices() {
        int rowCount = deadStockModel.getRowCount();
        if (rowCount == 0) {
            JOptionPane.showMessageDialog(this, "Run 'Find Dead Stock' first.");
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
            "Apply liquidation pricing to " + rowCount + " product(s)?\n" +
            "Each product's selling price will be set to cost + 5%.",
            "Apply Liquidation Prices", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) return;

        // Collect names so we can search for each product
        List<String> names = new ArrayList<>();
        for (int i = 0; i < rowCount; i++)
            names.add(String.valueOf(deadStockModel.getValueAt(i, 0)));

        // Collect suggested prices (column 6)
        List<Double> prices = new ArrayList<>();
        for (int i = 0; i < rowCount; i++) {
            try { prices.add(Double.parseDouble(String.valueOf(deadStockModel.getValueAt(i, 6)))); }
            catch (NumberFormatException e) { prices.add(0.0); }
        }

        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                int updated = 0;
                String userId = AuthService.getInstance().getCurrentUser().getId();
                for (int i = 0; i < names.size(); i++) {
                    double suggestedPrice = prices.get(i);
                    if (suggestedPrice <= 0) continue;
                    List<Product> found = productService.search(names.get(i));
                    for (Product p : found) {
                        if (p.getName().equalsIgnoreCase(names.get(i))) {
                            p.setSellingPrice(suggestedPrice);
                            productService.saveProduct(p, userId);
                            updated++;
                            break;
                        }
                    }
                }
                return updated;
            }
            @Override protected void done() {
                try {
                    int n = get();
                    JOptionPane.showMessageDialog(InventoryPanel.this,
                        "Liquidation prices applied to " + n + " product(s).\n" +
                        "They will appear on the sales screen at the new price.",
                        "Prices Updated", JOptionPane.INFORMATION_MESSAGE);
                    loadDeadStock((int) deadStockThresholdModel.getValue());
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(InventoryPanel.this,
                        "Apply prices failed: " + ex.getMessage());
                }
            }
        }.execute();
    }

    /**
     * Creates a "Clearance" category (if it doesn't already exist) and
     * assigns all products currently in the dead stock table to it,
     * making them filterable under the Clearance tab on the Sales screen.
     */
    private void createClearanceCategory() {
        int rowCount = deadStockModel.getRowCount();
        if (rowCount == 0) {
            JOptionPane.showMessageDialog(this, "Run 'Find Dead Stock' first.");
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
            "Move " + rowCount + " dead-stock product(s) to a 'Clearance' category?\n" +
            "They will appear under the Clearance filter on the Sales screen.",
            "Create Clearance Category", JOptionPane.YES_NO_OPTION);
        if (confirm != JOptionPane.YES_OPTION) return;

        List<String> names = new ArrayList<>();
        for (int i = 0; i < rowCount; i++)
            names.add(String.valueOf(deadStockModel.getValueAt(i, 0)));

        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                CategoryRepository catRepo = new CategoryRepository();

                // Find or create "Clearance" category
                Category clearance = catRepo.findAll().stream()
                    .filter(c -> "Clearance".equalsIgnoreCase(c.getName()))
                    .findFirst().orElse(null);

                if (clearance == null) {
                    clearance = new Category();
                    clearance.setId(UUID.randomUUID().toString());
                    clearance.setName("Clearance");
                    clearance.setDescription("Slow-moving items priced for quick sale");
                    catRepo.insert(clearance);
                }

                String clearanceId = clearance.getId();
                String userId = AuthService.getInstance().getCurrentUser().getId();
                int moved = 0;

                for (String name : names) {
                    List<Product> found = productService.search(name);
                    for (Product p : found) {
                        if (p.getName().equalsIgnoreCase(name)) {
                            p.setCategoryId(clearanceId);
                            productService.saveProduct(p, userId);
                            moved++;
                            break;
                        }
                    }
                }
                return moved;
            }
            @Override protected void done() {
                try {
                    int n = get();
                    JOptionPane.showMessageDialog(InventoryPanel.this,
                        n + " product(s) moved to 'Clearance' category.\n" +
                        "They are now filterable on the Sales screen under Clearance.",
                        "Clearance Category Created", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(InventoryPanel.this,
                        "Error: " + ex.getMessage());
                }
            }
        }.execute();
    }

    /** Exports the current dead stock table to an Excel file using Apache POI. */
    @SuppressWarnings("resource")
    private void exportDeadStockExcel() {
        if (deadStockModel.getRowCount() == 0) {
            JOptionPane.showMessageDialog(this, "Run 'Find Dead Stock' first.");
            return;
        }
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File("dead_stock_"
            + java.time.LocalDate.now() + ".xlsx"));
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
            "Excel Workbook", "xlsx"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        java.io.File file = chooser.getSelectedFile();

        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb =
                         new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
                    org.apache.poi.ss.usermodel.Sheet sheet = wb.createSheet("Dead Stock");

                    // Header row
                    org.apache.poi.ss.usermodel.Row hdr = sheet.createRow(0);
                    for (int c = 0; c < deadStockModel.getColumnCount(); c++)
                        hdr.createCell(c).setCellValue(deadStockModel.getColumnName(c));

                    // Data rows
                    for (int r = 0; r < deadStockModel.getRowCount(); r++) {
                        org.apache.poi.ss.usermodel.Row row = sheet.createRow(r + 1);
                        for (int c = 0; c < deadStockModel.getColumnCount(); c++) {
                            Object val = deadStockModel.getValueAt(r, c);
                            row.createCell(c).setCellValue(val != null ? val.toString() : "");
                        }
                    }
                    for (int c = 0; c < deadStockModel.getColumnCount(); c++)
                        sheet.autoSizeColumn(c);

                    try (java.io.FileOutputStream fos = new java.io.FileOutputStream(file)) {
                        wb.write(fos);
                    }
                }
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                    JOptionPane.showMessageDialog(InventoryPanel.this,
                        "Exported: " + file.getAbsolutePath(),
                        "Export Complete", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(InventoryPanel.this,
                        "Export failed: " + ex.getMessage());
                }
            }
        }.execute();
    }

    // ── Dead Stock row renderer ───────────────────────────────────────────────

    /**
     * Highlights rows orange when idle 61–90 days, red when > 90 days.
     * Column 6 (Suggested Price) always shown in orange to draw attention.
     */
    private static class DeadStockRowRenderer extends DefaultTableCellRenderer {
        private static final Color RED_BG    = new Color(254, 226, 226);
        private static final Color ORANGE_BG = new Color(255, 237, 213);
        private static final Color RED_DARK  = new Color(80,  20,  20);
        private static final Color ORG_DARK  = new Color(80,  45,  10);

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean selected, boolean focused, int row, int col) {
            Component c = super.getTableCellRendererComponent(
                table, value, selected, focused, row, col);
            if (selected) return c;

            try {
                long days = Long.parseLong(String.valueOf(table.getValueAt(row, 4)));
                boolean dark = RetailThemeManager.getInstance().isDark();
                if (days > 90) {
                    c.setBackground(dark ? RED_DARK  : RED_BG);
                } else if (days > 60) {
                    c.setBackground(dark ? ORG_DARK  : ORANGE_BG);
                } else {
                    c.setBackground(RetailThemeManager.CARD_BG);
                }
            } catch (Exception ignored) {
                c.setBackground(RetailThemeManager.CARD_BG);
            }

            // Highlight suggested price column in amber
            if (col == 6) setForeground(new Color(180, 100, 0));
            else          setForeground(RetailThemeManager.TEXT);

            return c;
        }
    }
}
