package com.retailpos;

import com.formdev.flatlaf.FlatLightLaf;
import com.retailpos.service.AuthService;
import com.retailpos.service.LicenseService;
import com.retailpos.ui.RetailThemeManager;
import com.retailpos.util.DatabaseManager;
import com.retailpos.util.AppPaths;
import com.retailpos.util.AppIcon;
import com.retailpos.view.LoginDialog;
import com.retailpos.view.LicenseActivationDialog;
import com.retailpos.view.MainFrame;
import com.retailpos.view.SetupWizard;
import javax.swing.*;
import javax.swing.plaf.FontUIResource;
import java.awt.*;
import java.awt.Window;
import java.nio.file.Path;
import java.util.Enumeration;

public class RetailPOS {

    public static void main(String[] args) {
        // Install FlatLaf first so UIManager has LAF defaults to override
        FlatLightLaf.setup();
        // NOTE: applyGlobalFont() is called AFTER the full theme is applied
        // inside invokeLater, so the correct palette is in place before any
        // component is painted. See the invokeLater block below.

        SwingUtilities.invokeLater(() -> {
            try {
                AppIcon.applyToTaskbar();
                // Initialize database
                Path databaseFile = AppPaths.databaseFile();
                DatabaseManager.initialize(databaseFile.toString());
                DatabaseManager.createAllTables();

                // Load settings FIRST so we know the saved theme before showing any UI
                com.retailpos.repository.SettingsRepository settingsRepo =
                    new com.retailpos.repository.SettingsRepository();
                com.retailpos.model.AppSettings settings = settingsRepo.load();

                // ── Apply theme immediately so every subsequent dialog is themed ──
                // Order matters: apply dark/light base FIRST, then override primary colour.
                RetailThemeManager tm = RetailThemeManager.getInstance();

                // At startup, no windows are visible yet — so we use applyStartup()
                // which sets palette + UIDefaults WITHOUT calling updateComponentTreeUI
                // (that would NPE on uninitialized UI delegates).
                tm.applyStartup(settings.isDarkMode());

                // Apply brand colour on top of the chosen base palette
                if (settings.getPrimaryColor() != null && !settings.getPrimaryColor().isBlank()) {
                    tm.applyPrimaryColor(settings.getPrimaryColor());
                }
                // Apply global font AFTER theme so FlatLaf UIDefaults are stable
                applyGlobalFont();
                
                if (!settings.isSetupComplete()) {
                    // Show setup wizard
                    SetupWizard wizard = new SetupWizard(null);
                    AppIcon.apply(wizard);
                    wizard.setVisible(true);
                    if (!wizard.isSetupComplete()) {
                        DatabaseManager.close();
                        System.exit(0);
                        return;
                    }
                    // Reload settings after setup
                    settings = settingsRepo.load();
                }

                LicenseService.LicenseSnapshot license =
                    LicenseService.getInstance().checkAccess();
                if (!license.isAllowed()) {
                    LicenseActivationDialog activation =
                        new LicenseActivationDialog(null, license, false);
                    AppIcon.apply(activation);
                    activation.setVisible(true);
                    if (!activation.isActivated()) {
                        DatabaseManager.close();
                        System.exit(0);
                        return;
                    }
                }

                // Show login
                LoginDialog login = new LoginDialog(null);
                AppIcon.apply(login);
                login.setVisible(true);

                if (!login.isLoginSuccessful()) {
                    DatabaseManager.close();
                    System.exit(0);
                    return;
                }

                // Launch main window
                MainFrame frame = new MainFrame();
                AppIcon.apply(frame);
                frame.setVisible(true);

            } catch (Exception e) {
                JOptionPane.showMessageDialog(null,
                    "Failed to start BizFlow POS:\n" + e.getMessage(),
                    "Startup Error", JOptionPane.ERROR_MESSAGE);
                e.printStackTrace();
                System.exit(1);
            }
        });
    }

    private static void applyGlobalFont() {
        // Use the theme-aware TEXT colour already set by RetailThemeManager
        Color fg = RetailThemeManager.TEXT;

        FontUIResource font     = new FontUIResource("Segoe UI", Font.PLAIN, 14);
        FontUIResource boldFont = new FontUIResource("Segoe UI", Font.BOLD,  14);
        Enumeration<Object> keys = UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object key   = keys.nextElement();
            Object value = UIManager.get(key);
            if (value instanceof FontUIResource existing) {
                UIManager.put(key, existing.isBold() ? boldFont : font);
            }
        }

        // Foreground — applied after font loop so they aren't reset
        UIManager.put("Label.foreground",            fg);
        UIManager.put("CheckBox.foreground",         fg);
        UIManager.put("RadioButton.foreground",      fg);
        UIManager.put("TableHeader.font",            boldFont);
        UIManager.put("Table.font",                  font);
        UIManager.put("TabbedPane.font",             boldFont);
        UIManager.put("Button.font",                 boldFont);
        UIManager.put("Label.font",                  font);
        UIManager.put("TextField.font",              font);
        UIManager.put("ComboBox.font",               font);
        UIManager.put("List.font",                   font);

        // Shape & spacing
        UIManager.put("Component.arc",               12);
        UIManager.put("Button.arc",                  10);
        UIManager.put("TextComponent.arc",           10);
        UIManager.put("TabbedPane.tabArc",           10);
        UIManager.put("TabbedPane.tabInsets",        new Insets(12, 18, 12, 18));
        UIManager.put("TabbedPane.selectedBackground", new Color(219, 234, 254));
        UIManager.put("TabbedPane.underlineColor",   RetailThemeManager.PRIMARY);
        UIManager.put("ScrollBar.width",             12);
    }
}


