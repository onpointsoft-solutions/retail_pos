package com.retailpos.view;

import com.retailpos.model.Customer;
import com.retailpos.repository.CustomerRepository;
import com.retailpos.service.ReportService;
import com.retailpos.ui.Icons;
import com.retailpos.ui.RetailThemeManager;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class CustomersPanel extends JPanel implements com.retailpos.ui.Refreshable {
    private DefaultTableModel tableModel;
    private JTable table;
    private JTextField searchField;
    private final CustomerRepository repo = new CustomerRepository();
    private Timer searchDebounce;

    public CustomersPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(16, 16, 16, 16));
        setBackground(RetailThemeManager.SURFACE);
        buildUI();
        loadAll();
    }

    private void buildUI() {
        JPanel toolbar = new JPanel(new BorderLayout(8, 0));
        toolbar.setOpaque(false);

        searchField = RetailThemeManager.styledField();
        searchField.setPreferredSize(new Dimension(300, 36));
        searchField.putClientProperty("JTextField.placeholderText", "Search by name, phone, or email…");
        searchField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { scheduleSearch(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { scheduleSearch(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) {}
        });

        JLabel searchIcon = new JLabel(Icons.get("search", 20));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setOpaque(false);
        left.add(searchIcon); left.add(searchField);
        toolbar.add(left, BorderLayout.WEST);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        btns.setOpaque(false);
        JButton addBtn  = RetailThemeManager.primaryButton("Add Customer", "add");
        JButton editBtn = RetailThemeManager.secondaryButton("Edit", "edit");
        JButton dnaBtn  = RetailThemeManager.secondaryButton("View DNA", "reports");
        addBtn.addActionListener(e -> showForm(null));
        editBtn.addActionListener(e -> { Customer c = getSelected(); if (c != null) showForm(c); });
        dnaBtn.addActionListener(e -> { Customer c = getSelected(); if (c != null) showDnaDialog(c); });
        btns.add(dnaBtn); btns.add(addBtn); btns.add(editBtn);
        toolbar.add(btns, BorderLayout.EAST);
        add(toolbar, BorderLayout.NORTH);

        String[] cols = {"Name", "Phone", "Email", "Loyalty Points", "Credit Balance"};
        tableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        table = RetailThemeManager.styledTable(tableModel);
        add(RetailThemeManager.scroll(table), BorderLayout.CENTER);
    }

    private void scheduleSearch() {
        if (searchDebounce != null) searchDebounce.stop();
        searchDebounce = new Timer(200, e -> doSearch());
        searchDebounce.setRepeats(false); searchDebounce.start();
    }

    private void doSearch() {
        String q = searchField.getText().trim();
        new SwingWorker<List<Customer>, Void>() {
            @Override protected List<Customer> doInBackground() throws Exception {
                return q.isEmpty() ? repo.findAll() : repo.search(q);
            }
            @Override protected void done() {
                try { populate(get()); } catch (Exception ignored) {}
            }
        }.execute();
    }

    private void loadAll() {
        new SwingWorker<List<Customer>, Void>() {
            @Override protected List<Customer> doInBackground() throws Exception { return repo.findAll(); }
            @Override protected void done() {
                try { populate(get()); } catch (Exception ignored) {}
            }
        }.execute();
    }

    @Override public void refreshData() { loadAll(); }
    @Override public int getRefreshIntervalSeconds() { return 120; }
    @Override public String getPanelDescription() { return "Customers — loyalty & credit"; }

    private void populate(List<Customer> list) {
        tableModel.setRowCount(0);
        for (Customer c : list) {
            tableModel.addRow(new Object[]{
                c.getName(), c.getPhone(), c.getEmail(),
                c.getLoyaltyPoints(),
                String.format("KES %.2f", c.getCreditBalance())
            });
        }
    }

    private Customer getSelected() {
        int row = table.getSelectedRow();
        if (row < 0) { JOptionPane.showMessageDialog(this, "Select a customer first"); return null; }
        String phone = (String) tableModel.getValueAt(row, 1);
        try { return repo.findByPhone(phone).orElse(null); } catch (Exception e) { return null; }
    }

    private void showForm(Customer existing) {
        boolean isNew = (existing == null);
        JDialog d = new JDialog((Frame) SwingUtilities.getWindowAncestor(this),
            isNew ? "Add Customer" : "Edit Customer", true);
        d.setSize(440, 340); d.setLocationRelativeTo(this);
        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(RetailThemeManager.CARD_BG);
        form.setBorder(new EmptyBorder(20, 24, 20, 24));
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.HORIZONTAL; g.weightx = 1; g.insets = new Insets(4, 0, 4, 0);

        JTextField nameF  = formRow(form, g, 0, "Full Name *");
        JTextField phoneF = formRow(form, g, 2, "Phone");
        JTextField emailF = formRow(form, g, 4, "Email");

        if (existing != null) {
            nameF.setText(existing.getName() != null ? existing.getName() : "");
            phoneF.setText(existing.getPhone() != null ? existing.getPhone() : "");
            emailF.setText(existing.getEmail() != null ? existing.getEmail() : "");
        }

        d.add(form, BorderLayout.CENTER);
        JPanel acts = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        JButton cancel = RetailThemeManager.secondaryButton("Cancel");
        JButton save   = RetailThemeManager.primaryButton("Save");
        cancel.addActionListener(e -> d.dispose());
        save.addActionListener(e -> {
            String name  = nameF.getText().trim();
            String phone = phoneF.getText().trim();
            String email = emailF.getText().trim();
            if (name.isEmpty()) { JOptionPane.showMessageDialog(d, "Name is required"); return; }
            Customer c = existing != null ? existing : new Customer();
            if (existing == null) {
                c.setId(UUID.randomUUID().toString());
                c.setCreatedAt(LocalDateTime.now());
                c.setSyncStatus("PENDING");
            }
            c.setName(name); c.setPhone(phone.isEmpty() ? null : phone);
            c.setEmail(email.isEmpty() ? null : email);
            c.setUpdatedAt(LocalDateTime.now());
            new SwingWorker<Void, Void>() {
                @Override protected Void doInBackground() throws Exception {
                    if (isNew) repo.insert(c); else repo.update(c); return null;
                }
                @Override protected void done() {
                    try { get(); d.dispose(); loadAll(); }
                    catch (Exception ex) { JOptionPane.showMessageDialog(d, "Save failed: " + ex.getMessage()); }
                }
            }.execute();
        });
        acts.add(cancel); acts.add(save);
        d.add(acts, BorderLayout.SOUTH);
        d.setVisible(true);
    }

    private JTextField formRow(JPanel p, GridBagConstraints g, int row, String label) {
        g.gridx = 0; g.gridy = row; g.weightx = 0;
        JLabel l = new JLabel(label);
        l.setFont(new Font("Segoe UI", Font.BOLD, 12));
        p.add(l, g);
        g.gridy = row + 1; g.weightx = 1;
        JTextField f = RetailThemeManager.styledField();
        f.setPreferredSize(new Dimension(360, 36));
        p.add(f, g);
        return f;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  CUSTOMER SPENDING DNA  — innovative feature
    // ─────────────────────────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private void showDnaDialog(Customer customer) {
        JDialog dialog = new JDialog(
            (Frame) SwingUtilities.getWindowAncestor(this),
            "Customer DNA — " + customer.getName(), true);
        dialog.setSize(680, 500);
        dialog.setLocationRelativeTo(this);
        dialog.setResizable(true);

        // Loading state
        JPanel loadingPanel = new JPanel(new BorderLayout());
        loadingPanel.setBackground(RetailThemeManager.SURFACE);
        JLabel loadingLbl = new JLabel("Analysing purchase history…", SwingConstants.CENTER);
        loadingLbl.setFont(new Font("Segoe UI", Font.ITALIC, 14));
        loadingLbl.setForeground(RetailThemeManager.TEXT_MUTED);
        JProgressBar spinner = new JProgressBar();
        spinner.setIndeterminate(true);
        loadingPanel.add(loadingLbl,   BorderLayout.CENTER);
        loadingPanel.add(spinner,      BorderLayout.SOUTH);
        dialog.setContentPane(loadingPanel);
        dialog.setVisible(false);

        new SwingWorker<Map<String, Object>, Void>() {
            @Override protected Map<String, Object> doInBackground() throws Exception {
                return ReportService.getInstance().getCustomerDNA(customer.getId());
            }
            @Override protected void done() {
                try {
                    Map<String, Object> dna = get();
                    dialog.setContentPane(buildDnaContent(customer, dna));
                    dialog.revalidate();
                } catch (Exception ex) {
                    JLabel err = new JLabel("Failed to load DNA: " + ex.getMessage(), SwingConstants.CENTER);
                    err.setForeground(RetailThemeManager.DANGER);
                    dialog.setContentPane(err);
                    dialog.revalidate();
                }
            }
        }.execute();

        dialog.setVisible(true);
    }

    @SuppressWarnings("unchecked")
    private JPanel buildDnaContent(Customer customer, Map<String, Object> dna) {
        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(RetailThemeManager.SURFACE);

        // ── Header ────────────────────────────────────────────────────────────
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(new Color(30, 41, 59));
        header.setBorder(new EmptyBorder(16, 20, 16, 20));

        JPanel nameBlock = new JPanel();
        nameBlock.setOpaque(false);
        nameBlock.setLayout(new BoxLayout(nameBlock, BoxLayout.Y_AXIS));
        JLabel nameLbl = new JLabel(customer.getName());
        nameLbl.setFont(new Font("Segoe UI", Font.BOLD, 20));
        nameLbl.setForeground(Color.WHITE);
        JLabel phoneLbl = new JLabel(customer.getPhone() != null ? customer.getPhone() : "No phone");
        phoneLbl.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        phoneLbl.setForeground(new Color(148, 163, 184));
        nameBlock.add(nameLbl);
        nameBlock.add(Box.createVerticalStrut(2));
        nameBlock.add(phoneLbl);
        header.add(nameBlock, BorderLayout.WEST);

        // Churn risk badge
        boolean churn = Boolean.TRUE.equals(dna.get("churn_risk"));
        int visitCount = ((Number) dna.getOrDefault("visit_count", 0)).intValue();
        JLabel badge;
        if (visitCount == 0) {
            badge = new JLabel("  NEW  ");
            badge.setBackground(new Color(59, 130, 246));
        } else if (churn) {
            badge = new JLabel("  ⚠ AT RISK  ");
            badge.setBackground(new Color(220, 38, 38));
        } else {
            badge = new JLabel("  ✓ ACTIVE  ");
            badge.setBackground(new Color(5, 150, 105));
        }
        badge.setForeground(Color.WHITE);
        badge.setFont(new Font("Segoe UI", Font.BOLD, 11));
        badge.setOpaque(true);
        badge.setBorder(new EmptyBorder(4, 10, 4, 10));
        JPanel badgeWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        badgeWrap.setOpaque(false);
        badgeWrap.add(badge);
        header.add(badgeWrap, BorderLayout.EAST);
        root.add(header, BorderLayout.NORTH);

        // ── No history placeholder ────────────────────────────────────────────
        if (visitCount == 0) {
            JLabel noHistory = new JLabel("No purchase history yet — this customer hasn't made any sales.",
                SwingConstants.CENTER);
            noHistory.setFont(new Font("Segoe UI", Font.ITALIC, 14));
            noHistory.setForeground(RetailThemeManager.TEXT_MUTED);
            JPanel ph = new JPanel(new BorderLayout());
            ph.setBackground(RetailThemeManager.SURFACE);
            ph.add(noHistory, BorderLayout.CENTER);
            root.add(ph, BorderLayout.CENTER);
            return root;
        }

        // ── Centre: split pane ────────────────────────────────────────────────
        List<Map<String, Object>> topProducts =
            (List<Map<String, Object>>) dna.getOrDefault("top_products", new ArrayList<>());

        List<String> labels = new ArrayList<>();
        List<Integer> values = new ArrayList<>();
        for (Map<String, Object> p : topProducts) {
            labels.add(String.valueOf(p.get("name")));
            values.add(((Number) p.getOrDefault("qty", 0)).intValue());
        }

        MiniBarChart barChart = new MiniBarChart();
        barChart.setData(labels, values);

        JPanel leftCard = card("Top Products");
        leftCard.setLayout(new BorderLayout(0, 8));
        JLabel topHint = new JLabel("Quantity purchased (all time)");
        topHint.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        topHint.setForeground(RetailThemeManager.TEXT_MUTED);
        leftCard.add(topHint,  BorderLayout.NORTH);
        leftCard.add(barChart, BorderLayout.CENTER);

        // Stats grid
        JPanel statsCard = card("Shopping Profile");
        statsCard.setLayout(new GridLayout(0, 2, 8, 10));
        addStat(statsCard, "Total Visits",           String.valueOf(visitCount));
        addStat(statsCard, "Total Spend",
            String.format("KES %,.2f", ((Number) dna.getOrDefault("total_spend", 0)).doubleValue()));
        addStat(statsCard, "Avg Basket",
            String.format("KES %,.2f", ((Number) dna.getOrDefault("avg_basket", 0)).doubleValue()));
        addStat(statsCard, "Preferred Payment",      String.valueOf(dna.getOrDefault("preferred_payment","—")));
        double avgGap = ((Number) dna.getOrDefault("avg_days_between", 0)).doubleValue();
        addStat(statsCard, "Avg Days Between Visits",
            avgGap > 0 ? String.format("%.1f days", avgGap) : "—");
        addStat(statsCard, "Last Visit",             String.valueOf(dna.getOrDefault("last_visit", "—")));
        long daysSince = ((Number) dna.getOrDefault("days_since_last", 0)).longValue();
        addStat(statsCard, "Days Since Last Visit",  daysSince > 0 ? daysSince + " days" : "Today");
        addStat(statsCard, "Churn Risk",             churn ? "⚠ Yes" : "No");

        JSplitPane centre = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftCard, statsCard);
        centre.setResizeWeight(0.5);
        centre.setDividerSize(6);
        centre.setBorder(new EmptyBorder(12, 12, 0, 12));
        root.add(centre, BorderLayout.CENTER);

        // ── Footer: upsell button ─────────────────────────────────────────────
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.CENTER, 10, 10));
        footer.setBackground(RetailThemeManager.SURFACE);
        footer.setBorder(new EmptyBorder(0, 12, 8, 12));

        JButton upsellBtn = RetailThemeManager.primaryButton("💡  Suggest Upsell", "reports");
        upsellBtn.addActionListener(e -> suggestUpsell(topProducts));
        JButton closeBtn = RetailThemeManager.secondaryButton("Close");
        closeBtn.addActionListener(e -> SwingUtilities.getWindowAncestor(footer).setVisible(false));
        footer.add(upsellBtn);
        footer.add(closeBtn);
        root.add(footer, BorderLayout.SOUTH);

        return root;
    }

    @SuppressWarnings("unchecked")
    private void suggestUpsell(List<Map<String, Object>> topProducts) {
        if (topProducts.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No purchase history to base suggestions on.");
            return;
        }
        String topProductName = String.valueOf(topProducts.get(0).get("name"));
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new SwingWorker<List<Map<String, Object>>, Void>() {
            @Override protected List<Map<String, Object>> doInBackground() throws Exception {
                java.time.LocalDate to   = java.time.LocalDate.now();
                java.time.LocalDate from = to.minusDays(90);
                return ReportService.getInstance().getMarketBasketAnalysis(from, to, 40);
            }
            @Override protected void done() {
                setCursor(Cursor.getDefaultCursor());
                try {
                    List<Map<String, Object>> basket = get();
                    List<String> suggestions = new ArrayList<>();
                    for (Map<String, Object> pair : basket) {
                        String a = String.valueOf(pair.getOrDefault("product_a", ""));
                        String b = String.valueOf(pair.getOrDefault("product_b", ""));
                        if (a.equalsIgnoreCase(topProductName) && !suggestions.contains(b))
                            suggestions.add(b);
                        else if (b.equalsIgnoreCase(topProductName) && !suggestions.contains(a))
                            suggestions.add(a);
                        if (suggestions.size() >= 4) break;
                    }
                    if (suggestions.isEmpty()) {
                        JOptionPane.showMessageDialog(CustomersPanel.this,
                            "Not enough co-purchase data yet.\nMake more sales to generate upsell suggestions.",
                            "Upsell Suggestions", JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        StringBuilder sb = new StringBuilder(
                            "<html><b>Based on purchases of '" + topProductName + "', suggest offering:</b><br><br>");
                        for (String s : suggestions) sb.append("&nbsp;&nbsp;• ").append(s).append("<br>");
                        sb.append("</html>");
                        JOptionPane.showMessageDialog(CustomersPanel.this, sb.toString(),
                            "💡 Upsell Suggestions", JOptionPane.INFORMATION_MESSAGE);
                    }
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(CustomersPanel.this,
                        "Upsell lookup failed: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private JPanel card(String title) {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setBackground(RetailThemeManager.CARD_BG);
        p.setBorder(javax.swing.BorderFactory.createCompoundBorder(
            new LineBorder(RetailThemeManager.BORDER, 1, true),
            new EmptyBorder(12, 12, 12, 12)));
        JLabel t = new JLabel(title);
        t.setFont(new Font("Segoe UI", Font.BOLD, 13));
        t.setForeground(RetailThemeManager.TEXT);
        p.add(t, BorderLayout.NORTH);
        return p;
    }

    private void addStat(JPanel grid, String label, String value) {
        JLabel lbl = new JLabel(label);
        lbl.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        lbl.setForeground(RetailThemeManager.TEXT_MUTED);
        JLabel val = new JLabel(value);
        val.setFont(new Font("Segoe UI", Font.BOLD, 12));
        val.setForeground(RetailThemeManager.TEXT);
        grid.add(lbl);
        grid.add(val);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  MiniBarChart — horizontal bar chart for top products
    // ─────────────────────────────────────────────────────────────────────────

    static class MiniBarChart extends JPanel {
        private List<String>  labels = new ArrayList<>();
        private List<Integer> values = new ArrayList<>();

        MiniBarChart() {
            setOpaque(false);
            setPreferredSize(new Dimension(220, 160));
        }

        public void setData(List<String> labels, List<Integer> values) {
            this.labels = labels != null ? labels : new ArrayList<>();
            this.values = values != null ? values : new ArrayList<>();
            int rows = this.labels.size();
            setPreferredSize(new Dimension(220, Math.max(100, rows * 36 + 20)));
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (labels.isEmpty()) {
                g.setColor(RetailThemeManager.TEXT_MUTED);
                g.setFont(new Font("Segoe UI", Font.ITALIC, 11));
                g.drawString("No data", 10, getHeight() / 2);
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int maxVal = values.stream().mapToInt(Integer::intValue).max().orElse(1);
            int labelW = 120;
            int barAreaW = getWidth() - labelW - 40;
            int barH = 18;
            int rowH = 30;
            Font font = new Font("Segoe UI", Font.PLAIN, 11);
            g2.setFont(font);
            FontMetrics fm = g2.getFontMetrics();

            for (int i = 0; i < labels.size(); i++) {
                int y = 10 + i * rowH;

                // Label (truncated)
                String lbl = labels.get(i);
                if (fm.stringWidth(lbl) > labelW - 8)
                    lbl = lbl.substring(0, Math.min(lbl.length(), 18)) + "…";
                g2.setColor(RetailThemeManager.TEXT != null ? RetailThemeManager.TEXT : Color.DARK_GRAY);
                g2.drawString(lbl, 4, y + barH - 4);

                // Bar
                int val = values.get(i);
                int barW = maxVal > 0 ? (int) ((double) val / maxVal * barAreaW) : 0;
                Color barColor = RetailThemeManager.PRIMARY != null
                    ? RetailThemeManager.PRIMARY : new Color(37, 99, 235);
                // Fade for lower ranks
                float alpha = 1.0f - (i * 0.15f);
                g2.setColor(new Color(
                    barColor.getRed(), barColor.getGreen(), barColor.getBlue(),
                    (int)(Math.max(0.4f, alpha) * 255)));
                g2.fillRoundRect(labelW, y, Math.max(4, barW), barH, 6, 6);

                // Value
                g2.setColor(RetailThemeManager.TEXT_MUTED != null ? RetailThemeManager.TEXT_MUTED : Color.GRAY);
                g2.drawString("×" + val, labelW + Math.max(4, barW) + 4, y + barH - 4);
            }
            g2.dispose();
        }
    }
}
