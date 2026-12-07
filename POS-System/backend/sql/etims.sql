-- ============================================================
-- BizFlow POS — eTIMS (KRA Electronic Tax Invoice Management)
-- Migration: run once after the base schema is applied.
-- Safe to re-run: all statements use IF NOT EXISTS / IF EXISTS.
-- ============================================================

-- ── Per-business KRA VSCU credentials ────────────────────────────────────────
CREATE TABLE IF NOT EXISTS etims_credentials (
    business_id      VARCHAR(36)  NOT NULL PRIMARY KEY,
    tin_no           VARCHAR(20)  NOT NULL COMMENT 'KRA PIN e.g. P051234567X',
    bhf_id           VARCHAR(10)  NOT NULL DEFAULT '00' COMMENT 'Branch/device ID',
    osdc_dvc_srl_no  VARCHAR(50)  NOT NULL COMMENT 'Device serial number',
    osdc_key         TEXT         NULL COMMENT 'Bearer token returned by KRA init',
    initialized      TINYINT(1)   NOT NULL DEFAULT 0,
    environment      VARCHAR(10)  NOT NULL DEFAULT 'sandbox' COMMENT 'sandbox or production',
    last_code_sync   DATETIME     NULL,
    created_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_etims_creds_business
        FOREIGN KEY (business_id) REFERENCES businesses(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ── KRA code list cache (item classification, tax codes, unit codes) ──────────
CREATE TABLE IF NOT EXISTS etims_code_cache (
    id           VARCHAR(36)  NOT NULL PRIMARY KEY DEFAULT (UUID()),
    business_id  VARCHAR(36)  NOT NULL,
    code_type    VARCHAR(30)  NOT NULL COMMENT 'itemClsCd, taxTyCd, unityCd etc.',
    code         VARCHAR(30)  NOT NULL,
    name         VARCHAR(150) NOT NULL,
    raw_json     JSON         NULL,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_etims_code (business_id, code_type, code),
    INDEX idx_etims_code_biz (business_id),
    CONSTRAINT fk_etims_code_business
        FOREIGN KEY (business_id) REFERENCES businesses(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ── Per-invoice KRA submission tracking ──────────────────────────────────────
CREATE TABLE IF NOT EXISTS etims_invoices (
    id             VARCHAR(36)  NOT NULL PRIMARY KEY DEFAULT (UUID()),
    business_id    VARCHAR(36)  NOT NULL,
    sale_id        VARCHAR(36)  NOT NULL,
    receipt_number VARCHAR(50)  NOT NULL,
    etims_rcpt_no  VARCHAR(50)  NULL COMMENT 'KRA-assigned invoice number',
    etims_status   VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    kra_cu_sn      VARCHAR(50)  NULL COMMENT 'KRA CU serial',
    etims_sign     VARCHAR(255) NULL COMMENT 'Signature for receipt QR',
    error_message  TEXT         NULL,
    submitted_at   DATETIME     NULL,
    retry_count    INT          NOT NULL DEFAULT 0,
    created_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_etims_inv_business (business_id),
    INDEX idx_etims_inv_status   (etims_status),
    INDEX idx_etims_inv_sale     (sale_id),
    CONSTRAINT fk_etims_inv_business
        FOREIGN KEY (business_id) REFERENCES businesses(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ── Extend sales table with eTIMS columns ─────────────────────────────────────
ALTER TABLE sales
    ADD COLUMN IF NOT EXISTS etims_status   VARCHAR(20)  NOT NULL DEFAULT 'PENDING'    COMMENT 'PENDING/SUBMITTED/FAILED/EXEMPT',
    ADD COLUMN IF NOT EXISTS etims_rcpt_no  VARCHAR(50)  NULL                           COMMENT 'KRA invoice number',
    ADD COLUMN IF NOT EXISTS etims_sign     VARCHAR(255) NULL                           COMMENT 'KRA verification signature';

-- ── Extend products table with eTIMS columns ─────────────────────────────────
ALTER TABLE products
    ADD COLUMN IF NOT EXISTS etims_item_cd    VARCHAR(50)  NULL     COMMENT 'KRA assigned item code',
    ADD COLUMN IF NOT EXISTS etims_cls_cd     VARCHAR(20)  NULL     COMMENT 'KRA item classification code',
    ADD COLUMN IF NOT EXISTS etims_registered TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1 = saveItem done';

-- Index for quick lookup of unregistered products per business
CREATE INDEX IF NOT EXISTS idx_products_etims_reg ON products(business_id, etims_registered);

-- Index for quick retry queue lookup
CREATE INDEX IF NOT EXISTS idx_sales_etims_status ON sales(business_id, etims_status);
