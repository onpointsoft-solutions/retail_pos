package com.retailpos.model;

import java.awt.Color;

/**
 * Holds all visual and structural settings that control how a report
 * is rendered when exported to PDF or Excel.
 *
 * Three official templates ship built-in (read-only).  Users may clone
 * any of them and customise the copy, which is then persisted as JSON
 * by {@link com.retailpos.service.ReportTemplateManager}.
 */
public class ReportTemplate {

    // ── Identity ──────────────────────────────────────────────────────────────
    private String  id;           // UUID; built-ins use "builtin-classic" etc.
    private String  name;         // display name shown in the picker
    private boolean builtIn;      // true → cannot be deleted or renamed

    // ── Branding ──────────────────────────────────────────────────────────────
    private String  companyNameOverride;  // blank = use AppSettings.getStoreName()
    private String  logoPathOverride;     // blank = use AppSettings.getLogoPath()
    private String  tagline;             // optional subtitle below company name
    private String  footerText;          // text printed at the bottom of every page

    // ── Colours (stored as hex strings, e.g. "#1e3a5f") ─────────────────────
    private String  headerBgHex;         // column header background
    private String  headerFgHex;         // column header foreground (text)
    private String  accentHex;           // alternating row tint, borders
    private String  titleFgHex;          // report title text colour
    private String  totalsRowBgHex;      // totals row background
    private String  totalsRowFgHex;      // totals row foreground

    // ── Typography ────────────────────────────────────────────────────────────
    private float   titleFontSize;       // pt
    private float   headerFontSize;      // column header pt
    private float   bodyFontSize;        // data row pt
    private boolean bodyBold;

    // ── Layout ────────────────────────────────────────────────────────────────
    private boolean landscape;           // true = A4 landscape
    private float   marginPt;           // page margin in points (1 pt = 1/72 inch)

    // ── Feature toggles ───────────────────────────────────────────────────────
    private boolean showLogo;
    private boolean showDateGenerated;
    private boolean showPeriod;
    private boolean showTotalsRow;
    private boolean showPageNumbers;
    private boolean alternateRowShading;
    private String  watermarkText;       // blank = no watermark; e.g. "CONFIDENTIAL"

    // ── Serialisation metadata ────────────────────────────────────────────────
    private String  createdAt;           // ISO date-time string; set by manager

    // ─────────────────────────────────────────────────────────────────────────
    //  Built-in factory methods
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Classic — professional navy & white with alternating row shading.
     * Best for: general sales reports, invoicing.
     */
    public static ReportTemplate classic() {
        ReportTemplate t = new ReportTemplate();
        t.id                  = "builtin-classic";
        t.name                = "Classic (Navy & White)";
        t.builtIn             = true;
        t.companyNameOverride = "";
        t.logoPathOverride    = "";
        t.tagline             = "";
        t.footerText          = "Confidential — For internal use only";
        t.headerBgHex         = "#1e3a6e";   // deep navy
        t.headerFgHex         = "#ffffff";
        t.accentHex           = "#dce8f8";   // pale blue row tint
        t.titleFgHex          = "#1e3a6e";
        t.totalsRowBgHex      = "#1e3a6e";
        t.totalsRowFgHex      = "#ffffff";
        t.titleFontSize       = 18f;
        t.headerFontSize      = 9f;
        t.bodyFontSize        = 8f;
        t.bodyBold            = false;
        t.landscape           = true;
        t.marginPt            = 36f;
        t.showLogo            = true;
        t.showDateGenerated   = true;
        t.showPeriod          = true;
        t.showTotalsRow       = true;
        t.showPageNumbers     = true;
        t.alternateRowShading = true;
        t.watermarkText       = "";
        return t;
    }

    /**
     * Executive — bold dark header, large title, accent amber totals row.
     * Best for: management summaries, profit & loss, cashier performance.
     */
    public static ReportTemplate executive() {
        ReportTemplate t = new ReportTemplate();
        t.id                  = "builtin-executive";
        t.name                = "Executive (Dark & Amber)";
        t.builtIn             = true;
        t.companyNameOverride = "";
        t.logoPathOverride    = "";
        t.tagline             = "Management Report";
        t.footerText          = "Private & Confidential";
        t.headerBgHex         = "#111827";   // near-black
        t.headerFgHex         = "#f9fafb";
        t.accentHex           = "#fef3c7";   // amber tint
        t.titleFgHex          = "#111827";
        t.totalsRowBgHex      = "#d97706";   // amber
        t.totalsRowFgHex      = "#ffffff";
        t.titleFontSize       = 20f;
        t.headerFontSize      = 9f;
        t.bodyFontSize        = 8f;
        t.bodyBold            = false;
        t.landscape           = true;
        t.marginPt            = 40f;
        t.showLogo            = true;
        t.showDateGenerated   = true;
        t.showPeriod          = true;
        t.showTotalsRow       = true;
        t.showPageNumbers     = true;
        t.alternateRowShading = true;
        t.watermarkText       = "";
        return t;
    }

    /**
     * Minimal — black and white, no shading, printer-friendly.
     * Best for: low-stock reports, tax summaries, inventory valuation.
     */
    public static ReportTemplate minimal() {
        ReportTemplate t = new ReportTemplate();
        t.id                  = "builtin-minimal";
        t.name                = "Minimal (B&W Print-Friendly)";
        t.builtIn             = true;
        t.companyNameOverride = "";
        t.logoPathOverride    = "";
        t.tagline             = "";
        t.footerText          = "";
        t.headerBgHex         = "#000000";
        t.headerFgHex         = "#ffffff";
        t.accentHex           = "#f3f4f6";   // very light grey
        t.titleFgHex          = "#000000";
        t.totalsRowBgHex      = "#e5e7eb";
        t.totalsRowFgHex      = "#000000";
        t.titleFontSize       = 16f;
        t.headerFontSize      = 9f;
        t.bodyFontSize        = 8f;
        t.bodyBold            = false;
        t.landscape           = true;
        t.marginPt            = 28f;
        t.showLogo            = false;
        t.showDateGenerated   = true;
        t.showPeriod          = true;
        t.showTotalsRow       = true;
        t.showPageNumbers     = true;
        t.alternateRowShading = false;
        t.watermarkText       = "";
        return t;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Helpers
    // ─────────────────────────────────────────────────────────────────────────

    /** Returns a deep clone with a new UUID and builtIn=false (for user customisation). */
    public ReportTemplate cloneForEditing(String newName) {
        ReportTemplate t = new ReportTemplate();
        t.id                  = java.util.UUID.randomUUID().toString();
        t.name                = newName;
        t.builtIn             = false;
        t.companyNameOverride = this.companyNameOverride;
        t.logoPathOverride    = this.logoPathOverride;
        t.tagline             = this.tagline;
        t.footerText          = this.footerText;
        t.headerBgHex         = this.headerBgHex;
        t.headerFgHex         = this.headerFgHex;
        t.accentHex           = this.accentHex;
        t.titleFgHex          = this.titleFgHex;
        t.totalsRowBgHex      = this.totalsRowBgHex;
        t.totalsRowFgHex      = this.totalsRowFgHex;
        t.titleFontSize       = this.titleFontSize;
        t.headerFontSize      = this.headerFontSize;
        t.bodyFontSize        = this.bodyFontSize;
        t.bodyBold            = this.bodyBold;
        t.landscape           = this.landscape;
        t.marginPt            = this.marginPt;
        t.showLogo            = this.showLogo;
        t.showDateGenerated   = this.showDateGenerated;
        t.showPeriod          = this.showPeriod;
        t.showTotalsRow       = this.showTotalsRow;
        t.showPageNumbers     = this.showPageNumbers;
        t.alternateRowShading = this.alternateRowShading;
        t.watermarkText       = this.watermarkText;
        t.createdAt           = java.time.LocalDateTime.now().toString();
        return t;
    }

    /** Parses a "#rrggbb" hex string to an AWT Color. */
    public static Color parseHex(String hex) {
        try { return Color.decode(hex != null && !hex.isBlank() ? hex : "#000000"); }
        catch (NumberFormatException e) { return Color.BLACK; }
    }

    /** Converts an AWT Color to a "#rrggbb" hex string. */
    public static String toHex(Color c) {
        return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue());
    }

    @Override public String toString() { return name; }

    // ─────────────────────────────────────────────────────────────────────────
    //  Getters and setters
    // ─────────────────────────────────────────────────────────────────────────

    public String  getId()                        { return id; }
    public void    setId(String id)               { this.id = id; }
    public String  getName()                      { return name; }
    public void    setName(String name)           { this.name = name; }
    public boolean isBuiltIn()                    { return builtIn; }
    public void    setBuiltIn(boolean b)          { this.builtIn = b; }

    public String  getCompanyNameOverride()       { return companyNameOverride != null ? companyNameOverride : ""; }
    public void    setCompanyNameOverride(String s){ this.companyNameOverride = s; }
    public String  getLogoPathOverride()          { return logoPathOverride != null ? logoPathOverride : ""; }
    public void    setLogoPathOverride(String s)  { this.logoPathOverride = s; }
    public String  getTagline()                   { return tagline != null ? tagline : ""; }
    public void    setTagline(String s)           { this.tagline = s; }
    public String  getFooterText()                { return footerText != null ? footerText : ""; }
    public void    setFooterText(String s)        { this.footerText = s; }

    public String  getHeaderBgHex()               { return headerBgHex; }
    public void    setHeaderBgHex(String s)       { this.headerBgHex = s; }
    public String  getHeaderFgHex()               { return headerFgHex; }
    public void    setHeaderFgHex(String s)       { this.headerFgHex = s; }
    public String  getAccentHex()                 { return accentHex; }
    public void    setAccentHex(String s)         { this.accentHex = s; }
    public String  getTitleFgHex()                { return titleFgHex; }
    public void    setTitleFgHex(String s)        { this.titleFgHex = s; }
    public String  getTotalsRowBgHex()            { return totalsRowBgHex; }
    public void    setTotalsRowBgHex(String s)    { this.totalsRowBgHex = s; }
    public String  getTotalsRowFgHex()            { return totalsRowFgHex; }
    public void    setTotalsRowFgHex(String s)    { this.totalsRowFgHex = s; }

    public float   getTitleFontSize()             { return titleFontSize > 0 ? titleFontSize : 16f; }
    public void    setTitleFontSize(float f)      { this.titleFontSize = f; }
    public float   getHeaderFontSize()            { return headerFontSize > 0 ? headerFontSize : 9f; }
    public void    setHeaderFontSize(float f)     { this.headerFontSize = f; }
    public float   getBodyFontSize()              { return bodyFontSize > 0 ? bodyFontSize : 8f; }
    public void    setBodyFontSize(float f)       { this.bodyFontSize = f; }
    public boolean isBodyBold()                   { return bodyBold; }
    public void    setBodyBold(boolean b)         { this.bodyBold = b; }

    public boolean isLandscape()                  { return landscape; }
    public void    setLandscape(boolean b)        { this.landscape = b; }
    public float   getMarginPt()                  { return marginPt > 0 ? marginPt : 36f; }
    public void    setMarginPt(float f)           { this.marginPt = f; }

    public boolean isShowLogo()                   { return showLogo; }
    public void    setShowLogo(boolean b)         { this.showLogo = b; }
    public boolean isShowDateGenerated()          { return showDateGenerated; }
    public void    setShowDateGenerated(boolean b){ this.showDateGenerated = b; }
    public boolean isShowPeriod()                 { return showPeriod; }
    public void    setShowPeriod(boolean b)       { this.showPeriod = b; }
    public boolean isShowTotalsRow()              { return showTotalsRow; }
    public void    setShowTotalsRow(boolean b)    { this.showTotalsRow = b; }
    public boolean isShowPageNumbers()            { return showPageNumbers; }
    public void    setShowPageNumbers(boolean b)  { this.showPageNumbers = b; }
    public boolean isAlternateRowShading()        { return alternateRowShading; }
    public void    setAlternateRowShading(boolean b){ this.alternateRowShading = b; }
    public String  getWatermarkText()             { return watermarkText != null ? watermarkText : ""; }
    public void    setWatermarkText(String s)     { this.watermarkText = s; }
    public String  getCreatedAt()                 { return createdAt; }
    public void    setCreatedAt(String s)         { this.createdAt = s; }
}
