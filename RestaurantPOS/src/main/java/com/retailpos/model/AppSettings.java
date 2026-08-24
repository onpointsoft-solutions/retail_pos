package com.retailpos.model;

public class AppSettings {
    private String storeName = "My Restaurant";
    private String storeAddress = "";
    private String storePhone = "";
    private String storeFooter = "Thank you for dining with us! Please come again.";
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
    private String primaryColor = "#C0392B"; // restaurant red accent
    private String backupPath = "backups";
    private String backupTime = "23:00";
    private boolean autoPrintReceipt = true;
    private boolean setupComplete = false;
    private String lastSuccessfulSync = "";

    // ── Restaurant-specific settings ─────────────────────────────────────────
    /** Comma-separated list of active order types, e.g. "Dine-In,Takeaway,Delivery" */
    private String orderTypes = "Dine-In,Takeaway,Delivery";
    /** Total number of tables/covers available in the restaurant */
    private int tableCount = 20;
    /** Name or port of the dedicated kitchen ticket printer (blank = use main printer) */
    private String kitchenPrinterName = "";
    /** When true, a kitchen ticket is automatically sent after each successful sale */
    private boolean autoKitchenTicket = true;
    /** Default order type shown in the sales screen */
    private String defaultOrderType = "Dine-In";
    /** Service charge percentage added to dine-in orders (0 = disabled) */
    private double serviceChargeRate = 0.0;
    /** Label used for the "table" concept, e.g. "Table", "Room", "Booth" */
    private String tableLabel = "Table";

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

    // ── Restaurant getters / setters ──────────────────────────────────────────
    public String getOrderTypes() { return orderTypes; }
    public void setOrderTypes(String orderTypes) { this.orderTypes = orderTypes; }

    /** Returns the order types as a trimmed String array. */
    public String[] getOrderTypesArray() {
        if (orderTypes == null || orderTypes.isBlank()) return new String[]{"Dine-In", "Takeaway", "Delivery"};
        String[] parts = orderTypes.split(",");
        for (int i = 0; i < parts.length; i++) parts[i] = parts[i].trim();
        return parts;
    }

    public int getTableCount() { return tableCount; }
    public void setTableCount(int tableCount) { this.tableCount = tableCount; }

    public String getKitchenPrinterName() { return kitchenPrinterName; }
    public void setKitchenPrinterName(String kitchenPrinterName) { this.kitchenPrinterName = kitchenPrinterName; }

    public boolean isAutoKitchenTicket() { return autoKitchenTicket; }
    public void setAutoKitchenTicket(boolean autoKitchenTicket) { this.autoKitchenTicket = autoKitchenTicket; }

    public String getDefaultOrderType() { return defaultOrderType; }
    public void setDefaultOrderType(String defaultOrderType) { this.defaultOrderType = defaultOrderType; }

    public double getServiceChargeRate() { return serviceChargeRate; }
    public void setServiceChargeRate(double serviceChargeRate) { this.serviceChargeRate = serviceChargeRate; }

    public String getTableLabel() { return tableLabel != null && !tableLabel.isBlank() ? tableLabel : "Table"; }
    public void setTableLabel(String tableLabel) { this.tableLabel = tableLabel; }
}
