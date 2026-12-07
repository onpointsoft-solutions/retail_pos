package com.retailpos.model;

public class AppSettings {
    private String storeName = "Victorious Shop";
    private String storeAddress = "";
    private String storePhone = "";
    private String storeFooter = "Thank you for shopping with us!";
    private String logoPath = "";
    private String printerName = "";
    private int paperWidth = 80; // 58 or 80
    private double taxRate = 16.0;
    private double loyaltyEarningRate = 1.0; // points per KES 1 spent
    private String syncApiUrl = "https://pos.mobilemealscenter.co.ke/api/";
    private String syncApiToken = "";
    private String syncApiUsername = "admin";
    private String syncApiPassword = "";
    private boolean autoSync = true;
    private boolean darkMode = false;
    private String primaryColor = "#2563EB";
    private String backupPath = "backups";
    private String backupTime = "23:00";
    private boolean autoPrintReceipt = true;
    private boolean setupComplete = false;
    private String lastSuccessfulSync = "";

    public AppSettings() {}

    public String getStoreName() { return storeName; }
    public void setStoreName(String storeName) { this.storeName = storeName; }
    public String getStoreAddress() { return storeAddress; }
    public void setStoreAddress(String storeAddress) { this.storeAddress = storeAddress; }
    public String getStorePhone() { return storePhone; }
    public void setStorePhone(String storePhone) { this.storePhone = storePhone; }
    public String getStoreFooter() { return storeFooter; }
    public void setStoreFooter(String storeFooter) { this.storeFooter = storeFooter; }
    public String getLogoPath() { return logoPath; }
    public void setLogoPath(String logoPath) { this.logoPath = logoPath; }
    public String getPrinterName() { return printerName; }
    public void setPrinterName(String printerName) { this.printerName = printerName; }
    public int getPaperWidth() { return paperWidth; }
    public void setPaperWidth(int paperWidth) { this.paperWidth = paperWidth; }
    public double getTaxRate() { return taxRate; }
    public void setTaxRate(double taxRate) { this.taxRate = taxRate; }
    public double getLoyaltyEarningRate() { return loyaltyEarningRate; }
    public void setLoyaltyEarningRate(double loyaltyEarningRate) { this.loyaltyEarningRate = loyaltyEarningRate; }
    public String getSyncApiUrl() { return syncApiUrl; }
    public void setSyncApiUrl(String syncApiUrl) { this.syncApiUrl = syncApiUrl; }
    public String getSyncApiToken() { return syncApiToken; }
    public void setSyncApiToken(String syncApiToken) { this.syncApiToken = syncApiToken; }
    public String getSyncApiUsername() { return syncApiUsername; }
    public void setSyncApiUsername(String syncApiUsername) { this.syncApiUsername = syncApiUsername; }
    public String getSyncApiPassword() { return syncApiPassword; }
    public void setSyncApiPassword(String syncApiPassword) { this.syncApiPassword = syncApiPassword; }
    public boolean isAutoSync() { return autoSync; }
    public void setAutoSync(boolean autoSync) { this.autoSync = autoSync; }
    public boolean isDarkMode() { return darkMode; }
    public void setDarkMode(boolean darkMode) { this.darkMode = darkMode; }
    public String getPrimaryColor() { return primaryColor; }
    public void setPrimaryColor(String primaryColor) { this.primaryColor = primaryColor; }
    public String getBackupPath() { return backupPath; }
    public void setBackupPath(String backupPath) { this.backupPath = backupPath; }
    public String getBackupTime() { return backupTime; }
    public void setBackupTime(String backupTime) { this.backupTime = backupTime; }
    public boolean isAutoPrintReceipt() { return autoPrintReceipt; }
    public void setAutoPrintReceipt(boolean autoPrintReceipt) { this.autoPrintReceipt = autoPrintReceipt; }
    public boolean isSetupComplete() { return setupComplete; }
    public void setSetupComplete(boolean setupComplete) { this.setupComplete = setupComplete; }
    public String getLastSuccessfulSync() { return lastSuccessfulSync; }
    public void setLastSuccessfulSync(String lastSuccessfulSync) { this.lastSuccessfulSync = lastSuccessfulSync; }
    public int getCharsPerLine() { return paperWidth == 58 ? 32 : 48; }

    // ── Receipt customisation ─────────────────────────────────────────────────
    /** KRA PIN / VAT registration number printed on receipts. */
    private String kraPin = "";
    /** Additional custom line 1 printed between header and items (blank = skip). */
    private String receiptCustomLine1 = "";
    /** Additional custom line 2 (blank = skip). */
    private String receiptCustomLine2 = "";
    /** Social media / website line in footer (blank = skip). */
    private String receiptWebsite = "";
    /** Show customer name and phone on receipt when a customer is attached. */
    private boolean showCustomerOnReceipt = true;
    /** Show loyalty points balance on receipt. */
    private boolean showLoyaltyOnReceipt = true;
    /** Show VAT breakdown line. */
    private boolean showVatOnReceipt = true;
    /** Show QR code of receipt number. */
    private boolean showQrOnReceipt = true;
    /** Show barcode of receipt number. */
    private boolean showBarcodeOnReceipt = false;
    /** Show cashier name on receipt. */
    private boolean showCashierOnReceipt = true;
    /** Number of blank lines to feed after printing (for tear-off margin). */
    private int receiptTrailingLines = 3;

    public String  getKraPin()                  { return kraPin != null           ? kraPin           : ""; }
    public void    setKraPin(String v)           { this.kraPin = v; }
    public String  getReceiptCustomLine1()       { return receiptCustomLine1 != null ? receiptCustomLine1 : ""; }
    public void    setReceiptCustomLine1(String v){ this.receiptCustomLine1 = v; }
    public String  getReceiptCustomLine2()       { return receiptCustomLine2 != null ? receiptCustomLine2 : ""; }
    public void    setReceiptCustomLine2(String v){ this.receiptCustomLine2 = v; }
    public String  getReceiptWebsite()           { return receiptWebsite != null   ? receiptWebsite   : ""; }
    public void    setReceiptWebsite(String v)   { this.receiptWebsite = v; }
    public boolean isShowCustomerOnReceipt()     { return showCustomerOnReceipt; }
    public void    setShowCustomerOnReceipt(boolean v){ this.showCustomerOnReceipt = v; }
    public boolean isShowLoyaltyOnReceipt()      { return showLoyaltyOnReceipt; }
    public void    setShowLoyaltyOnReceipt(boolean v) { this.showLoyaltyOnReceipt = v; }
    public boolean isShowVatOnReceipt()          { return showVatOnReceipt; }
    public void    setShowVatOnReceipt(boolean v){ this.showVatOnReceipt = v; }
    public boolean isShowQrOnReceipt()           { return showQrOnReceipt; }
    public void    setShowQrOnReceipt(boolean v) { this.showQrOnReceipt = v; }
    public boolean isShowBarcodeOnReceipt()      { return showBarcodeOnReceipt; }
    public void    setShowBarcodeOnReceipt(boolean v){ this.showBarcodeOnReceipt = v; }
    public boolean isShowCashierOnReceipt()      { return showCashierOnReceipt; }
    public void    setShowCashierOnReceipt(boolean v){ this.showCashierOnReceipt = v; }
    public int     getReceiptTrailingLines()     { return receiptTrailingLines > 0 ? receiptTrailingLines : 3; }
    public void    setReceiptTrailingLines(int v){ this.receiptTrailingLines = v; }
    /** Maps cashier_id → daily revenue target (KES). Serialised by Gson. */
    private java.util.Map<String, Double> cashierTargets = new java.util.HashMap<>();

    /** Enable eTIMS electronic invoicing display on receipts. */
    private boolean etimsEnabled = false;

    public java.util.Map<String, Double> getCashierTargets() {
        if (cashierTargets == null) cashierTargets = new java.util.HashMap<>();
        return cashierTargets;
    }
    public void setCashierTargets(java.util.Map<String, Double> cashierTargets) {
        this.cashierTargets = cashierTargets;
    }

    // ── eTIMS ─────────────────────────────────────────────────────────────────
    public boolean isEtimsEnabled() { return etimsEnabled; }
    public void setEtimsEnabled(boolean etimsEnabled) { this.etimsEnabled = etimsEnabled; }
    /** Returns this cashier's daily target, defaulting to KES 5 000. */
    public double getCashierTarget(String cashierId) {
        if (cashierTargets == null || cashierId == null) return 5000.0;
        return cashierTargets.getOrDefault(cashierId, 5000.0);
    }
}
