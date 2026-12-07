# BizFlow POS — Complete User Guide

> Version 2.0.0 · November 2026

---

## Table of Contents

1. [System Overview](#1-system-overview)
2. [Installation & Setup](#2-installation--setup)
3. [License Management](#3-license-management)
4. [POS Users Management](#4-pos-users-management)
5. [eTIMS / KRA Integration](#5-etims--kra-integration)
6. [POS Client — Daily Operations](#6-pos-client--daily-operations)
7. [Settings & Configuration](#7-settings--configuration)
8. [Sync & Multi-Workstation](#8-sync--multi-workstation)
9. [Reports & Analytics](#9-reports--analytics)
10. [Troubleshooting](#10-troubleshooting)

---

## 1. System Overview

BizFlow POS is a multi-tenant retail point-of-sale system with electronic tax invoicing (eTIMS) for the Kenya Revenue Authority. It consists of two components:

```mermaid
graph TB
    subgraph Workstation["Workstation"]
        POS["Java POS Client<br/>SQLite database"]
    end
    subgraph CloudServer["Cloud Server"]
        API["PHP Backend API<br/>MySQL database"]
        ADM["Super Admin Panel<br/>Web interface"]
        ETIMS["eTIMS Service<br/>KRA integration"]
    end
    subgraph External["External"]
        KRA["KRA eTIMS API<br/>etims.kra.go.ke"]
    end

    POS -->|"Sale data upload / download"| API
    ADM -->|"Manage licenses, users, eTIMS"| API
    API -->|"Submit invoices"| ETIMS
    ETIMS -->|"saveTrnsSalesOsdc"| KRA

    style POS fill:#2563eb,color:#fff
    style API fill:#10b981,color:#fff
    style ADM fill:#7c3aed,color:#fff
    style ETIMS fill:#d97706,color:#fff
    style KRA fill:#ef4444,color:#fff
```

### Component roles

| Component | Where | Purpose |
|---|---|---|
| **POS Client** | Each shop workstation (Windows) | Ring up sales, manage inventory, print receipts |
| **PHP Backend** | Your server (cloud or LAN) | Central database, sync hub, eTIMS submission |
| **Admin Panel** | Browser, `/public/admin/` | Issue licenses, manage users, configure eTIMS |
| **eTIMS Service** | Inside the PHP backend | Submits invoices to KRA on behalf of each business |

---

## 2. Installation & Setup

### 2.1 POS Client Installation

```mermaid
flowchart LR
    A["Download .exe"] --> B["Run installer"]
    B --> C["First launch"]
    C --> D["Setup Wizard<br/>Store info + Admin account"]
    D --> E["License activation<br/>or 30-day trial"]
    E --> F["Login screen"]
    F --> G["Ready to sell"]

    style D fill:#2563eb,color:#fff
    style E fill:#d97706,color:#fff
```

**Steps:**

1. **Download** the BizFlow POS installer (`.exe` or `.msi`)
2. **Run** the installer — it creates a desktop shortcut
3. **First launch** — the Setup Wizard appears:
   - Enter your shop name, address, phone
   - Choose a brand colour
   - Create your admin account (username + password, min 8 characters)
4. **License activation** — either:
   - Enter a license key you received from your provider, or
   - Start the 30-day free trial (no key needed)
5. **Login** with your admin credentials — you're ready to sell

### 2.2 Backend Setup

```bash
# 1. Deploy the backend/ folder to your web server
# 2. Create a MySQL database
# 3. Run the schema files in order:
mysql -u root -p retail_pos < backend/sql/schema.sql
mysql -u root -p retail_pos < backend/sql/licensing.sql
mysql -u root -p retail_pos < backend/sql/etims.sql

# 4. Configure environment variables (or .htaccess):
#    DB_HOST, DB_NAME, DB_USER, DB_PASS
#    JWT_SECRET, REQUIRE_AUTH=true
```

### 2.3 Admin Panel Access

- Navigate to `https://yourdomain.com/admin/`
- Default credentials: `superadmin` / `BizFlow@SuperAdmin2026`
- **Change these immediately** via environment variables `SA_USERNAME` / `SA_PASSWORD`

---

## 3. License Management

### 3.1 Issuing a New License

```mermaid
sequenceDiagram
    participant Admin
    participant Panel as Admin Panel
    participant DB as Database
    Admin->>Panel: Click "Issue New License"
    Panel->>Admin: Show issue form
    Admin->>Panel: Enter customer name, email, plan, duration
    Panel->>DB: Generate key, store SHA-256 hash
    DB-->>Panel: License created
    Panel-->>Admin: Show raw key (shown ONCE)
    Admin->>Admin: Copy key immediately
```

**Steps:**

1. Go to **Licenses → Issue New License** (or click "Issue New" on the licenses page)
2. Fill in:
   - **Customer Name** (required) — the business name
   - **Customer Email** — for contact
   - **Customer Phone** — optional
   - **License Plan** (required) — Starter, Business, or Enterprise
   - **Duration** — 30 days, 90 days, 6 months, 1 year, 2 years, or custom
3. Click **Generate & Issue License**
4. A toast appears with the raw license key (format: `BIZF-XXXXX-XXXXX-XXXXX-XXXXX`)
5. **Copy the key immediately** — it is shown only once and cannot be retrieved

### 3.2 Managing Existing Licenses

From the **Licenses** page you can:

| Action | What it does |
|---|---|
| **Search** | Filter by customer name, email, or key prefix |
| **Status filter** | Show only ACTIVE, REVOKED, or EXPIRED |
| **+1yr** | Renew a license by 365 days from its current expiry |
| **Revoke** | Deactivate a license immediately |
| **Restore** | Reactivate a revoked license |
| **Details** | View full license info + activated devices |

### 3.3 Managing Plans & Pricing

From the **Plans & Pricing** page:

```mermaid
flowchart TD
    A["Plans & Pricing page"] --> B{Action}
    B -->|New Package| C["Click New Package → fill modal → Save"]
    B -->|Edit Package| D["Click Edit on a card → edit modal → Save"]
    B -->|Enable/Disable| E["Click Enable or Disable toggle"]
    B -->|Issue License| F["Click Issue → go to issue form"]
```

Each plan card shows:
- Monthly and annual pricing
- Max device limit
- Feature list
- Active and total license counts
- Revenue contribution (in the Revenue Snapshot table below)

### 3.4 Managing Devices

The **Active Devices** page shows every workstation that has activated a license:

| Column | Meaning |
|---|---|
| Machine ID | SHA-256 fingerprint of the workstation |
| Customer | Business that owns the license |
| Plan | Their subscription tier |
| Store | Store name set during activation |
| Last Seen | Last time the device synced |
| Status | Active or Revoked |

Click **Revoke** to deactivate a specific device (useful when a workstation is stolen or replaced).

---

## 4. POS Users Management

The **POS Users** page in the admin panel lets you manage all cashier/admin accounts across all businesses.

```mermaid
flowchart LR
    A["POS Users page"] --> B["Search/Filter by name, role, business"]
    B --> C{Action}
    C -->|Add User| D["Click Add User → dialog → fill details → Save"]
    C -->|Edit User| E["Click Edit → dialog → modify → Save"]
    C -->|Reset Password| F["Click Reset → dialog → new password → Save"]
    C -->|Enable/Disable| G["Click Disable or Enable toggle"]
    C -->|Unlock| H["Click Unlock on locked accounts"]
    C -->|Delete| I["Click trash icon → confirm"]
```

### User roles

| Role | Permissions |
|---|---|
| **ADMIN** | Full access — all modules, settings, user management |
| **MANAGER** | Sales, products, inventory, reports (no settings) |
| **CASHIER** | Ring up sales, print receipts, suspend/resume sales only |

### Creating a user

1. Click **Add User** — a dialog appears
2. Fill in:
   - **Full Name** — display name
   - **Username** (required) — login ID, unique per business
   - **Password** (required) — minimum 8 characters
   - **Role** — ADMIN, MANAGER, or CASHIER
   - **Business** — which business they belong to (or none for system admin)
   - **Active** — checked by default
3. Click **Save User**

The user will appear on the POS login screen after the next sync cycle (within seconds).

### Unlocking a locked account

If a user enters wrong passwords 5 times, their account locks for 15 minutes. To unlock immediately:
1. Go to **POS Users** in the admin panel
2. Find the user with a "Locked" badge
3. Click **Unlock**

---

## 5. eTIMS / KRA Integration

### 5.1 How eTIMS Works

```mermaid
sequenceDiagram
    participant POS as POS Client
    participant BE as PHP Backend
    participant KRA as KRA eTIMS API

    Note over POS,KRA: One-time setup
    Admin->>BE: Enter KRA credentials (PIN, Branch ID, Device Serial)
    Admin->>BE: Click Initialize Device
    BE->>KRA: selectInitOsdcInfo(tin, bhfId, dvcSrlNo)
    KRA-->>BE: Returns osdc_key (bearer token)
    BE->>BE: Store osdc_key in etims_credentials

    Note over POS,KRA: Every sale
    POS->>BE: Sync completed sale (upload)
    BE->>BE: Check etims_credentials for this business
    BE->>KRA: saveTrnsSalesOsdc(invoice data)
    KRA-->>BE: Returns rcptNo + signature
    BE->>BE: Write etims_status = SUBMITTED on sale
    BE-->>POS: Next sync downloads etims_status
    POS->>POS: Print KRA invoice number on receipt
```

### 5.2 Per-Business Authentication

Each business uses its own KRA credentials. The super admin enters them centrally:

```mermaid
graph LR
    subgraph AdminPanel["Admin Panel → eTIMS page"]
        BIZ1["Nairobi General Store<br/>PIN: P051234567X<br/>Branch: 00"]
        BIZ2["Mombasa Electronics<br/>PIN: P079876543Y<br/>Branch: 00"]
        BIZ3["Kisuma Foods Ltd<br/>PIN: P062345678Z<br/>Branch: 01"]
    end

    BIZ1 -->|"Sales"| KRA1["KRA Account A"]
    BIZ2 -->|"Sales"| KRA2["KRA Account B"]
    BIZ3 -->|"Sales"| KRA3["KRA Account C"]

    style BIZ1 fill:#10b981,color:#fff
    style BIZ2 fill:#2563eb,color:#fff
    style BIZ3 fill:#7c3aed,color:#fff
```

No two businesses share credentials. Each invoice is filed under the correct KRA account automatically.

### 5.3 Setting Up eTIMS for a Business

**Prerequisites (the business must do this with KRA):**
1. Be VAT-registered with KRA (have a KRA PIN)
2. Be onboarded to eTIMS through iTax or a KRA office
3. Request VSCU/API mode access from KRA (not the physical device option)

**Once KRA has enabled them:**

1. Go to **Admin Panel → eTIMS / KRA**
2. Find the business in the table
3. Click **Creds** (credentials button)
4. Fill in:
   - **KRA PIN (TIN)** — e.g. `P051234567X`
   - **Branch ID** — `00` for the main branch
   - **Environment** — Sandbox (testing) or Production (live)
   - **Device Serial** — auto-generated if left blank
5. Click **Save Credentials**
6. Back on the table, click **Init** — this registers the device with KRA
7. (Optional) Click **Codes** to sync KRA's classification code lists
8. Done — every sale will now be submitted to KRA automatically

### 5.4 eTIMS Status Indicators

On the admin panel eTIMS page, each business shows:

| Status | Meaning |
|---|---|
| **Initialized** (green) | Device registered with KRA, ready to submit |
| **Saved** (amber) | Credentials entered but device not yet initialized |
| **Not configured** (grey) | No credentials for this business |

The invoice submission log shows each sale's KRA status:
- **SUBMITTED** — successfully sent to KRA (with receipt number)
- **PENDING** — waiting for sync to submit
- **FAILED** — submission error (will auto-retry up to 5 times)

### 5.5 eTIMS on the POS Client

In the POS **Settings → eTIMS / KRA** tab:

- **Enable eTIMS** toggle — turn on to show KRA info on receipts
- **KRA PIN** field — your business PIN (also printed on receipts)
- **Connection Status** card — shows live submission counts from local data
- **Refresh** button — re-check the current status

When eTIMS is enabled, receipts show:

```
─────────────────────────────
KRA Invoice: 0000000001
eTIMS: Submitted to KRA
─────────────────────────────
```

If the invoice hasn't been submitted yet, it shows `[Pending KRA submission]` instead.

#### Connection Status logic

| Status | Condition | Meaning |
|---|---|---|
| Disabled (grey) | eTIMS toggle off | Enable eTIMS to start submitting |
| KRA PIN required (amber) | Enabled, no PIN | Enter your KRA PIN and save |
| Ready (green) | Enabled + PIN, no sales yet | Configured, waiting for first sale |
| Active — submitting (green) | Submitted invoices exist | Invoices are going to KRA |
| Pending submission (amber) | PENDING invoices exist | Waiting for sync to submit |
| Action needed (red) | FAILED invoices exist | Some invoices failed — will auto-retry |

---

## 6. POS Client — Daily Operations

### 6.1 Making a Sale

```mermaid
flowchart TD
    A["Open POS / Sales screen"] --> B["Scan or search product"]
    B --> C{Add more items?}
    C -->|Yes| B
    C -->|No| D["Click Charge or press F2"]
    D --> E["Select payment method"]
    E --> F{Cash?}
    F -->|Yes| G["Enter cash tendered"]
    F -->|No| H["Enter payment reference<br/>e.g. M-Pesa code"]
    G --> I["Click Complete Sale"]
    H --> I
    I --> J["Receipt prints automatically"]
    J --> K["Stock decremented"]
    K --> L["Sync triggers automatically"]

    style J fill:#10b981,color:#fff
    style L fill:#2563eb,color:#fff
```

### 6.2 Suspend & Resume Sales

| Action | How |
|---|---|
| **Suspend a sale** | Click "Suspend" during checkout — the cart is saved |
| **Resume a sale** | Go to suspended sales list, select and resume |
| **Void a completed sale** | Admin only — find the sale in reports and void it |

### 6.3 Product Management

From the **Products** panel:
- Add products with barcode, SKU, name, price, stock level
- Set tax rate per product (maps to eTIMS tax type)
- Upload product images (synced across workstations)
- Set minimum stock levels for low-stock alerts
- Choose unit of measure from Settings → Units of Measure

### 6.4 Inventory Movements

Track all stock changes with reasons:

| Movement type | When it happens |
|---|---|
| **SALE** | Automatically when a sale completes |
| **PURCHASE** | When stock arrives from a supplier (purchase order received) |
| **ADJUSTMENT** | Manual stock correction (admin/manager) |
| **DAMAGED** | Written-off stock |
| **RETURNED** | Customer return restocked |

---

## 7. Settings & Configuration

The POS Settings screen has these tabs:

```mermaid
graph TB
    subgraph SettingsTabs["Settings Tabs"]
        STORE["Store Info"]
        RCPT["Receipt"]
        PRINT["Printer"]
        TAX["Tax & Loyalty"]
        UNITS["Units of Measure"]
        ETIMS["eTIMS / KRA"]
        SYNC["Sync"]
        LIC["License"]
        BACKUP["Backup"]
        USERS["Users"]
        CATS["Categories"]
    end

    STORE --> RCPT
    RCPT --> PRINT
    PRINT --> TAX
    TAX --> UNITS
    UNITS --> ETIMS
    ETIMS --> SYNC
    SYNC --> LIC
    LIC --> BACKUP
    BACKUP --> USERS
    USERS --> CATS
```

### Key settings

| Tab | What you configure |
|---|---|
| **Store Info** | Shop name, address, phone, logo |
| **Receipt** | Custom header/footer lines, show/hide VAT, QR code, barcode |
| **Printer** | Select thermal printer, paper width (58mm or 80mm) |
| **Tax & Loyalty** | Default tax rate (16% for Kenya VAT), loyalty points rate |
| **Units of Measure** | Custom units for products (pcs, kg, litres, etc.) |
| **eTIMS / KRA** | Enable eTIMS, enter KRA PIN, view submission status |
| **Sync** | Backend API URL, username, password, auto-sync toggle |
| **License** | View license status, activate/renew |
| **Backup** | Backup location and scheduled time |
| **Users** | Manage local POS users (also synced from admin panel) |
| **Categories** | Product categories for organisation |

### Units of Measure

```mermaid
flowchart LR
    A["Settings → Units of Measure"] --> B["Click Add Unit"]
    B --> C["Dialog: enter name + abbreviation"]
    C --> D["Click OK → unit added to table"]
    D --> E["Click Save Settings"]
    E --> F["Units available in product form"]
```

Default units include: pieces (pcs), kilograms (kg), grams (g), litres (l), millilitres (ml), metres (m), boxes (box), dozens (dozen), pairs (pair), bars (bar), bottles (btl), cans (can), sacks (sack), crates (crate), bags (bag), and more.

To add a custom unit:
1. Go to **Settings → Units of Measure**
2. Click **Add Unit**
3. Enter the unit name (e.g. "kilograms") and abbreviation (e.g. "kg")
4. Click **OK** — the unit appears in the table
5. Click **Save Settings** to persist

To remove a unit: select the row and click **Remove Selected**.
To reset to defaults: click **Reset to Defaults** (discards all custom units).

---

## 8. Sync & Multi-Workstation

### 8.1 How Sync Works

```mermaid
sequenceDiagram
    participant W1 as Workstation 1
    participant W2 as Workstation 2
    participant BE as Backend Server

    Note over W1,BE: Auto-sync every 2 seconds (if online)
    W1->>BE: Authenticate (username + password → JWT)
    BE-->>W1: Access token (24h)
    W1->>BE: Upload PENDING/MODIFIED/DELETED records
    W1->>BE: Download changes since last sync
    BE-->>W1: Updated products, prices, users, settings
    W2->>BE: Same sync cycle
    BE-->>W2: Gets W1's changes + eTIMS status
```

### 8.2 Setting Up Multiple Workstations

1. Install the POS client on each machine
2. During setup, use the **same** backend API URL on every workstation
   - Use the server's IP address, **not** `localhost`
   - Example: `http://192.168.1.20/retail-pos-api/api/`
3. Enter the same sync API username and password
4. Activate the same license key on each machine (up to the plan's device limit)
5. All workstations will sync through the backend and see each other's changes

### 8.3 Sync Status Indicators

| Status | Meaning |
|---|---|
| **Ready** | Last sync completed successfully |
| **Syncing…** | Currently uploading/downloading |
| **Offline** | Cannot reach the backend server |
| **Error** | Sync failed (check credentials or network) |

### 8.4 What Syncs

| Entity | Direction | Notes |
|---|---|---|
| Products | Upload + Download | With images (base64), prices, stock |
| Sales | Upload + Download | With line items, eTIMS status comes back |
| Customers | Upload + Download | Loyalty points, credit balance |
| Users | Upload + Download | Password hashes, roles, active status |
| Categories | Upload + Download | |
| Suppliers | Upload + Download | |
| Expenses | Upload + Download | |
| Settings (app_settings) | Download | Backend pushes eTIMS config down |
| eTIMS status (on sales) | Download | KRA receipt number + signature |

---

## 9. Reports & Analytics

### 9.1 Available Reports

| Report | What it shows |
|---|---|
| **Daily Sales** | Today's sales breakdown by hour |
| **Period Sales** | Sales for a date range with totals |
| **Profit Report** | Revenue, COGS, expenses, net profit |
| **Tax Report** | VAT collected, tax-inclusive breakdown |
| **Best Selling Products** | Top 50 products by quantity and revenue |
| **Low Stock Report** | Products at or below minimum stock |
| **Inventory Valuation** | Total stock value at cost price |
| **Sales by Category** | Revenue broken down by product category |
| **Sales by Payment Method** | Revenue by CASH, MPESA, CARD, etc. with totals row |
| **Cashier Performance** | Per-cashier transaction count and revenue |

### 9.2 Analytics Panel

```mermaid
graph TB
    subgraph AnalyticsTabs["Analytics Tabs"]
        OVR["Overview<br/>Income vs Expenses bar chart<br/>+ Revenue donut<br/>+ Daily trend sparkline"]
        PL["Profit & Loss<br/>Waterfall table with<br/>revenue → COGS → expenses → net"]
        BASKET["Market Basket<br/>Co-purchase heatmap<br/>+ association table"]
        HEAT["Demand Heatmap<br/>Transaction volume by<br/>day of week × hour"]
    end
```

### 9.3 Generating a Report

1. Go to **Reports** in the POS
2. Select a report type from the dropdown
3. Choose a date range (From / To)
4. Click **Generate**
5. The table populates with results
6. Export options: **Export PDF**, **Export Excel**, **Print**, or **Template**

### 9.4 Sales by Payment Method

This report breaks down all completed sales by how customers paid:

| Column | Description |
|---|---|
| Payment Method | CASH, MPESA, CARD, CREDIT, etc. |
| Transactions | Count of sales using this method |
| Subtotal | Sum before discount and tax |
| Discount | Total discounts given |
| Tax | VAT collected |
| Total | Grand total (subtotal - discount + tax) |
| Cash Tendered | Cash received (for cash sales) |
| Change Given | Change returned to customer |

A **TOTAL row** at the bottom sums all numeric columns across all payment methods.

---

## 10. Troubleshooting

### Common Issues

| Problem | Cause | Solution |
|---|---|---|
| License key not accepted | Key already used on max devices, or expired | Revoke an old device or renew the license |
| Sync shows "Offline" | Backend server unreachable | Check network, verify API URL uses IP not localhost |
| Sync shows "Error: 401" | Wrong sync username/password | Fix credentials in Settings → Sync |
| Sync shows "Account locked" | 5+ failed sync login attempts | Wait 15 min or reset lockout in admin panel |
| Receipt prints without KRA info | eTIMS not enabled or not initialized | Enable eTIMS in Settings, ensure admin has initialized device |
| eTIMS shows "Failed" invoices | KRA rejected the invoice (e.g. product not registered) | Click "Retry" on the eTIMS page; ensure all products have synced |
| New user doesn't appear on POS | Sync hasn't downloaded the user yet | Wait for next sync cycle (2 seconds) or click manual sync |
| Product not registering with KRA | Item classification code missing | Click "Sync Codes" on the eTIMS page, then retry |
| Units of measure not saving | "Save Settings" not clicked | Click "Save Settings" after adding/editing units |
| Add Unit dialog not appearing | Button click not registering | Ensure you're on the Units of Measure tab, then click Add Unit |

### eTIMS Error Codes

| KRA resultCd | Meaning | Action |
|---|---|---|
| `000` | Success | No action needed |
| `001` | Invalid TIN or branch ID | Verify credentials with KRA |
| `002` | Device not initialized | Click "Initialize Device" in admin |
| `003` | Item not registered | Ensure product has synced and registered |
| `004` | Invoice number conflict | Auto-resolved on retry |
| `999` | Server error | Retry — transient KRA issue |

### Getting Help

| Resource | How to access |
|---|---|
| Admin Panel | `https://yourdomain.com/admin/` |
| Backend Health Check | `GET /api/health` |
| Sync Status | `GET /api/sync/status` (requires auth) |
| eTIMS Stats | `GET /api/etims/stats` (requires admin auth) |

---

## Appendix A: Database Schema Reference

### Core Tables

```mermaid
erDiagram
    businesses ||--o{ licenses : "owns"
    businesses ||--o{ users : "has"
    businesses ||--o{ etims_credentials : "configured"
    license_plans ||--o{ licenses : "priced by"
    licenses ||--o{ license_activations : "activated on"
    licenses ||--o{ etims_invoices : "tracked by"
    users ||--o{ sales : "rings up"
    products ||--o{ sale_items : "sold as"
    sales ||--o{ sale_items : "contains"
```

### eTIMS Tables

| Table | Purpose |
|---|---|
| `etims_credentials` | Per-business KRA credentials + osdc_key |
| `etims_code_cache` | KRA classification/tax/unit code lists |
| `etims_invoices` | Per-invoice submission tracking + retry |

### License Tables

| Table | Purpose |
|---|---|
| `license_plans` | Subscription tiers (Starter, Business, Enterprise) |
| `licenses` | Issued license keys (stored as SHA-256 hash) |
| `license_activations` | Workstation activations per license |
| `license_trials` | 30-day trial registrations per machine |

---

## Appendix B: Keyboard Shortcuts

| Shortcut | Action |
|---|---|
| `F2` | Start checkout / charge |
| `F1` | Search products |
| `F3` | Suspend current sale |
| `F4` | Resume suspended sale |
| `F5` | Refresh current panel |
| `Ctrl+P` | Print receipt |
| `Ctrl+S` | Save (in forms) |
| `Esc` | Cancel / close dialog |

---

*This documentation covers BizFlow POS v2.0.0 with eTIMS integration. For technical API documentation, see the backend README.*
