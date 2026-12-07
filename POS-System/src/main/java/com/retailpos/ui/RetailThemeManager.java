package com.retailpos.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLightLaf;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.event.ActionEvent;

public class RetailThemeManager {
    // ══════════════════════════════════════════════════════════════════════════
    // C5 PLACE HOME GROUND — Premium nightlife POS palette
    // FEEL: dark, sleek, premium nightlife, fast and readable under low light
    // High contrast, large touch targets, calm motion
    // ══════════════════════════════════════════════════════════════════════════
    
    // Dark mode (default) — optimized for nightlife venue low-light conditions
    public static Color PRIMARY    = new Color(74, 14, 30);    // #4A0E1E Deep Wine (primary brand)
    public static Color PRIMARY_DK = new Color(58, 11, 24);    // darker wine
    public static Color ACCENT     = new Color(217, 142, 4);   // #D98E04 Whiskey Amber (primary actions)
    public static Color DANGER     = new Color(220, 38, 38);   // #DC2626 Danger
    public static Color WARNING    = new Color(245, 158, 11);  // #F59E0B Warning
    public static Color NAVY       = new Color(18, 18, 18);    // #121212 Charcoal Black (backgrounds)
    public static Color SURFACE    = new Color(30, 27, 27);    // #1E1B1B Smoke (surfaces)
    public static Color CARD_BG    = new Color(30, 27, 27);    // #1E1B1B Smoke (cards)
    public static Color TEXT       = new Color(245, 235, 221); // #F5EBDD Cream (primary text)
    public static Color TEXT_MUTED = new Color(168, 162, 158); // #A8A29E Muted (secondary text)
    public static Color BORDER     = new Color(60, 54, 54);    // subtle border on dark
    
    // Dark mode full palette (C5 nightlife optimized)
    private static final Color DARK_PRIMARY    = new Color(74, 14, 30);     // #4A0E1E Deep Wine
    private static final Color DARK_PRIMARY_DK = new Color(58, 11, 24);     // darker wine
    private static final Color DARK_ACCENT     = new Color(217, 142, 4);    // #D98E04 Whiskey Amber
    private static final Color DARK_DANGER     = new Color(220, 38, 38);    // #DC2626
    private static final Color DARK_WARNING    = new Color(245, 158, 11);   // #F59E0B
    private static final Color DARK_SUCCESS    = new Color(22, 163, 74);    // #16A34A
    private static final Color DARK_NAVY       = new Color(18, 18, 18);     // #121212 Charcoal Black
    private static final Color DARK_SURFACE    = new Color(30, 27, 27);     // #1E1B1B Smoke
    private static final Color DARK_CARD       = new Color(30, 27, 27);     // #1E1B1B Smoke
    private static final Color DARK_FIELD_BG   = new Color(24, 22, 22);     // slightly darker input fields
    private static final Color DARK_HEADER_BG  = new Color(18, 18, 18);     // #121212 Charcoal
    private static final Color DARK_TEXT       = new Color(245, 235, 221);  // #F5EBDD Cream
    private static final Color DARK_TEXT_MUTED = new Color(168, 162, 158);  // #A8A29E Muted
    private static final Color DARK_BORDER     = new Color(60, 54, 54);     // subtle border
    private static final Color DARK_SELECTION_BG = new Color(74, 14, 30, 100); // Wine with alpha
    private static final Color DARK_SELECTION_FG = new Color(245, 235, 221);   // Cream

    // Light mode (optional fallback — C5 is primarily a dark venue experience)
    private static final Color LIGHT_PRIMARY    = new Color(74, 14, 30);     // #4A0E1E Deep Wine
    private static final Color LIGHT_PRIMARY_DK = new Color(58, 11, 24);
    private static final Color LIGHT_ACCENT     = new Color(217, 142, 4);    // #D98E04 Whiskey Amber
    private static final Color LIGHT_DANGER     = new Color(220, 38, 38);
    private static final Color LIGHT_WARNING    = new Color(245, 158, 11);
    private static final Color LIGHT_SUCCESS    = new Color(22, 163, 74);
    private static final Color LIGHT_NAVY       = new Color(18, 18, 18);
    private static final Color LIGHT_SURFACE    = new Color(250, 248, 246);  // light warm surface
    private static final Color LIGHT_CARD       = Color.WHITE;
    private static final Color LIGHT_HEADER_BG  = new Color(18, 18, 18);
    private static final Color LIGHT_TEXT       = new Color(30, 27, 27);     // dark text on light
    private static final Color LIGHT_TEXT_MUTED = new Color(100, 95, 92);
    private static final Color LIGHT_BORDER     = new Color(203, 198, 195);
    private static final Color LIGHT_SELECTION_BG = new Color(217, 142, 4, 50); // Amber tint
    private static final Color LIGHT_SELECTION_FG = new Color(18, 18, 18);

    private static RetailThemeManager instance;
    private boolean dark = false;
    private String customPrimaryHex = null; // remembers a user-applied brand color across theme toggles

    private RetailThemeManager() {}

    public static RetailThemeManager getInstance() {
        if (instance == null) instance = new RetailThemeManager();
        return instance;
    }
    
    // C5 starts in dark mode by default (nightlife optimized)
    public static final boolean DEFAULT_DARK_MODE = true;

    // ── Theme-change notification ─────────────────────────────────────────────
    // Panels that use hardcoded colour constants can register here to get
    // notified when the theme switches so they can repaint with the new palette.

    @FunctionalInterface
    public interface ThemeChangeListener {
        void onThemeChanged(boolean isDark);
    }

    private final java.util.List<ThemeChangeListener> themeListeners =
        new java.util.concurrent.CopyOnWriteArrayList<>();

    public void addThemeChangeListener(ThemeChangeListener l)    { themeListeners.add(l);    }
    public void removeThemeChangeListener(ThemeChangeListener l) { themeListeners.remove(l); }

    private void fireThemeChanged() {
        for (ThemeChangeListener l : themeListeners) {
            try { l.onThemeChanged(dark); } catch (Exception ignored) {}
        }
    }

    /**
     * Startup-safe theme apply.
     * Sets the LAF, palette and UIDefaults.  Does NOT call
     * {@code updateComponentTreeUI} — at startup no window has been realized
     * yet so UI delegates are uninitialized and that call would NPE.
     * Must be called on the EDT (or before any Swing window is shown).
     */
    public void applyStartup(boolean dark) {
        this.dark = dark;
        try {
            if (dark) FlatDarkLaf.setup(); else FlatLightLaf.setup();
        } catch (Exception e) {
            e.printStackTrace();
        }
        applyPalette(dark);
        applyUiDefaults();
        // Do NOT call fireThemeChanged() at startup — no listeners registered yet
        // and no components to repaint.
    }

    /**
     * Live theme switch (dark ↔ light) called AFTER the main window is visible.
     *
     * Safe sequence (all on EDT):
     *   1. Switch LAF + update palette + UIDefaults
     *   2. updateComponentTreeUI on every displayable window
     *   3. Re-apply custom colour overrides (applyComponentTheme)
     *   4. fireThemeChanged() so custom-painted panels repaint themselves
     *
     * Never called from a background thread.
     */
    public void apply(boolean dark) {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeLater(() -> apply(dark));
            return;
        }
        this.dark = dark;
        try {
            if (dark) FlatDarkLaf.setup(); else FlatLightLaf.setup();
        } catch (Exception e) {
            e.printStackTrace();
        }
        applyPalette(dark);
        if (customPrimaryHex != null) applyPrimaryColor(customPrimaryHex);
        applyUiDefaults();

        // Rebuild UI delegates for every realized window, then re-apply custom colours.
        for (Window w : Window.getWindows()) {
            if (!w.isDisplayable()) continue;
            SwingUtilities.updateComponentTreeUI(w);
            applyComponentTheme(w);
            if (w.isVisible()) w.repaint();
        }
        fireThemeChanged();
    }

    /**
     * Shows a brief overlay spinner while switching theme.
     * Called from the Settings panel dark-mode checkbox.
     *
     * The actual theme work runs on the EDT inside a short Timer tick,
     * giving the overlay window just enough time to appear first.
     */
    public void applyWithOverlay(boolean dark, Window owner) {
        // Build the overlay entirely on the EDT
        Color spinColor = dark ? new Color(96, 165, 250) : new Color(37, 99, 235);
        Color boxBg     = dark ? new Color(30, 41, 59)   : Color.WHITE;
        Color mutedFg   = dark ? new Color(148, 163, 184) : new Color(100, 116, 139);

        JWindow overlay = new JWindow(owner);
        overlay.setBackground(new Color(0, 0, 0, 0));

        JPanel glass = new JPanel(new GridBagLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(0, 0, 0, 150));
                g2.fillRect(0, 0, getWidth(), getHeight());
                g2.dispose();
            }
        };
        glass.setOpaque(false);

        JPanel spinnerBox = new JPanel(new BorderLayout(0, 14)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(boxBg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 20, 20);
                g2.dispose();
            }
        };
        spinnerBox.setOpaque(false);
        spinnerBox.setPreferredSize(new Dimension(180, 130));
        spinnerBox.setBorder(new EmptyBorder(24, 24, 16, 24));

        ThemeSpinner spinner = new ThemeSpinner(spinColor);
        JLabel lbl = new JLabel(dark ? "Switching to Dark Mode…" : "Switching to Light Mode…");
        lbl.setFont(C5Fonts.inter(12));
        lbl.setForeground(mutedFg);
        lbl.setHorizontalAlignment(SwingConstants.CENTER);
        spinnerBox.add(spinner, BorderLayout.CENTER);
        spinnerBox.add(lbl, BorderLayout.SOUTH);
        glass.add(spinnerBox);

        overlay.setContentPane(glass);
        if (owner != null) overlay.setBounds(owner.getBounds());
        else overlay.setSize(Toolkit.getDefaultToolkit().getScreenSize());
        overlay.setVisible(true);
        spinner.start();

        // Allow the overlay one paint cycle to appear, then do the real switch on
        // the EDT using a one-shot Timer (delay = 1 tick ≈ 16 ms).
        // Everything stays on the EDT — no background thread, no threading bugs.
        Timer doSwitch = new Timer(60, null);
        doSwitch.setRepeats(false);
        doSwitch.addActionListener(ev -> {
            doSwitch.stop();
            try {
                apply(dark);   // full safe switch on EDT
            } finally {
                spinner.stop();
                overlay.dispose();
            }
        });
        doSwitch.start();
    }

    public boolean isDark() { return dark; }

    public void applyPrimaryColor(String hexColor) {
        try {
            Color base = Color.decode(hexColor);
            customPrimaryHex = hexColor;
            PRIMARY = dark ? base.brighter() : base;
            PRIMARY_DK = base.darker();
            applyUiDefaults();
        } catch (Exception ignored) {
            customPrimaryHex = null;
            PRIMARY = dark ? DARK_PRIMARY : LIGHT_PRIMARY;
            PRIMARY_DK = dark ? DARK_PRIMARY_DK : LIGHT_PRIMARY_DK;
            applyUiDefaults();
        }
    }

    private void applyPalette(boolean darkMode) {
        if (darkMode) {
            PRIMARY    = DARK_PRIMARY;
            PRIMARY_DK = DARK_PRIMARY_DK;
            ACCENT     = DARK_ACCENT;
            DANGER     = DARK_DANGER;
            WARNING    = DARK_WARNING;
            NAVY       = DARK_NAVY;
            SURFACE    = DARK_SURFACE;
            CARD_BG    = DARK_CARD;
            TEXT       = DARK_TEXT;
            TEXT_MUTED = DARK_TEXT_MUTED;
            BORDER     = DARK_BORDER;
        } else {
            PRIMARY    = LIGHT_PRIMARY;
            PRIMARY_DK = LIGHT_PRIMARY_DK;
            ACCENT     = LIGHT_ACCENT;
            DANGER     = LIGHT_DANGER;
            WARNING    = LIGHT_WARNING;
            NAVY       = LIGHT_NAVY;
            SURFACE    = LIGHT_SURFACE;
            CARD_BG    = LIGHT_CARD;
            TEXT       = LIGHT_TEXT;
            TEXT_MUTED = LIGHT_TEXT_MUTED;
            BORDER     = LIGHT_BORDER;
        }
    }

    private void applyUiDefaults() {
        UIManager.put("Component.arc", 10);
        UIManager.put("Button.arc", 10);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("ProgressBar.arc", 10);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.width", 12);
        UIManager.put("Component.focusColor", PRIMARY);

        // ── Global foreground / background ─────────────────────────────────────
        // Explicitly set on every text-bearing component so light mode is never
        // invisible (near-black TEXT on white/light-grey background).
        UIManager.put("control",          SURFACE);
        UIManager.put("info",             CARD_BG);
        UIManager.put("text",             TEXT);           // AWT text colour key
        UIManager.put("textText",         TEXT);
        UIManager.put("textInactiveText", TEXT_MUTED);
        UIManager.put("Label.foreground", TEXT);
        UIManager.put("CheckBox.foreground",    TEXT);
        UIManager.put("RadioButton.foreground", TEXT);
        UIManager.put("TitledBorder.titleColor",TEXT);
        UIManager.put("Panel.foreground",       TEXT);
        UIManager.put("OptionPane.messageForeground", TEXT);
        UIManager.put("OptionPane.background",  CARD_BG);
        UIManager.put("OptionPane.foreground",  TEXT);

        // ── Tab selection ──────────────────────────────────────────────────────
        UIManager.put("TabbedPane.underlineColor",        PRIMARY);
        UIManager.put("TabbedPane.showTabSeparators",     false);
        UIManager.put("TabbedPane.selectedBackground",    dark ? DARK_CARD   : new Color(239, 246, 255));
        UIManager.put("TabbedPane.selectedForeground",    PRIMARY);
        UIManager.put("TabbedPane.hoverColor",            dark ? new Color(30, 41, 59, 200) : new Color(219, 234, 254));
        UIManager.put("TabbedPane.focusColor",            dark ? DARK_CARD   : new Color(239, 246, 255));
        UIManager.put("TabbedPane.background",            SURFACE);
        UIManager.put("TabbedPane.foreground",            TEXT);

        // ── Button hover / pressed ─────────────────────────────────────────────
        UIManager.put("Button.default.hoverBackground",   PRIMARY_DK);
        UIManager.put("Button.hoverBorderColor",          PRIMARY);
        UIManager.put("Button.pressedBackground",         dark ? new Color(37, 99, 235) : new Color(29, 78, 216));
        UIManager.put("Button.selectedBackground",        dark ? DARK_SELECTION_BG : LIGHT_SELECTION_BG);
        UIManager.put("Button.selectedForeground",        TEXT);
        UIManager.put("Button.background",                CARD_BG);
        UIManager.put("Button.foreground",                TEXT);

        // ── Panels / containers ────────────────────────────────────────────────
        UIManager.put("Panel.background",         SURFACE);
        UIManager.put("Viewport.background",      SURFACE);
        UIManager.put("ScrollPane.background",    SURFACE);

        // ── Table ──────────────────────────────────────────────────────────────
        UIManager.put("Table.background",            CARD_BG);
        UIManager.put("Table.foreground",            TEXT);
        UIManager.put("Table.gridColor",             BORDER);
        UIManager.put("Table.selectionBackground",   selectionBg());
        UIManager.put("Table.selectionForeground",   selectionFg());
        UIManager.put("TableHeader.background",      dark ? DARK_HEADER_BG : SURFACE);
        UIManager.put("TableHeader.foreground",      TEXT);

        // ── Input fields ───────────────────────────────────────────────────────
        UIManager.put("TextField.background",      fieldBg());
        UIManager.put("TextField.foreground",      TEXT);
        UIManager.put("TextField.caretForeground", TEXT);
        UIManager.put("TextField.selectionBackground", selectionBg());
        UIManager.put("TextField.selectionForeground", selectionFg());
        UIManager.put("PasswordField.background",  fieldBg());
        UIManager.put("PasswordField.foreground",  TEXT);
        UIManager.put("PasswordField.caretForeground", TEXT);
        UIManager.put("TextArea.background",       fieldBg());
        UIManager.put("TextArea.foreground",       TEXT);
        UIManager.put("TextArea.caretForeground",  TEXT);
        UIManager.put("ComboBox.background",       fieldBg());
        UIManager.put("ComboBox.foreground",       TEXT);
        UIManager.put("ComboBox.buttonBackground", fieldBg());
        UIManager.put("Spinner.background",        fieldBg());
        UIManager.put("Spinner.foreground",        TEXT);
        UIManager.put("FormattedTextField.background", fieldBg());
        UIManager.put("FormattedTextField.foreground", TEXT);

        // ── Lists / trees ──────────────────────────────────────────────────────
        UIManager.put("List.background",       CARD_BG);
        UIManager.put("List.foreground",       TEXT);
        UIManager.put("List.selectionBackground", selectionBg());
        UIManager.put("List.selectionForeground", selectionFg());
        UIManager.put("Tree.background",       CARD_BG);
        UIManager.put("Tree.foreground",       TEXT);
        UIManager.put("Tree.selectionBackground", selectionBg());
        UIManager.put("Tree.selectionForeground", selectionFg());

        // ── Menus ──────────────────────────────────────────────────────────────
        UIManager.put("Menu.background",       CARD_BG);
        UIManager.put("Menu.foreground",       TEXT);
        UIManager.put("MenuBar.background",    SURFACE);
        UIManager.put("MenuBar.foreground",    TEXT);
        UIManager.put("MenuItem.background",   CARD_BG);
        UIManager.put("MenuItem.foreground",   TEXT);
        UIManager.put("PopupMenu.background",  CARD_BG);
        UIManager.put("PopupMenu.foreground",  TEXT);
        UIManager.put("PopupMenu.border",      BorderFactory.createLineBorder(BORDER));

        // ── Misc ───────────────────────────────────────────────────────────────
        UIManager.put("ToolTip.background",    CARD_BG);
        UIManager.put("ToolTip.foreground",    TEXT);
        UIManager.put("ToolTip.border",        BorderFactory.createLineBorder(BORDER));
        UIManager.put("Separator.foreground",  BORDER);
        UIManager.put("ProgressBar.foreground",PRIMARY);
        UIManager.put("ProgressBar.background",dark ? DARK_CARD : new Color(219, 234, 254));
        UIManager.put("ProgressBar.selectionForeground", dark ? DARK_NAVY : Color.WHITE);
        UIManager.put("ProgressBar.selectionBackground", TEXT);
        UIManager.put("FileChooser.background", SURFACE);
        UIManager.put("FileChooser.foreground", TEXT);
    }

    private void applyComponentTheme(Component component) {
        if (component instanceof JDialog dialog) {
            dialog.getContentPane().setBackground(SURFACE);
        } else if (component instanceof JPanel panel) {
            if (panel.isOpaque()) {
                Color bg = panel.getBackground();
                // Only reset panels that were using a managed palette colour —
                // never touch panels with intentionally custom colours
                // (e.g. the dark navy header, the chart panels, the nav rail).
                if (isManagedBackground(bg)) {
                    boolean hasLineBorder =
                        panel.getBorder() instanceof javax.swing.border.LineBorder
                        || (panel.getBorder() instanceof javax.swing.border.CompoundBorder cb
                            && (cb.getOutsideBorder() instanceof javax.swing.border.LineBorder
                            ||  cb.getInsideBorder()  instanceof javax.swing.border.LineBorder));
                    panel.setBackground(hasLineBorder ? CARD_BG : SURFACE);
                }
            }
        } else if (component instanceof JScrollPane scrollPane) {
            scrollPane.setBackground(SURFACE);
            scrollPane.setBorder(BorderFactory.createLineBorder(BORDER, 1));
            scrollPane.getViewport().setBackground(SURFACE);
        } else if (component instanceof JTable table) {
            table.setBackground(CARD_BG);
            table.setForeground(TEXT);
            table.setGridColor(BORDER);
            table.setSelectionBackground(selectionBg());
            table.setSelectionForeground(selectionFg());
            table.getTableHeader().setBackground(dark ? DARK_HEADER_BG : SURFACE);
            table.getTableHeader().setForeground(TEXT);
        } else if (component instanceof JPasswordField pf) {
            pf.setBackground(fieldBg());
            pf.setForeground(TEXT);
            pf.setCaretColor(TEXT);
        } else if (component instanceof JTextField tf) {
            tf.setBackground(fieldBg());
            tf.setForeground(TEXT);
            tf.setCaretColor(TEXT);
            tf.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1, true),
                new EmptyBorder(10, 14, 10, 14)));
        } else if (component instanceof JTextArea ta) {
            ta.setBackground(fieldBg());
            ta.setForeground(TEXT);
            ta.setCaretColor(TEXT);
        } else if (component instanceof JComboBox<?> cb) {
            cb.setBackground(fieldBg());
            cb.setForeground(TEXT);
        } else if (component instanceof JSpinner sp) {
            sp.setBackground(fieldBg());
            sp.setForeground(TEXT);
            if (sp.getEditor() instanceof JSpinner.DefaultEditor ed) {
                ed.getTextField().setBackground(fieldBg());
                ed.getTextField().setForeground(TEXT);
                ed.getTextField().setCaretColor(TEXT);
            }
        } else if (component instanceof JCheckBox cb) {
            cb.setForeground(TEXT);
            if (cb.getParent() != null && isManagedBackground(cb.getParent().getBackground()))
                cb.setBackground(cb.getParent().getBackground());
        } else if (component instanceof JTabbedPane tp) {
            tp.setBackground(SURFACE);
            tp.setForeground(TEXT);
        } else if (component instanceof JButton btn) {
            Color bg = btn.getBackground();
            if (bg != null) {
                if (isColorClose(bg, LIGHT_PRIMARY) || isColorClose(bg, DARK_PRIMARY)) {
                    btn.setBackground(PRIMARY);
                    btn.setForeground(dark ? DARK_NAVY : Color.WHITE);
                } else if (isColorClose(bg, LIGHT_ACCENT) || isColorClose(bg, DARK_ACCENT)) {
                    btn.setBackground(ACCENT);
                    btn.setForeground(dark ? DARK_NAVY : Color.WHITE);
                } else if (isColorClose(bg, LIGHT_DANGER) || isColorClose(bg, DARK_DANGER)) {
                    btn.setBackground(DANGER);
                    btn.setForeground(dark ? DARK_NAVY : Color.WHITE);
                } else if (isManagedBackground(bg) || bg.equals(Color.WHITE)) {
                    btn.setBackground(CARD_BG);
                    btn.setForeground(TEXT);
                }
            }
        } else if (component instanceof JLabel label) {
            if (isManagedLabelColor(label.getForeground()))
                label.setForeground(label.getFont().isBold() ? TEXT : TEXT_MUTED);
        }

        if (component instanceof Container container) {
            for (Component child : container.getComponents())
                applyComponentTheme(child);
        }
    }

    /** True when bg is one of the managed palette surface/card colours from either theme.
     *  Public so MainFrame.refreshAllPanelBackgrounds can use it. */
    public static boolean isManagedBackground(Color bg) {
        if (bg == null) return false;
        if (bg.equals(LIGHT_SURFACE) || bg.equals(Color.WHITE))           return true; // light
        if (bg.equals(DARK_SURFACE)  || bg.equals(DARK_CARD))             return true; // dark
        // Also catch the current live values in case they've already been updated once
        if (bg.equals(SURFACE) || bg.equals(CARD_BG))                     return true;
        return false;
    }

    // ── Button factory ────────────────────────────────────────────────────────

    public static JButton primaryButton(String text) { return primaryButton(text, null); }

    public static JButton primaryButton(String text, String iconName) {
        JButton b = new JButton(text);
        if (iconName != null) b.setIcon(Icons.get(iconName, 18));
        b.setBackground(PRIMARY);
        b.setForeground(getInstance().isDark() ? DARK_NAVY : Color.WHITE);
        b.setFont(C5Fonts.interSemiBold(14));
        b.setFocusPainted(false); b.setBorderPainted(false);
        b.setIconTextGap(8);
        b.setBorder(new EmptyBorder(11, 20, 11, 20));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setMinimumSize(new Dimension(100, 44));
        return b;
    }

    public static JButton successButton(String text) { return successButton(text, null); }

    public static JButton successButton(String text, String iconName) {
        JButton b = new JButton(text);
        if (iconName != null) b.setIcon(Icons.get(iconName, 18));
        b.setBackground(ACCENT);
        b.setForeground(getInstance().isDark() ? DARK_NAVY : Color.WHITE);
        b.setFont(C5Fonts.interSemiBold(14));
        b.setFocusPainted(false); b.setBorderPainted(false);
        b.setIconTextGap(8);
        b.setBorder(new EmptyBorder(11, 20, 11, 20));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setMinimumSize(new Dimension(100, 44));
        return b;
    }

    public static JButton dangerButton(String text) { return dangerButton(text, null); }

    public static JButton dangerButton(String text, String iconName) {
        JButton b = new JButton(text);
        if (iconName != null) b.setIcon(Icons.get(iconName, 18));
        b.setBackground(DANGER);
        b.setForeground(getInstance().isDark() ? DARK_NAVY : Color.WHITE);
        b.setFont(C5Fonts.interSemiBold(14));
        b.setFocusPainted(false); b.setBorderPainted(false);
        b.setIconTextGap(8);
        b.setBorder(new EmptyBorder(11, 20, 11, 20));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setMinimumSize(new Dimension(100, 44));
        return b;
    }

    public static JButton secondaryButton(String text) { return secondaryButton(text, null); }

    public static JButton secondaryButton(String text, String iconName) {
        JButton b = new JButton(text);
        if (iconName != null) b.setIcon(Icons.get(iconName, 16));
        b.setBackground(CARD_BG); b.setForeground(TEXT);
        b.setFont(C5Fonts.inter(13));
        b.setFocusPainted(false);
        b.setIconTextGap(7);
        b.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER, 1, true), new EmptyBorder(10, 16, 10, 16)));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setMinimumSize(new Dimension(80, 42));
        return b;
    }

    // ── Field factory ─────────────────────────────────────────────────────────

    public static JTextField styledField() {
        JTextField f = new JTextField();
        f.setFont(C5Fonts.inter(14));
        f.setBackground(getInstance().fieldBg());
        f.setForeground(TEXT);
        f.setCaretColor(TEXT);
        f.setPreferredSize(new Dimension(200, 44));
        f.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER, 1, true), new EmptyBorder(10, 14, 10, 14)));
        return f;
    }

    public static JPasswordField styledPasswordField() {
        JPasswordField f = new JPasswordField();
        f.setFont(C5Fonts.inter(14));
        f.setBackground(getInstance().fieldBg());
        f.setForeground(TEXT);
        f.setCaretColor(TEXT);
        f.setPreferredSize(new Dimension(200, 44));
        f.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER, 1, true), new EmptyBorder(10, 14, 10, 14)));
        return f;
    }

    // ── Label factory ─────────────────────────────────────────────────────────

    public static JLabel headerLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(C5Fonts.outfitSemiBold(24));
        l.setForeground(TEXT);
        return l;
    }

    public static JLabel subLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(C5Fonts.inter(14));
        l.setForeground(TEXT_MUTED);
        return l;
    }

    // ── Panel / table helpers ─────────────────────────────────────────────────

    public static JPanel card() {
        JPanel p = new JPanel();
        p.setBackground(CARD_BG);
        p.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER, 1, true), new EmptyBorder(16, 16, 16, 16)));
        return p;
    }

    public static JTable styledTable(javax.swing.table.TableModel model) {
        JTable t = new JTable(model) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        t.setRowHeight(42);
        t.setFont(C5Fonts.interTabular(14));  // Tabular digits for money columns
        t.getTableHeader().setFont(C5Fonts.interSemiBold(13));
        t.getTableHeader().setPreferredSize(new Dimension(0, 40));
        t.getTableHeader().setBackground(getInstance().isDark() ? DARK_HEADER_BG : SURFACE);
        t.getTableHeader().setForeground(TEXT);
        t.setBackground(CARD_BG);
        t.setForeground(TEXT);
        t.setShowVerticalLines(false);
        t.setGridColor(BORDER);
        t.setSelectionBackground(getInstance().selectionBg());
        t.setSelectionForeground(getInstance().selectionFg());
        t.setAutoCreateRowSorter(true);
        return t;
    }

    public static JScrollPane scroll(Component c) {
        JScrollPane sp = new JScrollPane(c);
        sp.setBorder(BorderFactory.createLineBorder(BORDER, 1));
        sp.getVerticalScrollBar().setUnitIncrement(16);
        return sp;
    }

    /** Metric card for dashboard: title + big value */
    public static JPanel metricCard(String title, String value, Color valueColor) {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setBackground(CARD_BG);
        p.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(BORDER, 1, true), new EmptyBorder(18, 20, 18, 20)));
        JLabel t = new JLabel(title);
        t.setFont(C5Fonts.inter(13));
        t.setForeground(TEXT_MUTED);
        JLabel v = new JLabel(value);
        v.setFont(C5Fonts.outfitSemiBold(26));  // Outfit for large numbers
        v.setForeground(valueColor != null ? valueColor : TEXT);
        p.add(t, BorderLayout.NORTH);
        p.add(v, BorderLayout.CENTER);
        return p;
    }

    public Color fieldBg() { return dark ? DARK_FIELD_BG : Color.WHITE; }
    public Color selectionBg() { return dark ? DARK_SELECTION_BG : LIGHT_SELECTION_BG; }
    public Color selectionFg() { return dark ? DARK_SELECTION_FG : LIGHT_SELECTION_FG; }

    private boolean isManagedLabelColor(Color color) {
        return color == null
            || Color.BLACK.equals(color)
            || LIGHT_TEXT.equals(color)
            || LIGHT_TEXT_MUTED.equals(color)
            || DARK_TEXT.equals(color)
            || DARK_TEXT_MUTED.equals(color);
    }

    /** Returns true if two colors are within a small Euclidean distance (tolerance ~40). */
    private static boolean isColorClose(Color a, Color b) {
        if (a == null || b == null) return false;
        int dr = a.getRed()   - b.getRed();
        int dg = a.getGreen() - b.getGreen();
        int db = a.getBlue()  - b.getBlue();
        return (dr*dr + dg*dg + db*db) < 1600; // 40^2
    }

    // ── Animated arc spinner used during theme switching ──────────────────────

    public static class ThemeSpinner extends JPanel {
        private final Color color;
        private float angle = 0;
        private Timer timer;

        public ThemeSpinner(Color color) {
            this.color = color;
            setOpaque(false);
            setPreferredSize(new Dimension(48, 48));
        }

        public void start() {
            timer = new Timer(16, (ActionEvent e) -> {
                angle = (angle + 6) % 360;
                repaint();
            });
            timer.start();
        }

        public void stop() {
            if (timer != null) timer.stop();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int size = Math.min(getWidth(), getHeight()) - 6;
            int x = (getWidth()  - size) / 2;
            int y = (getHeight() - size) / 2;
            float stroke = size * 0.12f;
            g2.setStroke(new BasicStroke(stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            // Track
            g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 40));
            g2.drawOval(x, y, size, size);
            // Arc
            g2.setColor(color);
            g2.draw(new Arc2D.Float(x, y, size, size, angle, 100, Arc2D.OPEN));
            g2.dispose();
        }
    }
}
