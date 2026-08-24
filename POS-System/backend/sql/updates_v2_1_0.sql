-- ============================================================
-- BizFlow POS — Database Migration  v2.1.0
-- Compatible with MySQL 5.7+, MySQL 8.x and MariaDB 10.3+
-- ============================================================
-- Each column/index addition is guarded by an information_schema
-- check inside a stored procedure so the script is safe to run
-- on any version and safe to re-run on an already-migrated DB.
--
-- Usage:
--   SOURCE updates_v2_1_0.sql;
--   CALL bp_migrate_v210();
--   DROP PROCEDURE IF EXISTS bp_migrate_v210;
--   SELECT * FROM v_table_row_counts;  -- optional verification
--
-- Sections
--   1. expenses            — NEW table (operating-expense tracking)
--   2. products            — preferred_order_quantity, track_expiry
--   3. users               — permissions column
--   4. categories          — deleted_at, sync_status, indexes
--   5. sales               — deleted_at, status index
--   6. purchase_orders     — deleted_at
--   7. suspended_cart_items— NEW child table
--   8. job_cards           — deleted_at, indexes, unique key
--   9. quotations          — deleted_at, indexes
--  10. inventory_movements — updated_at column + index
--  11. performance indexes — suppliers, sale_items, poi, mpesa
--  12. legacy data patch   — sync_status correction
--  13. verification view
-- ============================================================

SET FOREIGN_KEY_CHECKS = 0;
SET NAMES utf8mb4;

-- ════════════════════════════════════════════════════════════
-- 1. EXPENSES  (new table — always safe, uses CREATE IF NOT EXISTS)
-- ════════════════════════════════════════════════════════════

CREATE TABLE IF NOT EXISTS expenses (
    id          VARCHAR(36)    NOT NULL,
    category    VARCHAR(50)    NOT NULL DEFAULT 'OTHER'
                    COMMENT 'RENT|UTILITIES|SALARIES|SUPPLIES|MAINTENANCE|TRANSPORT|MARKETING|INSURANCE|OTHER',
    description VARCHAR(500)   NOT NULL,
    amount      DECIMAL(12,2)  NOT NULL DEFAULT 0.00,
    date        DATE           NOT NULL,
    reference   VARCHAR(200)   NULL,
    created_by  VARCHAR(36)    NULL,
    sync_status VARCHAR(20)    NOT NULL DEFAULT 'SYNCED',
    created_at  DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME       NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted_at  DATETIME       NULL,
    PRIMARY KEY (id),
    INDEX idx_expenses_date        (date),
    INDEX idx_expenses_category    (category),
    INDEX idx_expenses_sync_status (sync_status),
    INDEX idx_expenses_updated_at  (updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ════════════════════════════════════════════════════════════
-- 7. SUSPENDED CART ITEMS  (new child table — safe CREATE)
-- ════════════════════════════════════════════════════════════

CREATE TABLE IF NOT EXISTS suspended_cart_items (
    id           VARCHAR(36)   NOT NULL,
    cart_id      VARCHAR(36)   NOT NULL,
    product_id   VARCHAR(36)   NULL,
    product_name VARCHAR(255)  NULL,
    product_sku  VARCHAR(50)   NULL,
    quantity     INT           NOT NULL DEFAULT 1,
    unit_price   DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    buying_price DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    discount     DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    tax_rate     DECIMAL(6,2)  NOT NULL DEFAULT 0.00,
    line_total   DECIMAL(12,2) NOT NULL DEFAULT 0.00,
    PRIMARY KEY (id),
    INDEX idx_sci_cart_id (cart_id),
    CONSTRAINT fk_sci_cart FOREIGN KEY (cart_id)
        REFERENCES suspended_carts (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ════════════════════════════════════════════════════════════
-- 13. VERIFICATION VIEW  (always safe, uses CREATE OR REPLACE)
-- ════════════════════════════════════════════════════════════

CREATE OR REPLACE VIEW v_table_row_counts AS
SELECT 'users'                AS tbl, COUNT(*) AS rows FROM users              UNION ALL
SELECT 'categories',                  COUNT(*)          FROM categories         UNION ALL
SELECT 'suppliers',                   COUNT(*)          FROM suppliers           UNION ALL
SELECT 'products',                    COUNT(*)          FROM products            UNION ALL
SELECT 'customers',                   COUNT(*)          FROM customers           UNION ALL
SELECT 'sales',                       COUNT(*)          FROM sales               UNION ALL
SELECT 'sale_items',                  COUNT(*)          FROM sale_items          UNION ALL
SELECT 'purchase_orders',             COUNT(*)          FROM purchase_orders     UNION ALL
SELECT 'purchase_order_items',        COUNT(*)          FROM purchase_order_items UNION ALL
SELECT 'inventory_movements',         COUNT(*)          FROM inventory_movements  UNION ALL
SELECT 'job_cards',                   COUNT(*)          FROM job_cards           UNION ALL
SELECT 'job_card_service_items',      COUNT(*)          FROM job_card_service_items UNION ALL
SELECT 'quotations',                  COUNT(*)          FROM quotations          UNION ALL
SELECT 'quotation_items',             COUNT(*)          FROM quotation_items     UNION ALL
SELECT 'expenses',                    COUNT(*)          FROM expenses            UNION ALL
SELECT 'mpesa_transactions',          COUNT(*)          FROM mpesa_transactions  UNION ALL
SELECT 'suspended_carts',             COUNT(*)          FROM suspended_carts     UNION ALL
SELECT 'suspended_cart_items',        COUNT(*)          FROM suspended_cart_items UNION ALL
SELECT 'audit_logs',                  COUNT(*)          FROM audit_logs          UNION ALL
SELECT 'app_settings',                COUNT(*)          FROM app_settings;

-- ════════════════════════════════════════════════════════════
-- ALL ALTER TABLE and CREATE INDEX statements are wrapped in
-- a single stored procedure that checks information_schema
-- before executing — works on MySQL 5.7+ and MariaDB 10.3+.
-- ════════════════════════════════════════════════════════════

DROP PROCEDURE IF EXISTS bp_migrate_v210;

DELIMITER $$

CREATE PROCEDURE bp_migrate_v210()
BEGIN

    -- ── helper: add column if missing ──────────────────────
    -- Usage: CALL _add_col('table', 'column', 'definition')
    -- We inline the logic directly since nested CALL inside a
    -- procedure is fine but we keep it readable with comments.

    -- ══════════════════════════════════════════════════════
    -- 2. PRODUCTS — preferred_order_quantity
    -- ══════════════════════════════════════════════════════
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'products'
          AND COLUMN_NAME  = 'preferred_order_quantity'
    ) THEN
        ALTER TABLE products
            ADD COLUMN preferred_order_quantity INT NOT NULL DEFAULT 0
            COMMENT 'Suggested reorder quantity shown in low-stock alerts';
    END IF;

    -- 2b. track_expiry
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'products'
          AND COLUMN_NAME  = 'track_expiry'
    ) THEN
        ALTER TABLE products
            ADD COLUMN track_expiry TINYINT(1) NOT NULL DEFAULT 0
            COMMENT 'Enables batch/expiry date tracking for this product';
    END IF;

    -- ══════════════════════════════════════════════════════
    -- 3. USERS — permissions
    -- ══════════════════════════════════════════════════════
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'users'
          AND COLUMN_NAME  = 'permissions'
    ) THEN
        ALTER TABLE users
            ADD COLUMN permissions TEXT NULL
            COMMENT 'Comma-separated permission overrides, e.g. MANAGE_PRODUCTS,VIEW_REPORTS';
    END IF;

    -- ══════════════════════════════════════════════════════
    -- 4. CATEGORIES — deleted_at, sync_status, indexes
    -- ══════════════════════════════════════════════════════
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'categories'
          AND COLUMN_NAME  = 'deleted_at'
    ) THEN
        ALTER TABLE categories
            ADD COLUMN deleted_at DATETIME NULL
            COMMENT 'Soft-delete timestamp — NULL means active';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'categories'
          AND COLUMN_NAME  = 'sync_status'
    ) THEN
        ALTER TABLE categories
            ADD COLUMN sync_status VARCHAR(20) NOT NULL DEFAULT 'SYNCED';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'categories'
          AND INDEX_NAME   = 'idx_categories_sync_status'
    ) THEN
        ALTER TABLE categories
            ADD INDEX idx_categories_sync_status (sync_status);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'categories'
          AND INDEX_NAME   = 'idx_categories_updated_at'
    ) THEN
        ALTER TABLE categories
            ADD INDEX idx_categories_updated_at (updated_at);
    END IF;

    -- ══════════════════════════════════════════════════════
    -- 5. SALES — deleted_at, status index
    -- ══════════════════════════════════════════════════════
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'sales'
          AND COLUMN_NAME  = 'deleted_at'
    ) THEN
        ALTER TABLE sales
            ADD COLUMN deleted_at DATETIME NULL
            COMMENT 'Soft-delete timestamp — NULL means active';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'sales'
          AND INDEX_NAME   = 'idx_sales_status'
    ) THEN
        ALTER TABLE sales ADD INDEX idx_sales_status (status);
    END IF;

    -- ══════════════════════════════════════════════════════
    -- 6. PURCHASE_ORDERS — deleted_at
    -- ══════════════════════════════════════════════════════
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'purchase_orders'
          AND COLUMN_NAME  = 'deleted_at'
    ) THEN
        ALTER TABLE purchase_orders
            ADD COLUMN deleted_at DATETIME NULL
            COMMENT 'Soft-delete timestamp — NULL means active';
    END IF;

    -- ══════════════════════════════════════════════════════
    -- 8. JOB_CARDS — deleted_at, indexes, unique key
    -- ══════════════════════════════════════════════════════
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'job_cards'
          AND COLUMN_NAME  = 'deleted_at'
    ) THEN
        ALTER TABLE job_cards
            ADD COLUMN deleted_at DATETIME NULL
            COMMENT 'Soft-delete timestamp — NULL means active';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'job_cards'
          AND INDEX_NAME   = 'idx_job_cards_customer_name'
    ) THEN
        ALTER TABLE job_cards ADD INDEX idx_job_cards_customer_name (customer_name);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'job_cards'
          AND INDEX_NAME   = 'idx_job_cards_created_at'
    ) THEN
        ALTER TABLE job_cards ADD INDEX idx_job_cards_created_at (created_at);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'job_cards'
          AND INDEX_NAME   = 'uq_job_cards_number'
    ) THEN
        ALTER TABLE job_cards ADD UNIQUE KEY uq_job_cards_number (job_number);
    END IF;

    -- ══════════════════════════════════════════════════════
    -- 9. QUOTATIONS — deleted_at, indexes
    -- ══════════════════════════════════════════════════════
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'quotations'
          AND COLUMN_NAME  = 'deleted_at'
    ) THEN
        ALTER TABLE quotations
            ADD COLUMN deleted_at DATETIME NULL
            COMMENT 'Soft-delete timestamp — NULL means active';
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'quotations'
          AND INDEX_NAME   = 'idx_quotations_status'
    ) THEN
        ALTER TABLE quotations ADD INDEX idx_quotations_status (status);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'quotations'
          AND INDEX_NAME   = 'idx_quotations_created_at'
    ) THEN
        ALTER TABLE quotations ADD INDEX idx_quotations_created_at (created_at);
    END IF;

    -- ══════════════════════════════════════════════════════
    -- 10. INVENTORY_MOVEMENTS — updated_at column + index
    -- ══════════════════════════════════════════════════════
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'inventory_movements'
          AND COLUMN_NAME  = 'updated_at'
    ) THEN
        ALTER TABLE inventory_movements
            ADD COLUMN updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'inventory_movements'
          AND COLUMN_NAME  = 'deleted_at'
    ) THEN
        ALTER TABLE inventory_movements
            ADD COLUMN deleted_at DATETIME NULL;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME   = 'inventory_movements'
          AND INDEX_NAME   = 'idx_inv_updated_at'
    ) THEN
        ALTER TABLE inventory_movements ADD INDEX idx_inv_updated_at (updated_at);
    END IF;

    -- ══════════════════════════════════════════════════════
    -- 11. PERFORMANCE INDEXES — suppliers, sale_items, poi, mpesa
    -- ══════════════════════════════════════════════════════

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME  = 'suppliers'
          AND INDEX_NAME  = 'idx_suppliers_updated_at'
    ) THEN
        ALTER TABLE suppliers ADD INDEX idx_suppliers_updated_at (updated_at);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME  = 'sale_items'
          AND INDEX_NAME  = 'idx_sale_items_sale_id'
    ) THEN
        ALTER TABLE sale_items ADD INDEX idx_sale_items_sale_id (sale_id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME  = 'sale_items'
          AND INDEX_NAME  = 'idx_sale_items_product_id'
    ) THEN
        ALTER TABLE sale_items ADD INDEX idx_sale_items_product_id (product_id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME  = 'purchase_order_items'
          AND INDEX_NAME  = 'idx_poi_po_id'
    ) THEN
        ALTER TABLE purchase_order_items ADD INDEX idx_poi_po_id (po_id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME  = 'purchase_order_items'
          AND INDEX_NAME  = 'idx_poi_product_id'
    ) THEN
        ALTER TABLE purchase_order_items ADD INDEX idx_poi_product_id (product_id);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.STATISTICS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME  = 'mpesa_transactions'
          AND INDEX_NAME  = 'idx_mpesa_updated_at'
    ) THEN
        ALTER TABLE mpesa_transactions ADD INDEX idx_mpesa_updated_at (updated_at);
    END IF;

    -- ══════════════════════════════════════════════════════
    -- 12. LEGACY DATA PATCH — sync_status correction
    -- ══════════════════════════════════════════════════════
    UPDATE categories SET sync_status = 'SYNCED'
    WHERE sync_status = 'PENDING' AND created_at < NOW();

    UPDATE suppliers  SET sync_status = 'SYNCED'
    WHERE sync_status = 'PENDING' AND created_at < NOW();

END$$

DELIMITER ;

-- ── Execute the migration ─────────────────────────────────────────────────────
CALL bp_migrate_v210();

-- Clean up — remove the procedure after use
DROP PROCEDURE IF EXISTS bp_migrate_v210;

SET FOREIGN_KEY_CHECKS = 1;

-- ── Verify ────────────────────────────────────────────────────────────────────
-- Run this to confirm every table is present and shows its row count:
--   SELECT * FROM v_table_row_counts;
-- ── End of updates_v2_1_0.sql ─────────────────────────────────────────────────
