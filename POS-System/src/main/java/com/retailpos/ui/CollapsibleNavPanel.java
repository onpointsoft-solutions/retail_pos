package com.retailpos.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * CollapsibleNavPanel — a custom left-side navigation rail that can be
 * expanded (icon + label) or collapsed (icon only) by the user.
 *
 * <h3>Usage</h3>
 * <pre>
 *   CollapsibleNavPanel nav = new CollapsibleNavPanel(contentCardPanel);
 *   nav.addItem("Sales",     Icons.get("cart",      22), salesPanel);
 *   nav.addItem("Dashboard", Icons.get("dashboard", 22), dashboardPanel);
 *   // ...
 *   frame.add(nav,              BorderLayout.WEST);
 *   frame.add(contentCardPanel, BorderLayout.CENTER);
 * </pre>
 *
 * The panel fires a {@link NavSelectionListener} whenever the active item
 * changes, so callers can react (e.g. update a status-bar label).
 */
public class CollapsibleNavPanel extends JPanel {

    // ── Sizing constants ──────────────────────────────────────────────────────
    public  static final int EXPANDED_W  = 190;   // width when labels are visible
    public  static final int COLLAPSED_W = 56;    // width when icon-only
    private static final int ITEM_H      = 46;    // height of each nav row
    private static final int ANIM_MS     = 160;   // collapse animation duration (ms)
    private static final int ANIM_TICK   = 12;    // animation tick interval (ms)

    // ── Colours — read from RetailThemeManager at paint-time so they
    //             update correctly when switching light ↔ dark mode.       ──────
    // Nav rail always has a dark background regardless of app theme.
    // We keep a separate set so the sidebar stays readable in both modes.
    private static Color navBg()       { return new Color(15,  23,  42); }
    private static Color navHover()    { return new Color(30,  41,  59); }
    private static Color navActive()   { return RetailThemeManager.PRIMARY; }
    private static Color navText()     { return new Color(203, 213, 225); }
    private static Color navMuted()    { return new Color(100, 116, 139); }
    private static Color toggleBg()    { return new Color(30,  41,  59); }
    private static Color divider()     { return new Color(30,  41,  59); }

    // ── State ─────────────────────────────────────────────────────────────────
    private boolean collapsed       = false;
    private int     currentWidth    = EXPANDED_W;
    private int     animTarget      = EXPANDED_W;
    private Timer   animTimer;

    private int     selectedIndex   = 0;

    // ── Children ──────────────────────────────────────────────────────────────
    private final JPanel              itemContainer;
    private final JPanel              contentHost;   // CardLayout panel to switch content
    private final CardLayout          cardLayout;
    private final List<NavItem>       items         = new ArrayList<>();
    private final List<NavSelectionListener> listeners = new ArrayList<>();

    // ── Toggle button ─────────────────────────────────────────────────────────
    private final JButton toggleBtn;

    // ─────────────────────────────────────────────────────────────────────────

    /**
     * @param contentHost  A JPanel with CardLayout where tab content is shown.
     *                     CollapsibleNavPanel will call
     *                     {@code cardLayout.show(contentHost, title)} on
     *                     selection changes.
     */
    public CollapsibleNavPanel(JPanel contentHost) {
        this.contentHost = contentHost;
        this.cardLayout  = (CardLayout) contentHost.getLayout();

        setLayout(new BorderLayout(0, 0));
        setBackground(navBg());
        setPreferredSize(new Dimension(EXPANDED_W, 0));
        setMinimumSize(new Dimension(COLLAPSED_W, 0));

        // ── Toggle button (top) ───────────────────────────────────────────────
        final JPanel topBar = new JPanel(new BorderLayout());
        topBar.setBackground(navBg());
        topBar.setBorder(new EmptyBorder(6, 0, 6, 0));

        toggleBtn = buildToggleButton();
        topBar.add(toggleBtn, BorderLayout.CENTER);
        add(topBar, BorderLayout.NORTH);

        // ── Item list ─────────────────────────────────────────────────────────
        itemContainer = new JPanel();
        itemContainer.setLayout(new BoxLayout(itemContainer, BoxLayout.Y_AXIS));
        itemContainer.setBackground(navBg());
        itemContainer.setBorder(new EmptyBorder(4, 0, 4, 0));

        final JScrollPane scroll = new JScrollPane(itemContainer,
            JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(navBg());
        scroll.setBackground(navBg());
        scroll.getVerticalScrollBar().setUnitIncrement(ITEM_H);
        add(scroll, BorderLayout.CENTER);

        // ── Bottom spacer ─────────────────────────────────────────────────────
        final JPanel bottom = new JPanel();
        bottom.setBackground(navBg());
        bottom.setPreferredSize(new Dimension(0, 8));
        add(bottom, BorderLayout.SOUTH);

        // ── Theme change listener — registered AFTER all fields are initialized
        RetailThemeManager.getInstance().addThemeChangeListener(isDark -> {
            setBackground(navBg());
            itemContainer.setBackground(navBg());
            scroll.getViewport().setBackground(navBg());
            scroll.setBackground(navBg());
            bottom.setBackground(navBg());
            topBar.setBackground(navBg());
            toggleBtn.setBackground(toggleBg());
            toggleBtn.setForeground(navMuted());
            // Repaint all nav item rows so they pick up the new active/hover colours
            for (NavItem item : items) item.row.repaint();
            repaint();
        });
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Adds a navigation item that is always visible (no permission guard).
     * The component is registered with the content host's CardLayout under the given title.
     */
    public void addItem(String title, Icon icon, Component content) {
        addItem(title, icon, content, null);
    }

    /**
     * Adds a navigation item that is only shown when the current user has
     * {@code requiredPermission}.  Pass {@code null} for items that are
     * always visible (e.g. Sales for every role).
     */
    public void addItem(String title, Icon icon, Component content, String requiredPermission) {
        // Check permission — skip the item entirely if the user lacks it
        if (requiredPermission != null) {
            com.retailpos.model.User u =
                com.retailpos.service.AuthService.getInstance().getCurrentUser();
            if (u == null || !u.hasPermission(requiredPermission)) return;
        }

        int index = items.size();
        contentHost.add(content, title);

        NavItemPanel row = new NavItemPanel(title, icon, index);
        items.add(new NavItem(title, icon, content, row));
        itemContainer.add(row);

        if (index == 0) selectIndex(0);
    }

    /** Adds a visual divider line between items. */
    public void addSeparator() {
        JSeparator sep = new JSeparator(SwingConstants.HORIZONTAL);
        sep.setForeground(divider());
        sep.setBackground(navBg());
        sep.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        itemContainer.add(Box.createVerticalStrut(4));
        itemContainer.add(sep);
        itemContainer.add(Box.createVerticalStrut(4));
    }

    /** Programmatically selects the tab at the given zero-based index. */
    public void selectIndex(int index) {
        if (index < 0 || index >= items.size()) return;
        int prev = selectedIndex;
        selectedIndex = index;
        if (prev != index && prev < items.size())
            items.get(prev).row.repaint();
        items.get(index).row.repaint();
        cardLayout.show(contentHost, items.get(index).title);
        fireSelectionChanged(index);
    }

    /** Returns the currently selected index. */
    public int getSelectedIndex() { return selectedIndex; }

    /** Returns the title of the currently selected item. */
    public String getSelectedTitle() {
        return selectedIndex < items.size() ? items.get(selectedIndex).title : "";
    }

    public void addSelectionListener(NavSelectionListener l) { listeners.add(l); }
    public void removeSelectionListener(NavSelectionListener l) { listeners.remove(l); }

    /** Returns true when the nav rail is in icon-only mode. */
    public boolean isCollapsed() { return collapsed; }

    /** Expands or collapses the nav rail programmatically. */
    public void setCollapsed(boolean collapse) {
        if (collapsed == collapse) return;
        toggleCollapse();
    }

    // ── Collapse / expand animation ───────────────────────────────────────────

    private void toggleCollapse() {
        collapsed  = !collapsed;
        animTarget = collapsed ? COLLAPSED_W : EXPANDED_W;
        updateToggleIcon();

        if (animTimer != null && animTimer.isRunning()) animTimer.stop();

        animTimer = new Timer(ANIM_TICK, null);
        animTimer.addActionListener(e -> {
            int step = (int) Math.ceil(Math.abs(animTarget - currentWidth) * 0.25);
            if (step < 1) step = 1;

            if (currentWidth < animTarget) {
                currentWidth = Math.min(currentWidth + step, animTarget);
            } else {
                currentWidth = Math.max(currentWidth - step, animTarget);
            }

            setPreferredSize(new Dimension(currentWidth, 0));
            revalidate();
            itemContainer.repaint();

            if (currentWidth == animTarget) {
                animTimer.stop();
                // Rerender all rows to show/hide labels
                for (NavItem item : items) item.row.repaint();
            }
        });
        animTimer.setCoalesce(true);
        animTimer.start();
    }

    private void updateToggleIcon() {
        toggleBtn.setText(collapsed ? "»" : "«");
        toggleBtn.setToolTipText(collapsed ? "Expand navigation" : "Collapse navigation");
    }

    // ── Toggle button ─────────────────────────────────────────────────────────

    private JButton buildToggleButton() {
        JButton btn = new JButton("«");
        btn.setToolTipText("Collapse navigation  [Ctrl+\\]");
        btn.setFont(new Font("Segoe UI", Font.BOLD, 16));
        btn.setForeground(navMuted());
        btn.setBackground(toggleBg());
        btn.setOpaque(true);
        btn.setContentAreaFilled(true);
        btn.setBorderPainted(false);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setAlignmentX(Component.CENTER_ALIGNMENT);
        btn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        btn.setPreferredSize(new Dimension(Integer.MAX_VALUE, 36));
        btn.setBorder(new EmptyBorder(4, 8, 4, 8));

        btn.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                btn.setForeground(Color.WHITE); btn.repaint();
            }
            @Override public void mouseExited(MouseEvent e) {
                btn.setForeground(navMuted()); btn.repaint();
            }
        });
        btn.addActionListener(e -> toggleCollapse());
        return btn;
    }

    // ── Event firing ──────────────────────────────────────────────────────────

    private void fireSelectionChanged(int index) {
        for (NavSelectionListener l : listeners) l.onNavItemSelected(index,
            index < items.size() ? items.get(index).title : "");
    }

    // ── Data record ──────────────────────────────────────────────────────────

    private class NavItem {
        final String       title;
        final Icon         icon;
        final Component    content;
        final NavItemPanel row;
        NavItem(String title, Icon icon, Component content, NavItemPanel row) {
            this.title = title; this.icon = icon;
            this.content = content; this.row = row;
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  NavItemPanel — single row in the nav rail
    // ═════════════════════════════════════════════════════════════════════════

    private class NavItemPanel extends JPanel {
        private final String  title;
        private final Icon    icon;
        private final int     index;
        private boolean       hovered = false;

        NavItemPanel(String title, Icon icon, int index) {
            this.title = title;
            this.icon  = icon;
            this.index = index;

            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, ITEM_H));
            setPreferredSize(new Dimension(EXPANDED_W, ITEM_H));

            // Tooltip always shows the title (especially useful when collapsed)
            setToolTipText(title);

            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) {
                    hovered = true; repaint();
                }
                @Override public void mouseExited(MouseEvent e) {
                    hovered = false; repaint();
                }
                @Override public void mouseClicked(MouseEvent e) {
                    selectIndex(index);
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,     RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();
            boolean active = (index == selectedIndex);

            // Background
            if (active) {
                g2.setColor(navActive());
                int pad = 6;
                g2.fill(new RoundRectangle2D.Float(pad, 4, w - pad * 2, h - 8, 8, 8));
            } else if (hovered) {
                g2.setColor(navHover());
                int pad = 6;
                g2.fill(new RoundRectangle2D.Float(pad, 4, w - pad * 2, h - 8, 8, 8));
            }

            // Active left accent bar
            if (active) {
                g2.setColor(Color.WHITE);
                g2.fillRoundRect(0, h / 4, 3, h / 2, 3, 3);
            }

            // Icon placement
            int iconSize = 20;
            int iconX;
            int iconY = (h - iconSize) / 2;

            if (collapsed || currentWidth <= COLLAPSED_W + 8) {
                iconX = (w - iconSize) / 2;
            } else {
                iconX = 14;
            }

            if (icon != null) {
                icon.paintIcon(this, g2, iconX, iconY);
            }

            // Label — fades in/out during animation
            float labelAlpha = Math.min(1f,
                Math.max(0f, (float)(currentWidth - COLLAPSED_W - 10) / 40f));

            if (labelAlpha > 0.01f) {
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, labelAlpha));
                g2.setColor(active ? Color.WHITE : navText());
                g2.setFont(new Font("Segoe UI", active ? Font.BOLD : Font.PLAIN, 13));
                FontMetrics fm = g2.getFontMetrics();
                int textX = iconX + iconSize + 10;
                int textY = (h + fm.getAscent() - fm.getDescent()) / 2;
                String lbl = title;
                int maxW = w - textX - 8;
                if (fm.stringWidth(lbl) > maxW && maxW > 20) {
                    while (lbl.length() > 1 && fm.stringWidth(lbl + "…") > maxW)
                        lbl = lbl.substring(0, lbl.length() - 1);
                    lbl += "…";
                }
                g2.drawString(lbl, textX, textY);
            }

            g2.dispose();
        }
    }

    // ── Listener interface ────────────────────────────────────────────────────

    @FunctionalInterface
    public interface NavSelectionListener {
        void onNavItemSelected(int index, String title);
    }
}
