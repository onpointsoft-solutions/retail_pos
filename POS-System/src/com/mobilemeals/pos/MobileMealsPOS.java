package com.mobilemeals.pos;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import javax.swing.*;
import javax.swing.border.*;
import java.awt.*;
import java.awt.event.*;
import java.text.DecimalFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * BizFlow Restaurant POS — Main Application Window
 * Full-featured restaurant point-of-sale with table management,
 * order types (Dine-In / Takeaway / Delivery), kitchen tickets and reports.
 */
public class MobileMealsPOS extends JFrame {

    // ── Palette ───────────────────────────────────────────────────────────────
    static final Color BRAND        = new Color(198, 54, 42);   // restaurant red
    static final Color BRAND_DARK   = new Color(160, 36, 26);
    static final Color SURFACE      = new Color(248, 246, 243); // warm off-white
    static final Color CARD_BG      = Color.WHITE;
    static final Color SIDEBAR_BG   = new Color(30, 22, 18);    // dark espresso
    static final Color SIDEBAR_TEXT = new Color(235, 225, 215);
    static final Color SIDEBAR_SEL  = new Color(198, 54, 42);
    static final Color TEXT_DARK    = new Color(28, 20, 15);
    static final Color TEXT_MUTED   = new Color(120, 105, 95);
    static final Color BORDER_COLOR = new Color(220, 210, 200);
    static final Color SUCCESS      = new Color(39, 174, 96);
    static final Color WARNING      = new Color(230, 126, 34);
    static final Color DANGER       = new Color(192, 57, 43);

    // ── Config ────────────────────────────────────────────────────────────────
    private static final String APP_NAME    = "BizFlow Restaurant POS";
    private static final String APP_VERSION = "2.1.0";
    static final String  CURRENCY   = "KES";

    // ── Session & managers ────────────────────────────────────────────────────
    RestaurantSession session;
    OrderManager      orderManager;
    MenuManager       menuManager;
    ReportManager     reportManager;

    // ── UI ────────────────────────────────────────────────────────────────────
    private JLabel     lblRestaurantName;
    private JLabel     lblDateTime;
    private JLabel     lblUser;
    private JLabel     lblConnectionStatus;
    private JLabel     lblActiveOrders;
    private CardLayout cardLayout;
    private JPanel     contentPanel;

    // Nav buttons
    private JButton btnDashboard;
    private JButton btnNewOrder;
    private JButton btnOrders;
    private JButton btnTables;
    private JButton btnMenu;
    private JButton btnReports;
    private JButton btnSettings;
    private JButton btnLogout;

    // Content panels (created on demand / lazily)
    private DashboardPanel   dashboardPanel;
    private OrderEntryPanel  orderEntryPanel;
    private ActiveOrdersPanel activeOrdersPanel;
    private TableManagementPanel tablePanel;
    private MenuManagementPanel  menuMgmtPanel;
    private ReportsPanel     reportsPanel;
    private SettingsPanel    settingsPanel;

    // ── Constructor ───────────────────────────────────────────────────────────
    public MobileMealsPOS() {
        session       = new RestaurantSession();
        orderManager  = new OrderManager();
        menuManager   = new MenuManager();
        reportManager = new ReportManager();

        applyTheme(false);
        buildUI();
        setupEventHandlers();
        startClock();
        startOrderCountRefresh();
        showPanel("Dashboard");
    }

    // ── Theme ─────────────────────────────────────────────────────────────────
    static void applyTheme(boolean dark) {
        try {
            if (dark) FlatDarkLaf.setup(); else FlatLightLaf.setup();
        } catch (Exception ignored) {}
        UIManager.put("Button.arc",          12);
        UIManager.put("Component.arc",       10);
        UIManager.put("TextComponent.arc",   8);
        UIManager.put("ScrollBar.width",     10);
        UIManager.put("ScrollBar.thumbArc",  999);
    }

    // ── UI build ──────────────────────────────────────────────────────────────
    private void buildUI() {
        setTitle(APP_NAME + "  v" + APP_VERSION);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1280, 800));
        setSize(1440, 900);
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(SURFACE);
        root.add(buildHeader(),  BorderLayout.NORTH);
        root.add(buildSidebar(), BorderLayout.WEST);
        root.add(buildContent(), BorderLayout.CENTER);
        root.add(buildStatusBar(), BorderLayout.SOUTH);
        setContentPane(root);
    }

    // ── Header ────────────────────────────────────────────────────────────────
    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(16, 0));
        header.setBackground(BRAND);
        header.setBorder(new EmptyBorder(0, 20, 0, 20));
        header.setPreferredSize(new Dimension(0, 72));

        // Left — logo + restaurant name
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);

        JLabel icon = new JLabel("🍽");
        icon.setFont(new Font("Segoe UI Emoji", Font.PLAIN, 28));
        icon.setForeground(Color.WHITE);

        JPanel nameBlock = new JPanel();
        nameBlock.setLayout(new BoxLayout(nameBlock, BoxLayout.Y_AXIS));
        nameBlock.setOpaque(false);

        JLabel appLabel = new JLabel(APP_NAME);
        appLabel.setFont(new Font("Segoe UI", Font.BOLD, 18));
        appLabel.setForeground(Color.WHITE);

        lblRestaurantName = new JLabel(session.getRestaurantName() != null
                ? session.getRestaurantName() : "Restaurant");
        lblRestaurantName.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        lblRestaurantName.setForeground(new Color(255, 200, 195));

        nameBlock.add(appLabel);
        nameBlock.add(lblRestaurantName);
        left.add(icon);
        left.add(nameBlock);

        // Right — datetime + user
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 20, 0));
        right.setOpaque(false);

        lblDateTime = new JLabel();
        lblDateTime.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        lblDateTime.setForeground(Color.WHITE);

        lblUser = new JLabel("Not logged in");
        lblUser.setFont(new Font("Segoe UI", Font.BOLD, 13));
        lblUser.setForeground(Color.WHITE);
        lblUser.setIcon(iconLabel("👤", 14));

        right.add(lblDateTime);
        right.add(lblUser);

        header.add(left,  BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    // ── Sidebar ───────────────────────────────────────────────────────────────
    private JPanel buildSidebar() {
        JPanel sidebar = new JPanel(new BorderLayout());
        sidebar.setBackground(SIDEBAR_BG);
        sidebar.setPreferredSize(new Dimension(210, 0));

        JPanel nav = new JPanel();
        nav.setLayout(new BoxLayout(nav, BoxLayout.Y_AXIS));
        nav.setBackground(SIDEBAR_BG);
        nav.setBorder(new EmptyBorder(16, 10, 16, 10));

        btnDashboard  = navBtn("📊", "Dashboard");
        btnNewOrder   = navBtn("➕", "New Order");
        btnOrders     = navBtn("📋", "Active Orders");
        btnTables     = navBtn("🪑", "Tables");
        btnMenu       = navBtn("📖", "Menu");
        btnReports    = navBtn("📈", "Reports");
        btnSettings   = navBtn("⚙", "Settings");
        btnLogout     = navBtn("🚪", "Logout");

        // Active order badge on "Active Orders" button
        lblActiveOrders = new JLabel("0");
        lblActiveOrders.setFont(new Font("Segoe UI", Font.BOLD, 10));
        lblActiveOrders.setForeground(Color.WHITE);
        lblActiveOrders.setBackground(BRAND);
        lblActiveOrders.setOpaque(true);
        lblActiveOrders.setBorder(new EmptyBorder(1, 5, 1, 5));
        lblActiveOrders.setVisible(false);

        nav.add(btnDashboard);
        nav.add(Box.createVerticalStrut(4));
        nav.add(btnNewOrder);
        nav.add(Box.createVerticalStrut(4));
        nav.add(btnOrders);
        nav.add(Box.createVerticalStrut(4));
        nav.add(btnTables);
        nav.add(Box.createVerticalStrut(4));
        nav.add(btnMenu);
        nav.add(Box.createVerticalStrut(4));
        nav.add(btnReports);
        nav.add(Box.createVerticalStrut(4));
        nav.add(btnSettings);
        nav.add(Box.createVerticalGlue());
        nav.add(btnLogout);

        sidebar.add(nav, BorderLayout.CENTER);
        return sidebar;
    }

    private JButton navBtn(String emoji, String label) {
        JButton b = new JButton(emoji + "  " + label);
        b.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        b.setForeground(SIDEBAR_TEXT);
        b.setBackground(SIDEBAR_BG);
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setBorderPainted(false);
        b.setFocusPainted(false);
        b.setContentAreaFilled(true);
        b.setOpaque(true);
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        b.setPreferredSize(new Dimension(190, 48));
        b.setBorder(new EmptyBorder(0, 12, 0, 12));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        b.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                if (!b.getBackground().equals(SIDEBAR_SEL)) b.setBackground(new Color(55, 38, 30));
            }
            @Override public void mouseExited(MouseEvent e) {
                if (!b.getBackground().equals(SIDEBAR_SEL)) b.setBackground(SIDEBAR_BG);
            }
        });
        return b;
    }

    // ── Content area ──────────────────────────────────────────────────────────
    private JPanel buildContent() {
        cardLayout   = new CardLayout();
        contentPanel = new JPanel(cardLayout);
        contentPanel.setBackground(SURFACE);

        dashboardPanel   = new DashboardPanel(this);
        orderEntryPanel  = new OrderEntryPanel(orderManager, menuManager, session);
        activeOrdersPanel= new ActiveOrdersPanel(orderManager, this);
        tablePanel       = new TableManagementPanel(orderManager, this);
        menuMgmtPanel    = new MenuManagementPanel(menuManager);
        reportsPanel     = new ReportsPanel(reportManager, session);
        settingsPanel    = new SettingsPanel(session, this);

        contentPanel.add(dashboardPanel,    "Dashboard");
        contentPanel.add(orderEntryPanel,   "NewOrder");
        contentPanel.add(activeOrdersPanel, "Orders");
        contentPanel.add(tablePanel,        "Tables");
        contentPanel.add(menuMgmtPanel,     "Menu");
        contentPanel.add(reportsPanel,      "Reports");
        contentPanel.add(settingsPanel,     "Settings");

        return contentPanel;
    }

    // ── Status bar ────────────────────────────────────────────────────────────
    private JPanel buildStatusBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBackground(new Color(42, 30, 22));
        bar.setBorder(new EmptyBorder(4, 16, 4, 16));
        bar.setPreferredSize(new Dimension(0, 28));

        JLabel version = new JLabel("BizFlow Restaurant POS  v" + APP_VERSION + "  |  Offline-ready");
        version.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        version.setForeground(new Color(150, 130, 120));

        lblConnectionStatus = new JLabel("● Ready");
        lblConnectionStatus.setFont(new Font("Segoe UI", Font.BOLD, 11));
        lblConnectionStatus.setForeground(SUCCESS);

        bar.add(version, BorderLayout.WEST);
        bar.add(lblConnectionStatus, BorderLayout.EAST);
        return bar;
    }

    // ── Event wiring ──────────────────────────────────────────────────────────
    private void setupEventHandlers() {
        btnDashboard.addActionListener(e -> showPanel("Dashboard"));
        btnNewOrder .addActionListener(e -> { orderEntryPanel.startNewOrder(); showPanel("NewOrder"); });
        btnOrders   .addActionListener(e -> showPanel("Orders"));
        btnTables   .addActionListener(e -> showPanel("Tables"));
        btnMenu     .addActionListener(e -> showPanel("Menu"));
        btnReports  .addActionListener(e -> showPanel("Reports"));
        btnSettings .addActionListener(e -> showPanel("Settings"));
        btnLogout   .addActionListener(e -> doLogout());

        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                if (JOptionPane.showConfirmDialog(MobileMealsPOS.this,
                        "Exit BizFlow Restaurant POS?", "Confirm Exit",
                        JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                    System.exit(0);
                }
            }
        });
    }

    // ── Panel switching ───────────────────────────────────────────────────────
    void showPanel(String name) {
        cardLayout.show(contentPanel, name);
        // Highlight active nav button
        for (JButton b : new JButton[]{btnDashboard, btnNewOrder, btnOrders,
                btnTables, btnMenu, btnReports, btnSettings}) {
            b.setBackground(SIDEBAR_BG);
            b.setForeground(SIDEBAR_TEXT);
        }
        switch (name) {
            case "Dashboard" -> highlight(btnDashboard);
            case "NewOrder"  -> highlight(btnNewOrder);
            case "Orders"    -> highlight(btnOrders);
            case "Tables"    -> highlight(btnTables);
            case "Menu"      -> highlight(btnMenu);
            case "Reports"   -> highlight(btnReports);
            case "Settings"  -> highlight(btnSettings);
        }
    }

    private void highlight(JButton b) {
        b.setBackground(SIDEBAR_SEL);
        b.setForeground(Color.WHITE);
    }

    // ── Timers ────────────────────────────────────────────────────────────────
    private void startClock() {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("EEE dd MMM  HH:mm:ss");
        new Timer(1000, e -> {
            lblDateTime.setText(fmt.format(LocalDateTime.now()));
            if (session.isLoggedIn()) {
                lblUser.setText("  " + session.getUserName()
                        + " (" + session.getUserRole() + ")");
                lblRestaurantName.setText(session.getRestaurantName() != null
                        ? session.getRestaurantName() : "Restaurant");
            }
        }).start();
    }

    private void startOrderCountRefresh() {
        new Timer(5000, e -> {
            int active = orderManager.getActiveOrderCount();
            lblActiveOrders.setVisible(active > 0);
            lblActiveOrders.setText(String.valueOf(active));
        }).start();
    }

    // ── Logout ────────────────────────────────────────────────────────────────
    private void doLogout() {
        if (JOptionPane.showConfirmDialog(this,
                "Log out of the current session?", "Confirm Logout",
                JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            session.logout();
            dispose();
            SwingUtilities.invokeLater(() -> new MobileMealsPOS().setVisible(true));
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────
    static Icon iconLabel(String emoji, int size) {
        return new Icon() {
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                g.setFont(new Font("Segoe UI Emoji", Font.PLAIN, size));
                g.drawString(emoji, x, y + size);
            }
            @Override public int getIconWidth()  { return size + 4; }
            @Override public int getIconHeight() { return size + 4; }
        };
    }

    static JPanel card(String title) {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setBackground(CARD_BG);
        p.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_COLOR, 1, true),
            new EmptyBorder(14, 16, 14, 16)));
        if (title != null && !title.isEmpty()) {
            JLabel lbl = new JLabel(title);
            lbl.setFont(new Font("Segoe UI", Font.BOLD, 13));
            lbl.setForeground(TEXT_DARK);
            lbl.setBorder(new EmptyBorder(0, 0, 8, 0));
            p.add(lbl, BorderLayout.NORTH);
        }
        return p;
    }

    static JButton primaryBtn(String text) {
        JButton b = new JButton(text);
        b.setBackground(BRAND);
        b.setForeground(Color.WHITE);
        b.setFont(new Font("Segoe UI", Font.BOLD, 13));
        b.setFocusPainted(false);
        b.setBorderPainted(false);
        b.setBorder(new EmptyBorder(10, 20, 10, 20));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    static JButton secondaryBtn(String text) {
        JButton b = new JButton(text);
        b.setBackground(CARD_BG);
        b.setForeground(TEXT_DARK);
        b.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        b.setFocusPainted(false);
        b.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER_COLOR, 1, true),
            new EmptyBorder(9, 18, 9, 18)));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    static DecimalFormat moneyFmt() { return new DecimalFormat("KES #,##0.00"); }

    // ── Entry point ───────────────────────────────────────────────────────────
    public static void main(String[] args) {
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        SwingUtilities.invokeLater(() -> new MobileMealsPOS().setVisible(true));
    }
}
