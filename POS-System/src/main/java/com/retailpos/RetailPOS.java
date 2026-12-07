package com.retailpos;

import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.FlatDarkLaf;
import com.retailpos.service.AuthService;
import com.retailpos.service.LicenseService;
import com.retailpos.ui.RetailThemeManager;
import com.retailpos.ui.C5Fonts;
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
        // C5 Place Home Ground starts dark by default (nightlife optimized)
        FlatDarkLaf.setup();
        
        SwingUtilities.invokeLater(() -> {
            try {
                AppIcon.applyToTaskbar();
                
                // Load C5 custom fonts (Outfit + Inter) BEFORE any UI
                C5Fonts.load();
                
                // Initialize database
                Path databaseFile = AppPaths.databaseFile();
                DatabaseManager.initialize(databaseFile.toString());
                DatabaseManager.createAllTables();

                // Load settings FIRST so we know the saved theme before showing any UI
                com.retailpos.repository.SettingsRepository settingsRepo =
                    new com.retailpos.repository.SettingsRepository();
                com.retailpos.model.AppSettings settings = settingsRepo.load();

                // ── Apply theme immediately so every subsequent dialog is themed ──
                RetailThemeManager tm = RetailThemeManager.getInstance();

                // Default to dark mode if not set (C5 nightlife venue)
                boolean darkMode = true;

                tm.applyStartup(darkMode);

                // Apply brand colour on top of the chosen base palette
                if (settings.getPrimaryColor() != null && !settings.getPrimaryColor().isBlank()) {
                    tm.applyPrimaryColor(settings.getPrimaryColor());
                }
                
                // Apply C5 fonts globally
                applyC5Fonts();
                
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

                // C5 Place Home Ground: No license restrictions - full feature access
                // Skip license check to allow unrestricted use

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
                    "Failed to start C5 Place Home Ground:\n" + e.getMessage(),
                    "Startup Error", JOptionPane.ERROR_MESSAGE);
                e.printStackTrace();
                System.exit(1);
            }
        });
    }

    private static void applyC5Fonts() {
        // C5 Place Home Ground: Outfit for headings/numbers, Inter for UI/tables
        Color fg = RetailThemeManager.TEXT;

        FontUIResource interUI     = new FontUIResource(C5Fonts.inter(14));
        FontUIResource interBold   = new FontUIResource(C5Fonts.interSemiBold(14));
        FontUIResource outfitHeader= new FontUIResource(C5Fonts.outfitSemiBold(14));
        
        Enumeration<Object> keys = UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object key   = keys.nextElement();
            Object value = UIManager.get(key);
            if (value instanceof FontUIResource existing) {
                // Use Inter for most UI elements
                UIManager.put(key, existing.isBold() ? interBold : interUI);
            }
        }

        // Specific font assignments
        UIManager.put("Label.foreground",            fg);
        UIManager.put("CheckBox.foreground",         fg);
        UIManager.put("RadioButton.foreground",      fg);
        UIManager.put("TableHeader.font",            interBold);
        UIManager.put("Table.font",                  interUI);
        UIManager.put("TabbedPane.font",             outfitHeader);
        UIManager.put("Button.font",                 interBold);
        UIManager.put("Label.font",                  interUI);
        UIManager.put("TextField.font",              interUI);
        UIManager.put("ComboBox.font",               interUI);
        UIManager.put("List.font",                   interUI);

        // Shape & spacing (C5 nightclub feel: smooth rounded corners, generous touch targets)
        UIManager.put("Component.arc",               12);
        UIManager.put("Button.arc",                  10);
        UIManager.put("TextComponent.arc",           10);
        UIManager.put("TabbedPane.tabArc",           10);
        UIManager.put("TabbedPane.tabInsets",        new Insets(12, 18, 12, 18));
        UIManager.put("TabbedPane.selectedBackground", RetailThemeManager.CARD_BG);
        UIManager.put("TabbedPane.underlineColor",   RetailThemeManager.ACCENT);  // Whiskey Amber
        UIManager.put("ScrollBar.width",             12);
    }
}


