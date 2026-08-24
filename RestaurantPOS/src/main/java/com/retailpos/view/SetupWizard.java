package com.retailpos.view;

import com.retailpos.model.AppSettings;
import com.retailpos.repository.SettingsRepository;
import com.retailpos.repository.UserRepository;
import com.retailpos.ui.RetailThemeManager;
import com.retailpos.util.AppPaths;
import com.retailpos.util.PasswordUtil;

import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/** First-launch configuration for the restaurant, branding, and administrator account. */
public class SetupWizard extends JDialog {

    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MIN_USERNAME_LENGTH = 3;

    private static final String[] COLOR_OPTIONS = {
        "Restaurant Red (#C0392B)", "Warm Amber (#D97706)", "Forest Green (#059669)",
        "Professional Blue (#2563EB)", "Violet (#7C3AED)"
    };

    private boolean setupComplete;
    private final List<JComponent> formControls = new ArrayList<>();
    private final Border defaultFieldBorder;

    public SetupWizard(Frame parent) {
        super(parent, "Welcome to Restaurant POS", true);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(800, 600));
        setSize(880, 660);
        setLocationRelativeTo(parent);
        defaultFieldBorder = RetailThemeManager.styledField().getBorder();
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) {
                JOptionPane.showMessageDialog(SetupWizard.this,
                    "Setup must be completed before you can use Restaurant POS.",
                    "Setup required", JOptionPane.INFORMATION_MESSAGE);
            }
        });
        buildUi();
    }

    public boolean isSetupComplete() { return setupComplete; }

    private void buildUi() {
        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(RetailThemeManager.SURFACE);

        // ── Header ────────────────────────────────────────────────────────────
        JPanel header = new JPanel();
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setBackground(RetailThemeManager.NAVY);
        header.setBorder(new EmptyBorder(20, 28, 18, 28));
        JLabel titleLbl = new JLabel("Welcome to Restaurant POS");
        titleLbl.setForeground(Color.WHITE);
        titleLbl.setFont(new Font("Segoe UI", Font.BOLD, 24));
        JLabel subtitleLbl = new JLabel("Set up your restaurant in four quick steps and start taking orders.");
        subtitleLbl.setForeground(new Color(253, 186, 116)); // warm orange tint
        subtitleLbl.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        header.add(titleLbl);
        header.add(Box.createVerticalStrut(4));
        header.add(subtitleLbl);
        root.add(header, BorderLayout.NORTH);

        // ── Step 1: Restaurant info ───────────────────────────────────────────
        JPanel storeCard = section("1. Your restaurant",
            "These details appear on customer receipts and throughout the system.");
        JTextField shopName    = (JTextField) addField(storeCard, "Restaurant name *", false);
        JTextField address     = (JTextField) addField(storeCard, "Restaurant address", false);
        JTextField phone       = (JTextField) addField(storeCard, "Restaurant phone", false);
        JTextField logoPath    = (JTextField) addField(storeCard, "Restaurant logo (optional)", true);
        JPanel logoRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        logoRow.setOpaque(false);
        logoRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton uploadLogo  = RetailThemeManager.secondaryButton("Choose logo", "edit");
        JLabel  logoPreview = new JLabel("Optional");
        logoPreview.setForeground(RetailThemeManager.TEXT_MUTED);
        logoPreview.setPreferredSize(new Dimension(70, 40));
        logoPreview.setBorder(new LineBorder(RetailThemeManager.BORDER, 1, true));
        logoRow.add(uploadLogo);
        logoRow.add(logoPreview);
        storeCard.add(logoRow);
        uploadLogo.addActionListener(e -> chooseLogo(logoPath, logoPreview));
        formControls.add(uploadLogo);

        // ── Step 2: Restaurant operations ────────────────────────────────────
        JPanel restaurantCard = section("2. Restaurant setup",
            "Configure how your dining room and order workflow are organised.");

        // Order types
        JLabel orderTypesLabel = boldLabel("Order types offered *");
        orderTypesLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        restaurantCard.add(orderTypesLabel);
        restaurantCard.add(Box.createVerticalStrut(6));
        JPanel orderTypeChecks = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        orderTypeChecks.setOpaque(false);
        orderTypeChecks.setAlignmentX(Component.LEFT_ALIGNMENT);
        JCheckBox cbDineIn   = new JCheckBox("Dine-In");   cbDineIn.setSelected(true);   cbDineIn.setOpaque(false);
        JCheckBox cbTakeaway = new JCheckBox("Takeaway");  cbTakeaway.setSelected(true);  cbTakeaway.setOpaque(false);
        JCheckBox cbDelivery = new JCheckBox("Delivery");  cbDelivery.setSelected(false); cbDelivery.setOpaque(false);
        orderTypeChecks.add(cbDineIn);
        orderTypeChecks.add(cbTakeaway);
        orderTypeChecks.add(cbDelivery);
        restaurantCard.add(orderTypeChecks);
        restaurantCard.add(Box.createVerticalStrut(14));

        // Table count
        JLabel tableCountLabel = boldLabel("Number of tables (dine-in covers)");
        tableCountLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        restaurantCard.add(tableCountLabel);
        restaurantCard.add(Box.createVerticalStrut(5));
        SpinnerNumberModel tableModel = new SpinnerNumberModel(20, 1, 500, 1);
        JSpinner tableSpinner = new JSpinner(tableModel);
        tableSpinner.setMaximumSize(new Dimension(120, 42));
        tableSpinner.setAlignmentX(Component.LEFT_ALIGNMENT);
        restaurantCard.add(tableSpinner);
        restaurantCard.add(Box.createVerticalStrut(14));

        // Table label
        JLabel tableLabelLabel = boldLabel("What do you call your seating areas?");
        tableLabelLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        restaurantCard.add(tableLabelLabel);
        restaurantCard.add(Box.createVerticalStrut(5));
        JComboBox<String> tableLabelCombo = new JComboBox<>(new String[]{"Table", "Booth", "Room", "Spot", "Section"});
        tableLabelCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        tableLabelCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        restaurantCard.add(tableLabelCombo);
        restaurantCard.add(Box.createVerticalStrut(14));

        // Service charge
        JLabel serviceLabel = boldLabel("Service charge % (0 = disabled)");
        serviceLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        restaurantCard.add(serviceLabel);
        restaurantCard.add(Box.createVerticalStrut(5));
        JTextField serviceChargeF = RetailThemeManager.styledField();
        serviceChargeF.setText("0");
        serviceChargeF.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        serviceChargeF.setAlignmentX(Component.LEFT_ALIGNMENT);
        restaurantCard.add(serviceChargeF);

        // ── Step 3: Appearance ────────────────────────────────────────────────
        JPanel brandCard = section("3. Make it yours",
            "Choose an appearance that reflects your restaurant brand.");
        JComboBox<String> primaryColor = new JComboBox<>(COLOR_OPTIONS);
        primaryColor.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        primaryColor.setRenderer(new ColorSwatchRenderer());
        JLabel colorLabel = boldLabel("Primary colour");
        colorLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        brandCard.add(colorLabel);
        brandCard.add(Box.createVerticalStrut(5));
        brandCard.add(primaryColor);
        JCheckBox darkMode = new JCheckBox("Use dark mode");
        darkMode.setOpaque(false);
        darkMode.setAlignmentX(Component.LEFT_ALIGNMENT);
        brandCard.add(Box.createVerticalStrut(16));
        brandCard.add(darkMode);
        formControls.add(primaryColor);
        formControls.add(darkMode);

        // ── Step 4: Administrator ─────────────────────────────────────────────
        JPanel adminCard = section("4. Secure your workspace",
            "Create the administrator account used to manage the POS.");
        JTextField adminName    = (JTextField) addField(adminCard, "Administrator full name *", false);
        JTextField username     = (JTextField) addField(adminCard, "Username *", false);
        JPasswordField password = addPasswordField(adminCard, "Password (at least 8 characters) *");
        JLabel strengthHint = smallHint(" ");
        adminCard.add(strengthHint);
        adminCard.add(Box.createVerticalStrut(6));
        JPasswordField confirmation = addPasswordField(adminCard, "Confirm password *");
        JLabel matchHint = smallHint(" ");
        adminCard.add(matchHint);

        // ── Tabs ──────────────────────────────────────────────────────────────
        JTabbedPane steps = new JTabbedPane();
        steps.setBorder(new EmptyBorder(12, 22, 0, 22));
        steps.setFont(new Font("Segoe UI", Font.BOLD, 13));
        steps.addTab("Restaurant",   new JScrollPane(storeCard)      {{ setBorder(null); getViewport().setBackground(RetailThemeManager.SURFACE); }});
        steps.addTab("Operations",   new JScrollPane(restaurantCard)  {{ setBorder(null); getViewport().setBackground(RetailThemeManager.SURFACE); }});
        steps.addTab("Appearance",   new JScrollPane(brandCard)       {{ setBorder(null); getViewport().setBackground(RetailThemeManager.SURFACE); }});
        steps.addTab("Administrator",new JScrollPane(adminCard)       {{ setBorder(null); getViewport().setBackground(RetailThemeManager.SURFACE); }});
        root.add(steps, BorderLayout.CENTER);

        // ── Live validation ───────────────────────────────────────────────────
        password.getDocument().addDocumentListener(onChange(() -> {
            clearFieldError(password);
            int len = password.getPassword().length;
            if (len == 0) { strengthHint.setText(" "); }
            else if (len < MIN_PASSWORD_LENGTH) {
                strengthHint.setForeground(RetailThemeManager.DANGER);
                strengthHint.setText("Needs at least " + MIN_PASSWORD_LENGTH + " characters.");
            } else {
                strengthHint.setForeground(new Color(5, 150, 105));
                strengthHint.setText("Looks good.");
            }
            updateMatchHint(password, confirmation, matchHint);
        }));
        confirmation.getDocument().addDocumentListener(onChange(() -> {
            clearFieldError(confirmation);
            updateMatchHint(password, confirmation, matchHint);
        }));
        shopName.getDocument().addDocumentListener(onChange(() -> clearFieldError(shopName)));
        adminName.getDocument().addDocumentListener(onChange(() -> clearFieldError(adminName)));
        username.getDocument().addDocumentListener(onChange(() -> clearFieldError(username)));

        // ── Footer ────────────────────────────────────────────────────────────
        JLabel error = new JLabel(" ");
        error.setForeground(RetailThemeManager.DANGER);
        JProgressBar progress2 = new JProgressBar();
        progress2.setIndeterminate(true);
        progress2.setVisible(false);
        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setBackground(RetailThemeManager.SURFACE);
        footer.setBorder(new EmptyBorder(10, 28, 18, 28));
        JPanel feedback = new JPanel();
        feedback.setOpaque(false);
        feedback.setLayout(new BoxLayout(feedback, BoxLayout.Y_AXIS));
        feedback.add(error);
        feedback.add(Box.createVerticalStrut(4));
        feedback.add(progress2);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton back   = RetailThemeManager.secondaryButton("Back");
        JButton next   = RetailThemeManager.primaryButton("Next");
        JButton finish = RetailThemeManager.successButton("Complete setup", "check");
        actions.add(back);
        actions.add(next);
        actions.add(finish);
        footer.add(feedback, BorderLayout.CENTER);
        footer.add(actions, BorderLayout.EAST);
        root.add(footer, BorderLayout.SOUTH);

        formControls.add(shopName);
        formControls.add(address);
        formControls.add(phone);
        formControls.add(logoPath);
        formControls.add(adminName);
        formControls.add(username);
        formControls.add(password);
        formControls.add(confirmation);
        formControls.add(finish);

        // ── Navigation logic ──────────────────────────────────────────────────
        Runnable updateNavigation = () -> {
            int index = steps.getSelectedIndex();
            back.setEnabled(index > 0);
            next.setVisible(index < steps.getTabCount() - 1);
            finish.setVisible(index == steps.getTabCount() - 1);
        };
        back.addActionListener(e -> steps.setSelectedIndex(Math.max(0, steps.getSelectedIndex() - 1)));
        next.addActionListener(e -> {
            int idx = steps.getSelectedIndex();
            // Validate step 1
            if (idx == 0 && shopName.getText().trim().isEmpty()) {
                error.setText("Enter your restaurant name to continue.");
                markFieldError(shopName);
                return;
            }
            // Validate step 2
            if (idx == 1 && !cbDineIn.isSelected() && !cbTakeaway.isSelected() && !cbDelivery.isSelected()) {
                error.setText("Select at least one order type.");
                return;
            }
            error.setText(" ");
            steps.setSelectedIndex(idx + 1);
        });
        steps.addChangeListener(e -> updateNavigation.run());
        updateNavigation.run();

        finish.addActionListener(e -> save(
            shopName, address, phone, logoPath,
            cbDineIn, cbTakeaway, cbDelivery,
            tableSpinner, tableLabelCombo, serviceChargeF,
            primaryColor, darkMode,
            adminName, username, password, confirmation,
            error, finish, progress2));

        setContentPane(root);
        getRootPane().setDefaultButton(finish);
    }

    // ── UI helpers ────────────────────────────────────────────────────────────

    private JPanel section(String heading, String description) {
        JPanel panel = RetailThemeManager.card();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel title = new JLabel(heading);
        title.setFont(new Font("Segoe UI", Font.BOLD, 16));
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel detail = RetailThemeManager.subLabel(description);
        detail.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(title);
        panel.add(Box.createVerticalStrut(3));
        panel.add(detail);
        panel.add(Box.createVerticalStrut(12));
        return panel;
    }

    private JLabel boldLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", Font.BOLD, 12));
        return l;
    }

    private JLabel smallHint(String text) {
        JLabel hint = new JLabel(text);
        hint.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        return hint;
    }

    private JComponent addField(JPanel parent, String label, boolean readOnly) {
        JLabel fieldLabel = new JLabel(label);
        fieldLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        fieldLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JTextField field = RetailThemeManager.styledField();
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setEditable(!readOnly);
        parent.add(fieldLabel);
        parent.add(Box.createVerticalStrut(4));
        parent.add(field);
        parent.add(Box.createVerticalStrut(10));
        return field;
    }

    private JPasswordField addPasswordField(JPanel parent, String label) {
        JLabel fieldLabel = new JLabel(label);
        fieldLabel.setFont(new Font("Segoe UI", Font.BOLD, 12));
        fieldLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPasswordField field = RetailThemeManager.styledPasswordField();
        field.setAlignmentX(Component.LEFT_ALIGNMENT);

        JToggleButton toggle = new JToggleButton("Show");
        toggle.setFocusable(false);
        char hiddenChar = field.getEchoChar();
        toggle.addActionListener(e -> {
            field.setEchoChar(toggle.isSelected() ? (char) 0 : hiddenChar);
            toggle.setText(toggle.isSelected() ? "Hide" : "Show");
        });

        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        row.add(field, BorderLayout.CENTER);
        row.add(toggle, BorderLayout.EAST);

        parent.add(fieldLabel);
        parent.add(Box.createVerticalStrut(4));
        parent.add(row);
        parent.add(Box.createVerticalStrut(6));
        return field;
    }

    private DocumentListener onChange(Runnable action) {
        return new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { action.run(); }
            @Override public void removeUpdate(DocumentEvent e)  { action.run(); }
            @Override public void changedUpdate(DocumentEvent e) { action.run(); }
        };
    }

    private void updateMatchHint(JPasswordField password, JPasswordField confirmation, JLabel matchHint) {
        if (confirmation.getPassword().length == 0) { matchHint.setText(" "); return; }
        boolean matches = java.util.Arrays.equals(password.getPassword(), confirmation.getPassword());
        matchHint.setForeground(matches ? new Color(5, 150, 105) : RetailThemeManager.DANGER);
        matchHint.setText(matches ? "Passwords match." : "Passwords do not match.");
    }

    private void markFieldError(JComponent field) {
        field.setBorder(new LineBorder(RetailThemeManager.DANGER, 2, true));
        field.requestFocusInWindow();
    }

    private void clearFieldError(JComponent field) {
        if (field.getBorder() instanceof LineBorder) field.setBorder(defaultFieldBorder);
    }

    private void clearAllFieldErrors(JComponent... fields) {
        for (JComponent field : fields) clearFieldError(field);
    }

    private void chooseLogo(JTextField logoPath, JLabel preview) {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
            "Image files", "png", "jpg", "jpeg", "gif", "bmp"));
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            String saved = AppPaths.copyImage(chooser.getSelectedFile().toPath(), "logo").toString();
            logoPath.setText(saved);
            ImageIcon icon = new ImageIcon(saved);
            Image scaled = icon.getImage().getScaledInstance(46, 46, Image.SCALE_SMOOTH);
            preview.setIcon(new ImageIcon(scaled));
        } catch (Exception exception) {
            preview.setIcon(null);
            JOptionPane.showMessageDialog(this,
                "Logo upload failed: " + exception.getMessage(), "Upload error", JOptionPane.ERROR_MESSAGE);
        }
    }

    // ── Save ─────────────────────────────────────────────────────────────────

    private void save(JTextField shopName, JTextField address, JTextField phone, JTextField logoPath,
                      JCheckBox cbDineIn, JCheckBox cbTakeaway, JCheckBox cbDelivery,
                      JSpinner tableSpinner, JComboBox<String> tableLabelCombo, JTextField serviceChargeF,
                      JComboBox<String> primaryColor, JCheckBox darkMode,
                      JTextField adminName, JTextField username,
                      JPasswordField password, JPasswordField confirmation,
                      JLabel error, JButton finish, JProgressBar progress) {

        clearAllFieldErrors(shopName, adminName, username, password, confirmation);
        error.setText(" ");

        String shopNameValue    = shopName.getText().trim();
        String addressValue     = address.getText().trim();
        String phoneValue       = phone.getText().trim();
        String logoValue        = logoPath.getText().trim();
        String adminNameValue   = adminName.getText().trim();
        String usernameValue    = username.getText().trim();
        String passwordValue    = new String(password.getPassword());
        String confirmValue     = new String(confirmation.getPassword());
        String colorValue       = colorValue((String) primaryColor.getSelectedItem());
        boolean darkModeValue   = darkMode.isSelected();

        // Build order types string
        List<String> selectedTypes = new ArrayList<>();
        if (cbDineIn.isSelected())   selectedTypes.add("Dine-In");
        if (cbTakeaway.isSelected()) selectedTypes.add("Takeaway");
        if (cbDelivery.isSelected()) selectedTypes.add("Delivery");
        String orderTypesValue = String.join(",", selectedTypes);

        int tableCountValue = (int) tableSpinner.getValue();
        String tableLabelValue = (String) tableLabelCombo.getSelectedItem();

        double serviceChargeValue = 0.0;
        try { serviceChargeValue = Double.parseDouble(serviceChargeF.getText().trim()); } catch (NumberFormatException ignored) {}

        // Validate
        if (shopNameValue.isEmpty()) {
            error.setText("Restaurant name is required.");
            markFieldError(shopName);
            return;
        }
        if (selectedTypes.isEmpty()) {
            error.setText("Select at least one order type.");
            return;
        }
        if (adminNameValue.isEmpty()) {
            error.setText("Administrator name is required.");
            markFieldError(adminName);
            return;
        }
        if (usernameValue.isEmpty()) {
            error.setText("Username is required.");
            markFieldError(username);
            return;
        }
        if (usernameValue.contains(" ")) {
            error.setText("Username cannot contain spaces.");
            markFieldError(username);
            return;
        }
        if (usernameValue.length() < MIN_USERNAME_LENGTH) {
            error.setText("Username must be at least " + MIN_USERNAME_LENGTH + " characters.");
            markFieldError(username);
            return;
        }
        if (passwordValue.length() < MIN_PASSWORD_LENGTH) {
            error.setText("Use a password of at least " + MIN_PASSWORD_LENGTH + " characters.");
            markFieldError(password);
            return;
        }
        if (!passwordValue.equals(confirmValue)) {
            error.setText("Passwords do not match.");
            markFieldError(confirmation);
            return;
        }

        setFormEnabled(false);
        progress.setVisible(true);

        final double finalServiceCharge = serviceChargeValue;

        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                AppSettings settings = new SettingsRepository().load();
                settings.setStoreName(shopNameValue);
                settings.setStoreAddress(addressValue);
                settings.setStorePhone(phoneValue);
                settings.setLogoPath(logoValue);
                settings.setPrimaryColor(colorValue);
                settings.setDarkMode(darkModeValue);
                // Restaurant-specific
                settings.setOrderTypes(orderTypesValue);
                settings.setTableCount(tableCountValue);
                settings.setTableLabel(tableLabelValue);
                settings.setServiceChargeRate(finalServiceCharge);
                settings.setDefaultOrderType(selectedTypes.get(0));
                settings.setAutoKitchenTicket(true);
                settings.setSetupComplete(true);
                new SettingsRepository().save(settings);
                new UserRepository().configureInitialAdmin(adminNameValue, usernameValue, PasswordUtil.hash(passwordValue));
                return null;
            }
            @Override protected void done() {
                progress.setVisible(false);
                try {
                    get();
                    RetailThemeManager.getInstance().applyPrimaryColor(colorValue);
                    setupComplete = true;
                    dispose();
                } catch (Exception exception) {
                    Throwable cause = exception.getCause() != null ? exception.getCause() : exception;
                    String message = cause.getMessage() != null ? cause.getMessage() : "An unexpected error occurred.";
                    if (message.toLowerCase().contains("username")) {
                        error.setText("That username is already taken. Please choose another.");
                        markFieldError(username);
                    } else {
                        error.setText("Setup failed: " + message);
                    }
                    setFormEnabled(true);
                }
            }
        }.execute();
    }

    private void setFormEnabled(boolean enabled) {
        for (JComponent component : formControls) component.setEnabled(enabled);
    }

    private String colorValue(String value) {
        return value.substring(value.indexOf('#'), value.indexOf(')'));
    }

    /** Renders each color option with a small filled swatch matching its hex value. */
    private class ColorSwatchRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                      boolean isSelected, boolean cellHasFocus) {
            JLabel label = (JLabel) super.getListCellRendererComponent(
                list, value, index, isSelected, cellHasFocus);
            label.setIconTextGap(8);
            try {
                Color swatch = Color.decode(colorValue((String) value));
                label.setIcon(new Icon() {
                    @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                        g.setColor(swatch);
                        g.fillOval(x, y, 14, 14);
                    }
                    @Override public int getIconWidth()  { return 14; }
                    @Override public int getIconHeight() { return 14; }
                });
            } catch (Exception ignored) {
                label.setIcon(null);
            }
            return label;
        }
    }
}
