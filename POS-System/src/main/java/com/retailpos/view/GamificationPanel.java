package com.retailpos.view;

import com.retailpos.model.AppSettings;
import com.retailpos.model.Sale;
import com.retailpos.repository.SettingsRepository;
import com.retailpos.service.ReportService;
import com.retailpos.service.SaleService;
import com.retailpos.ui.Icons;
import com.retailpos.ui.RetailThemeManager;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/**
 * Cashier Gamification Panel — innovative feature.
 *
 * Shows a live daily leaderboard of all cashiers ranked by revenue,
 * with rank medal badges, daily-target progress bars, and an
 * achievement strip that awards badges in real time.
 *
 * Refreshes automatically every 60 seconds and instantly on every
 * completed sale via {@link SaleService.SaleListener}.
 */
public class GamificationPanel extends JPanel
        implements com.retailpos.ui.Refreshable, SaleService.SaleListener {

    // ── UI ────────────────────────────────────────────────────────────────────
    private DefaultTableModel leaderModel;
    private JTable            leaderTable;
    private JPanel            achievementsPanel;
    private JLabel            dateLabel;
    private JLabel            statusLabel;
    private javax.swing.Timer autoRefreshTimer;

    // ── State ─────────────────────────────────────────────────────────────────
    private final Set<String> notifiedToday = new HashSet<>();
    private AppSettings       settings;

    private static final DateTimeFormatter DAY_FMT =
        DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy");

    // ─────────────────────────────────────────────────────────────────────────

    public GamificationPanel() {
        setLayout(new BorderLayout(0, 0));
        setBackground(RetailThemeManager.SURFACE);
        loadSettings();
        buildUI();
        SaleService.getInstance().addListener(this);
        startAutoRefresh();
        loadData();
    }

    @Override
    public void removeNotify() {
        super.removeNotify();
        SaleService.getInstance().removeListener(this);
        if (autoRefreshTimer != null) autoRefreshTimer.stop();
    }

    // ── SaleService.SaleListener ──────────────────────────────────────────────

    @Override
    public void onSaleCompleted(Sale sale) {
        SwingUtilities.invokeLater(this::loadData);
    }

    // ── Refreshable ───────────────────────────────────────────────────────────

    @Override public void refreshData()              { loadData(); }
    @Override public int  getRefreshIntervalSeconds(){ return 60;  }
    @Override public String getPanelDescription()    { return "Gamification — cashier leaderboard"; }

    // ── UI construction ───────────────────────────────────────────────────────

    private void loadSettings() {
        try { settings = new SettingsRepository().load(); }
        catch (Exception e) { settings = new AppSettings(); }
    }

    private void buildUI() {
        // ── Header ────────────────────────────────────────────────────────────
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBackground(new Color(30, 41, 59));
        header.setBorder(new EmptyBorder(16, 20, 16, 20));

        JPanel titleBlock = new JPanel();
        titleBlock.setOpaque(false);
        titleBlock.setLayout(new BoxLayout(titleBlock, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("🏆  Cashier Leaderboard");
        title.setFont(new Font("Segoe UI", Font.BOLD, 22));
        title.setForeground(Color.WHITE);
        dateLabel = new JLabel(LocalDate.now().format(DAY_FMT));
        dateLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        dateLabel.setForeground(new Color(148, 163, 184));
        titleBlock.add(title);
        titleBlock.add(Box.createVerticalStrut(3));
        titleBlock.add(dateLabel);
        header.add(titleBlock, BorderLayout.WEST);

        // Refresh + set-targets buttons
        JPanel headerActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        headerActions.setOpaque(false);
        JButton refreshBtn = RetailThemeManager.secondaryButton("Refresh");
        JButton targetsBtn = RetailThemeManager.secondaryButton("Set Targets");
        refreshBtn.addActionListener(e -> loadData());
        targetsBtn.addActionListener(e -> showSetTargetsDialog());
        headerActions.add(targetsBtn);
        headerActions.add(refreshBtn);
        header.add(headerActions, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        // ── Leaderboard table ─────────────────────────────────────────────────
        String[] cols = {"Rank", "Cashier", "Revenue (KES)", "Sales", "Avg Basket", "Units", "Target %"};
        leaderModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
            @Override public Class<?> getColumnClass(int c) {
                return (c == 6) ? Integer.class : Object.class;
            }
        };
        leaderTable = RetailThemeManager.styledTable(leaderModel);
        leaderTable.setRowHeight(46);

        // Column widths
        leaderTable.getColumnModel().getColumn(0).setPreferredWidth(60);
        leaderTable.getColumnModel().getColumn(0).setMaxWidth(70);
        leaderTable.getColumnModel().getColumn(1).setPreferredWidth(180);
        leaderTable.getColumnModel().getColumn(2).setPreferredWidth(130);
        leaderTable.getColumnModel().getColumn(3).setPreferredWidth(70);
        leaderTable.getColumnModel().getColumn(4).setPreferredWidth(110);
        leaderTable.getColumnModel().getColumn(5).setPreferredWidth(70);
        leaderTable.getColumnModel().getColumn(6).setPreferredWidth(130);

        // Custom rank renderer (medal colours)
        leaderTable.getColumnModel().getColumn(0).setCellRenderer(new RankCellRenderer());

        // Progress bar renderer for Target % column
        leaderTable.getColumnModel().getColumn(6).setCellRenderer(new ProgressBarRenderer());

        JScrollPane tableScroll = RetailThemeManager.scroll(leaderTable);
        tableScroll.setBorder(new EmptyBorder(0, 0, 0, 0));

        // ── Achievements strip ────────────────────────────────────────────────
        achievementsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        achievementsPanel.setBackground(new Color(15, 23, 42));
        achievementsPanel.setBorder(new EmptyBorder(4, 12, 4, 12));
        JLabel achTitle = new JLabel("Achievements:");
        achTitle.setFont(new Font("Segoe UI", Font.BOLD, 11));
        achTitle.setForeground(new Color(148, 163, 184));
        achievementsPanel.add(achTitle);

        // ── Centre split: table top, achievements bottom ──────────────────────
        JSplitPane centre = new JSplitPane(JSplitPane.VERTICAL_SPLIT,
            tableScroll, new JScrollPane(achievementsPanel));
        centre.setResizeWeight(0.82);
        centre.setDividerSize(5);
        centre.setBorder(new EmptyBorder(0, 0, 0, 0));
        add(centre, BorderLayout.CENTER);

        // ── Status bar ────────────────────────────────────────────────────────
        JPanel statusBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        statusBar.setBackground(RetailThemeManager.SURFACE);
        statusBar.setBorder(javax.swing.BorderFactory.createMatteBorder(
            1, 0, 0, 0, RetailThemeManager.BORDER));
        statusLabel = new JLabel("Loading leaderboard…");
        statusLabel.setFont(new Font("Segoe UI", Font.ITALIC, 11));
        statusLabel.setForeground(RetailThemeManager.TEXT_MUTED);
        statusBar.add(statusLabel);
        add(statusBar, BorderLayout.SOUTH);
    }

    // ── Data loading ──────────────────────────────────────────────────────────

    private void startAutoRefresh() {
        autoRefreshTimer = new javax.swing.Timer(60_000, e -> loadData());
        autoRefreshTimer.setCoalesce(true);
        autoRefreshTimer.start();
    }

    private void loadData() {
        dateLabel.setText(LocalDate.now().format(DAY_FMT));
        loadSettings(); // reload targets in case they were updated

        new SwingWorker<List<Map<String, Object>>, Void>() {
            @Override protected List<Map<String, Object>> doInBackground() throws Exception {
                return ReportService.getInstance().getCashierLeaderboard(LocalDate.now());
            }
            @Override protected void done() {
                try {
                    List<Map<String, Object>> rows = get();
                    populateTable(rows);
                    checkAchievements(rows);
                    String ts = java.time.LocalTime.now()
                        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"));
                    statusLabel.setText("Last updated: " + ts
                        + "  |  " + rows.size() + " cashier(s) active today");
                } catch (Exception ex) {
                    statusLabel.setText("Load error: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private void populateTable(List<Map<String, Object>> rows) {
        leaderModel.setRowCount(0);
        for (Map<String, Object> row : rows) {
            String cashierId = String.valueOf(row.get("cashier_id"));
            double revenue   = ((Number) row.getOrDefault("revenue",   0)).doubleValue();
            double target    = settings.getCashierTarget(cashierId);
            int    pct       = target > 0 ? (int) Math.min(100, revenue / target * 100) : 0;

            leaderModel.addRow(new Object[]{
                row.get("rank"),
                row.get("cashier_name"),
                String.format("KES %,.2f", revenue),
                row.get("sales_count"),
                String.format("KES %,.2f", ((Number) row.getOrDefault("avg_basket", 0)).doubleValue()),
                row.get("units_sold"),
                pct   // rendered as progress bar
            });
        }
    }

    // ── Achievement engine ────────────────────────────────────────────────────

    private void checkAchievements(List<Map<String, Object>> rows) {
        if (rows.isEmpty()) return;

        // 🔥 First Sale — someone has at least 1 sale today
        String firstKey = "first_sale_today";
        if (!notifiedToday.contains(firstKey)) {
            for (Map<String, Object> r : rows) {
                if (((Number) r.getOrDefault("sales_count", 0)).intValue() >= 1) {
                    String name = String.valueOf(r.get("cashier_name"));
                    awardBadge(firstKey, "🔥", "First Sale", name + " opened the day!", new Color(249, 115, 22));
                    break;
                }
            }
        }

        // 💰 Century Club — first cashier to hit KES 10 000 today
        String centuryKey = "century_club";
        if (!notifiedToday.contains(centuryKey)) {
            for (Map<String, Object> r : rows) {
                if (((Number) r.getOrDefault("revenue", 0)).doubleValue() >= 10_000) {
                    String name = String.valueOf(r.get("cashier_name"));
                    awardBadge(centuryKey, "💰", "Century Club", name + " hit KES 10,000!", new Color(234, 179, 8));
                    break;
                }
            }
        }

        // ⚡ Speed Demon — cashier with highest sales count (≥ 5)
        String speedKey = "speed_demon";
        if (!notifiedToday.contains(speedKey)) {
            Map<String, Object> top = rows.get(0); // already sorted by revenue; check sales_count
            int maxSales = rows.stream()
                .mapToInt(r -> ((Number) r.getOrDefault("sales_count", 0)).intValue())
                .max().orElse(0);
            if (maxSales >= 5) {
                // find cashier with max sales
                for (Map<String, Object> r : rows) {
                    if (((Number) r.getOrDefault("sales_count", 0)).intValue() == maxSales) {
                        String name = String.valueOf(r.get("cashier_name"));
                        awardBadge(speedKey, "⚡", "Speed Demon",
                            name + " — " + maxSales + " sales today!", new Color(99, 102, 241));
                        break;
                    }
                }
            }
        }

        // 🏆 Top Earner — daily leader (only award once revenue > 0)
        String topKey = "top_earner_" + LocalDate.now();
        if (!notifiedToday.contains(topKey)) {
            Map<String, Object> leader = rows.get(0);
            double rev = ((Number) leader.getOrDefault("revenue", 0)).doubleValue();
            if (rev > 0) {
                // Award silently (no popup) — just add badge
                String name = String.valueOf(leader.get("cashier_name"));
                awardBadge(topKey, "🏆", "Top Earner",
                    name + " leads with KES " + String.format("%,.0f", rev), new Color(5, 150, 105));
            }
        }

        // Target hit — any cashier at 100 %
        for (Map<String, Object> r : rows) {
            String cashierId = String.valueOf(r.get("cashier_id"));
            String hitKey    = "target_hit_" + cashierId;
            if (!notifiedToday.contains(hitKey)) {
                double revenue = ((Number) r.getOrDefault("revenue", 0)).doubleValue();
                double target  = settings.getCashierTarget(cashierId);
                if (target > 0 && revenue >= target) {
                    String name = String.valueOf(r.get("cashier_name"));
                    awardBadge(hitKey, "🎯", "Target Hit!",
                        name + " hit their KES " + String.format("%,.0f", target) + " target!",
                        new Color(16, 185, 129));
                }
            }
        }
    }

    private void awardBadge(String key, String emoji, String title, String detail, Color bg) {
        notifiedToday.add(key);

        // Add badge label to achievements strip
        JLabel badge = new JLabel(emoji + "  " + title);
        badge.setFont(new Font("Segoe UI Emoji", Font.BOLD, 11));
        badge.setForeground(Color.WHITE);
        badge.setBackground(bg);
        badge.setOpaque(true);
        badge.setBorder(new EmptyBorder(4, 8, 4, 8));
        badge.setToolTipText(detail);
        achievementsPanel.add(badge);
        achievementsPanel.revalidate();
        achievementsPanel.repaint();

        // Show notification popup (non-blocking, not for silent badges)
        if (!key.startsWith("top_earner_")) {
            SwingUtilities.invokeLater(() ->
                JOptionPane.showMessageDialog(GamificationPanel.this,
                    emoji + "  " + title + "\n" + detail,
                    "Achievement Unlocked!", JOptionPane.INFORMATION_MESSAGE));
        }
    }

    // ── Set Targets dialog ────────────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private void showSetTargetsDialog() {
        JDialog d = new JDialog((Frame) SwingUtilities.getWindowAncestor(this),
            "Set Daily Revenue Targets", true);
        d.setSize(420, 380);
        d.setLocationRelativeTo(this);

        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.setBorder(new EmptyBorder(16, 20, 16, 20));
        content.setBackground(RetailThemeManager.SURFACE);

        JLabel hint = new JLabel("Set a daily revenue target (KES) per cashier.");
        hint.setFont(new Font("Segoe UI", Font.ITALIC, 12));
        hint.setForeground(RetailThemeManager.TEXT_MUTED);
        content.add(hint, BorderLayout.NORTH);

        // Load current cashiers from leaderboard rows + existing targets
        JPanel fields = new JPanel();
        fields.setLayout(new BoxLayout(fields, BoxLayout.Y_AXIS));
        fields.setBackground(RetailThemeManager.SURFACE);
        Map<String, JTextField> fieldMap = new LinkedHashMap<>();

        new SwingWorker<List<Map<String, Object>>, Void>() {
            @Override protected List<Map<String, Object>> doInBackground() throws Exception {
                return ReportService.getInstance().getCashierLeaderboard(LocalDate.now());
            }
            @Override protected void done() {
                try {
                    List<Map<String, Object>> rows = get();
                    // If no one has sold today, show empty state
                    if (rows.isEmpty()) {
                        JLabel noData = new JLabel("No cashiers active today yet.");
                        noData.setForeground(RetailThemeManager.TEXT_MUTED);
                        fields.add(noData);
                    } else {
                        for (Map<String, Object> r : rows) {
                            String id   = String.valueOf(r.get("cashier_id"));
                            String name = String.valueOf(r.get("cashier_name"));
                            double cur  = settings.getCashierTarget(id);

                            JPanel row = new JPanel(new BorderLayout(8, 0));
                            row.setOpaque(false);
                            row.setBorder(new EmptyBorder(4, 0, 4, 0));
                            JLabel nameLbl = new JLabel(name);
                            nameLbl.setFont(new Font("Segoe UI", Font.BOLD, 12));
                            nameLbl.setPreferredSize(new Dimension(160, 32));
                            JTextField tf = RetailThemeManager.styledField();
                            tf.setText(String.format("%.2f", cur));
                            tf.setPreferredSize(new Dimension(120, 32));
                            row.add(nameLbl, BorderLayout.WEST);
                            row.add(tf,      BorderLayout.CENTER);
                            fields.add(row);
                            fieldMap.put(id, tf);
                        }
                    }
                    fields.revalidate(); fields.repaint();
                } catch (Exception ignored) {}
            }
        }.execute();

        JScrollPane scroll = new JScrollPane(fields);
        scroll.setBorder(null);
        content.add(scroll, BorderLayout.CENTER);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton cancel = RetailThemeManager.secondaryButton("Cancel");
        JButton save   = RetailThemeManager.primaryButton("Save Targets");
        cancel.addActionListener(e -> d.dispose());
        save.addActionListener(e -> {
            Map<String, Double> targets = settings.getCashierTargets();
            for (Map.Entry<String, JTextField> entry : fieldMap.entrySet()) {
                try {
                    double val = Double.parseDouble(entry.getValue().getText().trim());
                    targets.put(entry.getKey(), Math.max(0, val));
                } catch (NumberFormatException ignored) {}
            }
            settings.setCashierTargets(targets);
            try {
                new SettingsRepository().save(settings);
                JOptionPane.showMessageDialog(d, "Targets saved successfully.");
                d.dispose();
                loadData();
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(d, "Save failed: " + ex.getMessage());
            }
        });
        actions.add(cancel); actions.add(save);
        content.add(actions, BorderLayout.SOUTH);

        d.setContentPane(content);
        d.setVisible(true);
    }

    // ── Custom cell renderers ─────────────────────────────────────────────────

    /** Paints gold / silver / bronze circles for ranks 1–3; plain number otherwise. */
    private static class RankCellRenderer extends DefaultTableCellRenderer {
        private static final Color GOLD   = new Color(234, 179,  8);
        private static final Color SILVER = new Color(156, 163, 175);
        private static final Color BRONZE = new Color(180, 120,  60);

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean selected, boolean focused, int row, int col) {
            int rank = value instanceof Number ? ((Number) value).intValue() : -1;
            JLabel lbl = new JLabel(rank > 0 ? String.valueOf(rank) : "—", SwingConstants.CENTER);
            lbl.setFont(new Font("Segoe UI", Font.BOLD, 14));
            lbl.setOpaque(true);

            Color bg = selected ? table.getSelectionBackground() : table.getBackground();
            lbl.setBackground(bg);

            if (!selected) {
                switch (rank) {
                    case 1  -> lbl.setForeground(GOLD);
                    case 2  -> lbl.setForeground(SILVER);
                    case 3  -> lbl.setForeground(BRONZE);
                    default -> lbl.setForeground(RetailThemeManager.TEXT_MUTED);
                }
            }
            // Prefix medal emoji for top 3
            if (rank == 1) lbl.setText("🥇 1");
            else if (rank == 2) lbl.setText("🥈 2");
            else if (rank == 3) lbl.setText("🥉 3");

            return lbl;
        }
    }

    /** Renders an integer value (0–100) as a coloured JProgressBar. */
    private static class ProgressBarRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean selected, boolean focused, int row, int col) {
            int pct = value instanceof Number ? ((Number) value).intValue() : 0;
            JProgressBar bar = new JProgressBar(0, 100);
            bar.setValue(pct);
            bar.setString(pct + "%");
            bar.setStringPainted(true);
            bar.setFont(new Font("Segoe UI", Font.BOLD, 11));
            Color fg = pct >= 100 ? new Color(5, 150, 105)
                     : pct >= 50  ? new Color(234, 179, 8)
                                  : new Color(220, 38, 38);
            bar.setForeground(fg);
            bar.setBackground(selected ? table.getSelectionBackground()
                                       : RetailThemeManager.CARD_BG);
            return bar;
        }
    }
}
