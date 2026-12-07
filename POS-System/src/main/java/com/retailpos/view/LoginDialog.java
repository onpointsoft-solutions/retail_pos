package com.retailpos.view;

import com.retailpos.service.AuthService;
import com.retailpos.ui.Icons;
import com.retailpos.ui.C5Fonts;
import com.retailpos.ui.RetailThemeManager;
import com.retailpos.ui.C5Fonts;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.*;

public class LoginDialog extends JDialog {
    private boolean loginSuccessful = false;
    private JTextField usernameField;
    private JPasswordField passwordField;
    private JLabel errorLabel;
    private JButton loginButton;

    public LoginDialog(Frame parent) {
        super(parent, "C5 Place Home Ground — Sign In", true);
        setSize(860, 540);
        setLocationRelativeTo(parent);
        setResizable(false);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        buildUI();
    }

    private void buildUI() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(RetailThemeManager.SURFACE);

        // Left branding panel with app icon
        JPanel brand = new JPanel(new GridBagLayout());
        brand.setBackground(RetailThemeManager.NAVY);
        brand.setPreferredSize(new Dimension(300, 0));
        brand.setBorder(new EmptyBorder(52, 36, 52, 36));
        GridBagConstraints bc = new GridBagConstraints();
        bc.gridx = 0; bc.anchor = GridBagConstraints.NORTHWEST; bc.insets = new Insets(0, 0, 16, 0);

        // App icon logo
        try {
            ImageIcon icon = new ImageIcon(getClass().getResource("/app-icon.png"));
            Image scaledIcon = icon.getImage().getScaledInstance(80, 80, Image.SCALE_SMOOTH);
            JLabel logo = new JLabel(new ImageIcon(scaledIcon));
            brand.add(logo, bc);
        } catch (Exception e) {
            // Fallback to cart icon if app-icon.png not found
            JLabel logo = new JLabel(Icons.get("cart", 56));
            brand.add(logo, bc);
        }

        bc.gridy = 1; bc.insets = new Insets(12, 0, 4, 0);
        JLabel title = new JLabel("C5 Place Home Ground");
        title.setFont(C5Fonts.outfitSemiBold(26));
        title.setForeground(Color.WHITE);
        brand.add(title, bc);

        bc.gridy = 2; bc.insets = new Insets(0, 0, 32, 0);
        JLabel sub = new JLabel("<html><span style='color:#94a3b8'>Fast, reliable, offline-first</span></html>");
        sub.setFont(C5Fonts.inter(13));
        brand.add(sub, bc);

        bc.gridy = 3; bc.insets = new Insets(0, 0, 6, 0);
        String[] features = {"✓  Works without internet", "✓  Auto-sync when online",
                             "✓  Barcode & QR scanning",  "✓  Secure team access"};
        for (String f : features) {
            JLabel fl = new JLabel(f);
            fl.setFont(C5Fonts.inter(12));
            fl.setForeground(new Color(148, 163, 184));
            brand.add(fl, bc); bc.gridy++;
        }

        // Right form panel
        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(RetailThemeManager.CARD_BG);
        form.setBorder(new EmptyBorder(58, 56, 48, 56));
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0; g.fill = GridBagConstraints.HORIZONTAL; g.weightx = 1;

        g.gridy = 0; g.insets = new Insets(0, 0, 4, 0);
        JLabel welcome = new JLabel("Welcome back");
        welcome.setFont(C5Fonts.outfitBold(28));
        welcome.setForeground(RetailThemeManager.TEXT);
        form.add(welcome, g);

        g.gridy = 1; g.insets = new Insets(0, 0, 32, 0);
        JLabel hint = new JLabel("Sign in to start your cashier session");
        hint.setFont(C5Fonts.inter(13));
        hint.setForeground(RetailThemeManager.TEXT_MUTED);
        form.add(hint, g);

        g.gridy = 2; g.insets = new Insets(0, 0, 4, 0);
        form.add(fieldLabel("Username"), g);

        g.gridy = 3; g.insets = new Insets(0, 0, 16, 0);
        usernameField = RetailThemeManager.styledField();
        usernameField.setPreferredSize(new Dimension(300, 44));
        form.add(usernameField, g);

        g.gridy = 4; g.insets = new Insets(0, 0, 4, 0);
        form.add(fieldLabel("Password"), g);

        g.gridy = 5; g.insets = new Insets(0, 0, 8, 0);
        passwordField = RetailThemeManager.styledPasswordField();
        passwordField.setPreferredSize(new Dimension(250, 44));
        JToggleButton reveal = new JToggleButton("Show");
        reveal.setFocusable(false); reveal.setFont(C5Fonts.interSemiBold(11));
        char hiddenChar = passwordField.getEchoChar();
        reveal.addActionListener(e -> { passwordField.setEchoChar(reveal.isSelected() ? (char) 0 : hiddenChar); reveal.setText(reveal.isSelected() ? "Hide" : "Show"); });
        JPanel passwordRow = new JPanel(new BorderLayout(8, 0)); passwordRow.setOpaque(false);
        passwordRow.add(passwordField, BorderLayout.CENTER); passwordRow.add(reveal, BorderLayout.EAST);
        form.add(passwordRow, g);

        g.gridy = 6; g.insets = new Insets(0, 0, 20, 0);
        errorLabel = new JLabel(" ");
        errorLabel.setForeground(RetailThemeManager.DANGER);
        errorLabel.setFont(C5Fonts.inter(12));
        form.add(errorLabel, g);

        g.gridy = 7; g.insets = new Insets(0, 0, 0, 0);
        loginButton = RetailThemeManager.primaryButton("SIGN IN", "user");
        loginButton.setPreferredSize(new Dimension(300, 44));
        form.add(loginButton, g);

        root.add(brand, BorderLayout.WEST);
        root.add(form, BorderLayout.CENTER);
        setContentPane(root);

        // Actions
        loginButton.addActionListener(e -> doLogin());
        passwordField.addActionListener(e -> doLogin());
        usernameField.addActionListener(e -> passwordField.requestFocus());

        // Default focus
        addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent e) { usernameField.requestFocus(); }
        });

        // Escape closes
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
            .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        getRootPane().getActionMap().put("close", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { dispose(); }
        });
    }

    private JLabel fieldLabel(String text) {
        JLabel l = new JLabel(text);
        l.setFont(C5Fonts.interSemiBold(13));
        l.setForeground(RetailThemeManager.TEXT);
        return l;
    }

    private void doLogin() {
        String username = usernameField.getText().trim();
        String password = new String(passwordField.getPassword());
        if (username.isEmpty() || password.isEmpty()) {
            errorLabel.setText("Please enter username and password");
            return;
        }
        loginButton.setEnabled(false);
        loginButton.setText("Signing in...");
        errorLabel.setText(" ");
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));

        SwingWorker<Boolean, Void> worker = new SwingWorker<>() {
            String errorMsg = null;
            @Override protected Boolean doInBackground() {
                try { return AuthService.getInstance().login(username, password); }
                catch (Exception e) { errorMsg = e.getMessage(); return false; }
            }
            @Override protected void done() {
                loginButton.setEnabled(true); loginButton.setText("SIGN IN");
                setCursor(Cursor.getDefaultCursor());
                try {
                    if (get()) {
                        loginSuccessful = true;
                        dispose();
                    } else {
                        errorLabel.setText(errorMsg != null ? errorMsg : "Invalid username or password");
                        passwordField.setText("");
                        passwordField.requestFocus();
                    }
                } catch (Exception e) {
                    errorLabel.setText("Connection error. Please try again.");
                    passwordField.setText("");
                }
            }
        };
        worker.execute();
    }

    public boolean isLoginSuccessful() { return loginSuccessful; }
}
