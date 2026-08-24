package com.retailpos.model;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

public class User {
    // ── Permission constants ──────────────────────────────────────────────────
    public static final String PERM_MANAGE_PRODUCTS   = "MANAGE_PRODUCTS";
    public static final String PERM_MANAGE_CUSTOMERS  = "MANAGE_CUSTOMERS";
    public static final String PERM_MANAGE_INVENTORY  = "MANAGE_INVENTORY";
    public static final String PERM_MANAGE_PURCHASES  = "MANAGE_PURCHASES";
    public static final String PERM_MANAGE_SERVICES   = "MANAGE_SERVICES";
    public static final String PERM_VIEW_REPORTS      = "VIEW_REPORTS";
    public static final String PERM_VIEW_ANALYTICS    = "VIEW_ANALYTICS";
    public static final String PERM_MANAGE_USERS      = "MANAGE_USERS";
    public static final String PERM_VIEW_DASHBOARD    = "VIEW_DASHBOARD";
    public static final String PERM_VIEW_GAMIFICATION = "VIEW_GAMIFICATION";
    public static final String PERM_MANAGE_SUPPLIERS  = "MANAGE_SUPPLIERS";
    private String id;
    private String username;
    private String passwordHash;
    private String role; // "ADMIN" / "CASHIER"
    /** Comma-separated explicit permissions; empty means the role default. */
    private String permissions;
    private String fullName;
    private boolean active;
    private int failedLoginAttempts;
    private LocalDateTime lockoutUntil;
    private String syncStatus;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public User() {}

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public String getPermissions() { return permissions; }
    public void setPermissions(String permissions) { this.permissions = permissions; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public int getFailedLoginAttempts() { return failedLoginAttempts; }
    public void setFailedLoginAttempts(int failedLoginAttempts) { this.failedLoginAttempts = failedLoginAttempts; }
    public LocalDateTime getLockoutUntil() { return lockoutUntil; }
    public void setLockoutUntil(LocalDateTime lockoutUntil) { this.lockoutUntil = lockoutUntil; }
    public String getSyncStatus() { return syncStatus; }
    public void setSyncStatus(String syncStatus) { this.syncStatus = syncStatus; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    public boolean isAdmin() { return "ADMIN".equals(role); }
    public boolean isCashier() { return "CASHIER".equals(role); }
    public boolean isManager() { return "MANAGER".equals(role); }

    /**
     * Returns true when this user has the given permission.
     *
     * Resolution order:
     * 1. ADMIN → always true (all permissions).
     * 2. Explicit permission string (comma-separated) → true if listed.
     * 3. MANAGER default set → VIEW_DASHBOARD, VIEW_REPORTS, VIEW_ANALYTICS,
     *    MANAGE_CUSTOMERS, MANAGE_INVENTORY, VIEW_GAMIFICATION.
     * 4. CASHIER default set → MANAGE_CUSTOMERS only.
     * 5. All others → false.
     */
    public boolean hasPermission(String permission) {
        if (isAdmin()) return true;

        // Check explicit permissions first
        if (permissions != null && !permissions.isBlank()) {
            Set<String> explicit = Arrays.stream(permissions.split(","))
                .map(String::trim).map(String::toUpperCase)
                .collect(Collectors.toSet());
            if (explicit.contains(permission.toUpperCase())) return true;
        }

        // Role defaults
        if (isManager()) {
            return switch (permission.toUpperCase()) {
                case "VIEW_DASHBOARD", "VIEW_REPORTS", "VIEW_ANALYTICS",
                     "MANAGE_CUSTOMERS", "MANAGE_INVENTORY", "VIEW_GAMIFICATION" -> true;
                default -> false;
            };
        }
        if (isCashier()) {
            // Cashiers can always serve customers
            return "MANAGE_CUSTOMERS".equalsIgnoreCase(permission);
        }
        return false;
    }

    /** @deprecated Use {@link #hasPermission(String)} instead. */
    @Deprecated
    public boolean hasExplicitPermission(String permission) {
        return hasPermission(permission);
    }

    public boolean isLockedOut() {
        return lockoutUntil != null && LocalDateTime.now().isBefore(lockoutUntil);
    }

    @Override
    public String toString() { return fullName != null ? fullName : username; }
}
