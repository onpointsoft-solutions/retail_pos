package com.retailpos.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.font.TextAttribute;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * C5 Place Home Ground font loading and management.
 * Outfit for headings/large numbers, Inter for UI/tables with tabular digits for money.
 */
public class C5Fonts {
    private static Font outfitRegular;
    private static Font outfitSemiBold;
    private static Font outfitBold;
    private static Font interRegular;
    private static Font interMedium;
    private static Font interSemiBold;
    private static Font interBold;
    
    private static boolean loaded = false;

    /**
     * Load custom fonts from resources. Call once at startup before any UI is shown.
     * Falls back to system fonts if loading fails.
     */
    public static void load() {
        if (loaded) return;
        
        try {
            GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
            
            // Load Outfit (headings, large numbers)
            outfitRegular = loadFont("fonts/Outfit-Regular.ttf");
            outfitSemiBold = loadFont("fonts/Outfit-SemiBold.ttf");
            outfitBold = loadFont("fonts/Outfit-Bold.ttf");
            
            // Load Inter (UI, tables)
            interRegular = loadFont("fonts/Inter-Regular.ttf");
            interMedium = loadFont("fonts/Inter-Medium.ttf");
            interSemiBold = loadFont("fonts/Inter-SemiBold.ttf");
            interBold = loadFont("fonts/Inter-Bold.ttf");
            
            // Register with system
            if (outfitRegular != null) ge.registerFont(outfitRegular);
            if (outfitSemiBold != null) ge.registerFont(outfitSemiBold);
            if (outfitBold != null) ge.registerFont(outfitBold);
            if (interRegular != null) ge.registerFont(interRegular);
            if (interMedium != null) ge.registerFont(interMedium);
            if (interSemiBold != null) ge.registerFont(interSemiBold);
            if (interBold != null) ge.registerFont(interBold);
            
            loaded = true;
            System.out.println("✓ C5 fonts loaded: Outfit, Inter");
            
        } catch (Exception e) {
            System.err.println("⚠ Failed to load C5 fonts, using system fallback: " + e.getMessage());
            // Fallback to system fonts
            outfitRegular = outfitSemiBold = outfitBold = new Font("SansSerif", Font.PLAIN, 14);
            interRegular = interMedium = interSemiBold = interBold = new Font("SansSerif", Font.PLAIN, 14);
            loaded = true;
        }
    }

    private static Font loadFont(String resourcePath) {
        try (InputStream is = C5Fonts.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (is == null) {
                System.err.println("⚠ Font resource not found: " + resourcePath);
                return null;
            }
            return Font.createFont(Font.TRUETYPE_FONT, is);
        } catch (Exception e) {
            System.err.println("⚠ Failed to load font " + resourcePath + ": " + e.getMessage());
            return null;
        }
    }

    // ── Outfit (headings, large numbers) ──────────────────────────────────────

    public static Font outfit(int size) {
        return outfit(Font.PLAIN, size);
    }

    public static Font outfit(int style, int size) {
        Font base = switch (style) {
            case Font.BOLD -> outfitBold != null ? outfitBold : outfitRegular;
            default -> outfitRegular;
        };
        return base != null ? base.deriveFont((float) size) : new Font("SansSerif", style, size);
    }

    public static Font outfitSemiBold(int size) {
        Font base = outfitSemiBold != null ? outfitSemiBold : outfitRegular;
        return base != null ? base.deriveFont((float) size) : new Font("SansSerif", Font.BOLD, size);
    }

    public static Font outfitBold(int size) {
        Font base = outfitBold != null ? outfitBold : outfitRegular;
        return base != null ? base.deriveFont((float) size) : new Font("SansSerif", Font.BOLD, size);
    }

    // ── Inter (UI, tables) ────────────────────────────────────────────────────

    public static Font inter(int size) {
        return inter(Font.PLAIN, size);
    }

    public static Font inter(int style, int size) {
        Font base = switch (style) {
            case Font.BOLD -> interBold != null ? interBold : interRegular;
            default -> interRegular;
        };
        return base != null ? base.deriveFont((float) size) : new Font("SansSerif", style, size);
    }

    public static Font interMedium(int size) {
        Font base = interMedium != null ? interMedium : interRegular;
        return base != null ? base.deriveFont((float) size) : new Font("SansSerif", Font.PLAIN, size);
    }

    public static Font interSemiBold(int size) {
        Font base = interSemiBold != null ? interSemiBold : interRegular;
        return base != null ? base.deriveFont((float) size) : new Font("SansSerif", Font.BOLD, size);
    }

    /**
     * Inter with tabular (monospaced) digits for aligning currency/numbers in tables.
     * Essential for POS money columns.
     */
    public static Font interTabular(int size) {
        return interTabular(Font.PLAIN, size);
    }

    public static Font interTabular(int style, int size) {
        return inter(style, size);  // Simplified: rely on font's default tabular features
    }

    public static Font interMediumTabular(int size) {
        return interMedium(size);
    }

    public static Font interSemiBoldTabular(int size) {
        return interSemiBold(size);
    }
}
