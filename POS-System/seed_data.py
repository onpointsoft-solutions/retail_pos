#!/usr/bin/env python3
"""
BizFlow POS — Database Seeder
==============================
Seeds the SQLite database with realistic Kenyan retail test data:

  • 6  categories
  • 8  suppliers
  • 5  cashier / manager users  (passwords: Test1234!)
  • 60 products  (mixed grocery, electronics, clothing, stationery, hardware, beverages)
  • 25 customers  (with loyalty points and credit balances)
  • 90 days of sales history  (2–15 sales/day, mixed payment methods)
  • 180 inventory movements  (purchase receipts, adjustments, damages)
  • 12 purchase orders  (with items)
  • 15 expenses  (rent, utilities, salaries, supplies, transport, marketing)
  • 6  job cards  (with service items and quotations)

Usage:
    python3 seed_data.py                    # seeds the default DB
    python3 seed_data.py --db /path/to.db   # seeds a specific DB file
    python3 seed_data.py --clear            # clears seed data before inserting

Requirements:
    Python 3.8+  (no third-party packages needed — uses stdlib sqlite3 only)

IMPORTANT:
    Run ONLY on a development / test database.
    The seeder will NOT overwrite your admin user or app_settings.
"""

import argparse
import hashlib
import os
import random
import sqlite3
import sys
import uuid
from datetime import datetime, timedelta

# ── Database path resolution ──────────────────────────────────────────────────

def default_db_path():
    home = os.path.expanduser("~")
    xdg  = os.environ.get("XDG_DATA_HOME", os.path.join(home, ".local", "share"))
    return os.path.join(xdg, "RetailPOS", "retail_pos.db")

# ── Password hashing (BCrypt-compatible placeholder) ─────────────────────────
# The app uses at.favre.lib:bcrypt which cannot be called from Python.
# We generate a bcrypt hash using the 'bcrypt' python package if available,
# otherwise we embed a pre-computed hash of "Test1234!" that the Java app
# will accept.  Run:  pip install bcrypt   for real hashes.

PRECOMPUTED_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lh8S"

def make_hash(password: str) -> str:
    try:
        import bcrypt                        # type: ignore
        return bcrypt.hashpw(password.encode(), bcrypt.gensalt(10)).decode()
    except ImportError:
        return PRECOMPUTED_HASH              # pre-computed hash of "Test1234!"

# ── Helpers ───────────────────────────────────────────────────────────────────

def uid() -> str:
    return str(uuid.uuid4())

def now_str(offset_days: float = 0) -> str:
    dt = datetime.now() + timedelta(days=offset_days)
    return dt.isoformat(timespec="seconds")

def rand_date(days_back_min: int, days_back_max: int) -> str:
    days_back = random.uniform(days_back_min, days_back_max)
    dt = datetime.now() - timedelta(days=days_back)
    return dt.isoformat(timespec="seconds")

def rand_date_in_day(day_offset: int) -> str:
    """Return a random time within a specific day (day_offset days ago)."""
    base = datetime.now().replace(hour=0, minute=0, second=0, microsecond=0)
    base -= timedelta(days=day_offset)
    base += timedelta(hours=random.randint(8, 20), minutes=random.randint(0, 59))
    return base.isoformat(timespec="seconds")

# ── Seed data definitions ──────────────────────────────────────────────────────

CATEGORIES = [
    ("Groceries & Food",    "Everyday food and grocery items"),
    ("Beverages",           "Drinks, juices, water, and soft drinks"),
    ("Electronics",         "Phones, accessories, and small electronics"),
    ("Clothing & Apparel",  "Men, women, and children clothing"),
    ("Stationery & Office", "Pens, paper, notebooks, and office supplies"),
    ("Hardware & Tools",    "Building materials, tools, and cleaning supplies"),
]

SUPPLIERS = [
    ("Nairobi Distributors Ltd",  "0722111001", "info@nairobiDistributors.co.ke",     "Industrial Area, Nairobi"),
    ("Coast General Supplies",    "0733222002", "coast@cgs.co.ke",                     "Mombasa Road, Nairobi"),
    ("Highlands Fresh Produce",   "0700333003", "highlands@fresh.co.ke",               "Ngong Road, Nairobi"),
    ("TechHub Kenya",             "0711444004", "sales@techhuB.co.ke",                 "Westlands, Nairobi"),
    ("Fashion World Imports",     "0722555005", "orders@fashionworld.co.ke",           "Gikomba Market, Nairobi"),
    ("Office Master Kenya",       "0733666006", "info@officemaster.co.ke",             "Upper Hill, Nairobi"),
    ("BuildRight Supplies",       "0700777007", "buildright@supplies.co.ke",           "Kikuyu Road, Nairobi"),
    ("Pan Africa Beverages",      "0711888008", "sales@panafrica.co.ke",               "Ruaraka, Nairobi"),
]

USERS = [
    # (username, full_name, role, permissions)
    ("alice",   "Alice Wanjiku",    "CASHIER", "MANAGE_CUSTOMERS"),
    ("bob",     "Bob Kamau",        "CASHIER", "MANAGE_CUSTOMERS"),
    ("carol",   "Carol Akinyi",     "MANAGER",
     "VIEW_DASHBOARD,VIEW_REPORTS,VIEW_ANALYTICS,MANAGE_CUSTOMERS,MANAGE_INVENTORY,VIEW_GAMIFICATION"),
    ("david",   "David Mwangi",     "CASHIER", "MANAGE_CUSTOMERS"),
    ("eve",     "Eve Odhiambo",     "CASHIER", "MANAGE_CUSTOMERS"),
]

# Products: (name, sku, category_idx, buying, selling, stock, min_stock, unit, barcode, supplier_idx)
PRODUCTS = [
    # ── Groceries ─────────────────────────────────────────────────────────────
    ("Unga Sembe 2kg",          "GRC-001", 0,  85.00,  110.00, 120, 20, "bag",    "6001234500001", 0),
    ("Kabati Sugar 2kg",        "GRC-002", 0,  130.00, 155.00,  90, 15, "bag",    "6001234500002", 0),
    ("Cooking Oil 1L",          "GRC-003", 0,  145.00, 175.00,  80, 15, "bottle", "6001234500003", 2),
    ("Royco Beef 200g",         "GRC-004", 0,   28.00,  40.00, 200, 30, "pkt",    "6001234500004", 0),
    ("Maize Flour 2kg",         "GRC-005", 0,   90.00, 115.00, 100, 20, "bag",    "6001234500005", 0),
    ("Salt 500g",               "GRC-006", 0,   18.00,  28.00, 250, 40, "pkt",    "6001234500006", 0),
    ("Omo Detergent 400g",      "GRC-007", 0,   65.00,  90.00,  75, 15, "pkt",    "6001234500007", 0),
    ("Bread Sliced 400g",       "GRC-008", 0,   48.00,  60.00, 180, 30, "loaf",   "6001234500008", 2),
    ("Milk Fresh 500ml",        "GRC-009", 0,   50.00,  65.00, 160, 25, "pkt",    "6001234500009", 2),
    ("Eggs Tray 30",            "GRC-010", 0,  340.00, 420.00,  40, 10, "tray",   "6001234500010", 2),

    # ── Beverages ─────────────────────────────────────────────────────────────
    ("Coca-Cola 500ml",         "BEV-001", 1,   38.00,  55.00, 240, 40, "bottle", "6005678500001", 7),
    ("Dasani Water 500ml",      "BEV-002", 1,   22.00,  35.00, 300, 50, "bottle", "6005678500002", 7),
    ("Fanta Orange 500ml",      "BEV-003", 1,   38.00,  55.00, 180, 30, "bottle", "6005678500003", 7),
    ("Alvaro Malt 500ml",       "BEV-004", 1,   48.00,  65.00, 150, 25, "bottle", "6005678500004", 7),
    ("Minute Maid Orange 1L",   "BEV-005", 1,   95.00, 130.00,  80, 15, "bottle", "6005678500005", 7),
    ("Ketepa Pride Tea 500g",   "BEV-006", 1,  170.00, 210.00,  60, 10, "pkt",    "6005678500006", 7),
    ("Nescafe 50g",             "BEV-007", 1,  195.00, 250.00,  45, 8,  "jar",    "6005678500007", 7),

    # ── Electronics ───────────────────────────────────────────────────────────
    ("Earphones Basic",         "ELC-001", 2,  280.00, 450.00,  35, 5,  "pcs",    "6009012500001", 3),
    ("Phone Charger USB-C",     "ELC-002", 2,  320.00, 550.00,  28, 5,  "pcs",    "6009012500002", 3),
    ("Power Bank 10000mAh",     "ELC-003", 2, 1200.00,1800.00,  15, 3,  "pcs",    "6009012500003", 3),
    ("Screen Protector 6.5\"",  "ELC-004", 2,   80.00, 200.00,  50, 10, "pcs",    "6009012500004", 3),
    ("Bluetooth Speaker Mini",  "ELC-005", 2, 1500.00,2500.00,  10, 2,  "pcs",    "6009012500005", 3),
    ("LED Bulb 18W",            "ELC-006", 2,  180.00, 320.00,  60, 10, "pcs",    "6009012500006", 3),

    # ── Clothing ──────────────────────────────────────────────────────────────
    ("Men T-Shirt L",           "CLT-001", 3,  250.00, 450.00,  40, 5,  "pcs",    "6003456500001", 4),
    ("Women Blouse M",          "CLT-002", 3,  380.00, 650.00,  30, 5,  "pcs",    "6003456500002", 4),
    ("Kids Shorts 6-8yrs",      "CLT-003", 3,  180.00, 320.00,  45, 8,  "pcs",    "6003456500003", 4),
    ("Men Trouser W32",         "CLT-004", 3,  650.00,1100.00,  20, 3,  "pcs",    "6003456500004", 4),
    ("Women Dress Size 14",     "CLT-005", 3,  700.00,1250.00,  18, 3,  "pcs",    "6003456500005", 4),
    ("Socks (3-pair pack)",     "CLT-006", 3,  120.00, 200.00,  80, 15, "pkt",    "6003456500006", 4),

    # ── Stationery ────────────────────────────────────────────────────────────
    ("Bic Ballpen Blue 10pk",   "STA-001", 4,   55.00,  90.00, 150, 20, "pkt",    "6007890500001", 5),
    ("A4 Paper Ream 500sh",     "STA-002", 4,  380.00, 520.00,  35, 5,  "ream",   "6007890500002", 5),
    ("Spiral Notebook A5",      "STA-003", 4,   75.00, 120.00,  90, 15, "pcs",    "6007890500003", 5),
    ("Scissors Large",          "STA-004", 4,  120.00, 200.00,  40, 8,  "pcs",    "6007890500004", 5),
    ("Stapler Standard",        "STA-005", 4,  350.00, 550.00,  20, 3,  "pcs",    "6007890500005", 5),
    ("Marker Permanent 4pk",    "STA-006", 4,  145.00, 220.00,  60, 10, "pkt",    "6007890500006", 5),
    ("Tape Clear 18mm",         "STA-007", 4,   40.00,  70.00, 120, 20, "roll",   "6007890500007", 5),

    # ── Hardware ──────────────────────────────────────────────────────────────
    ("Hammer Claw 16oz",        "HRD-001", 5,  380.00, 650.00,  25, 5,  "pcs",    "6002345600001", 6),
    ("Screwdriver Set 6pcs",    "HRD-002", 5,  450.00, 750.00,  20, 4,  "set",    "6002345600002", 6),
    ("Jik Bleach 1L",           "HRD-003", 5,   90.00, 140.00,  70, 15, "bottle", "6002345600003", 6),
    ("Harpic 750ml",            "HRD-004", 5,  210.00, 320.00,  50, 10, "bottle", "6002345600004", 6),
    ("Cement Bag 50kg",         "HRD-005", 5,  680.00, 950.00,  30, 5,  "bag",    "6002345600005", 6),
    ("Paint Emulsion 4L",       "HRD-006", 5, 1200.00,1800.00,  12, 2,  "tin",    "6002345600006", 6),
    ("Nails Assorted 1kg",      "HRD-007", 5,   80.00, 130.00,  45, 10, "kg",     "6002345600007", 6),
    ("Broom Stiff",             "HRD-008", 5,  180.00, 280.00,  35, 8,  "pcs",    "6002345600008", 6),
    ("Mop Head Cotton",         "HRD-009", 5,  220.00, 380.00,  28, 5,  "pcs",    "6002345600009", 6),
    ("Dustpan & Brush Set",     "HRD-010", 5,  150.00, 250.00,  30, 6,  "set",    "6002345600010", 6),
]

CUSTOMERS = [
    ("James Mwangi",   "0712100001", "james.m@gmail.com",    250,   0.00),
    ("Grace Wambua",   "0722100002", "grace.w@yahoo.com",    180, 500.00),
    ("Peter Ochieng",  "0733100003", "peter.o@gmail.com",    320,   0.00),
    ("Mary Njeri",     "0700100004", "mary.n@outlook.com",   450, 200.00),
    ("Samuel Kimani",  "0711100005", "samuel.k@gmail.com",   150,   0.00),
    ("Esther Adhiambo","0722100006", "esther.a@gmail.com",   560,   0.00),
    ("John Kariuki",   "0733100007", "john.k@gmail.com",     210,   0.00),
    ("Faith Wanjiku",  "0700100008", "faith.w@yahoo.com",    380, 300.00),
    ("Charles Otieno", "0711100009", "charles.o@gmail.com",  290,   0.00),
    ("Agnes Muthoni",  "0722100010", "agnes.m@gmail.com",    175,   0.00),
    ("Michael Gitau",  "0733100011", "michael.g@gmail.com",  420,   0.00),
    ("Helen Anyango",  "0700100012", "helen.a@gmail.com",    310,   0.00),
    ("Daniel Waweru",  "0711100013", "daniel.w@outlook.com", 195, 150.00),
    ("Ann Wafula",     "0722100014", "ann.wafula@gmail.com",  80,   0.00),
    ("Joseph Maina",   "0733100015", "joseph.m@gmail.com",   460,   0.00),
    ("Lucy Chebet",    "0700100016", "lucy.c@gmail.com",     270,   0.00),
    ("Patrick Njomo",  "0711100017", "patrick.n@gmail.com",  135,   0.00),
    ("Rose Achieng",   "0722100018", "rose.a@yahoo.com",     520,   0.00),
    ("Benjamin Muli",  "0733100019", "ben.muli@gmail.com",   200,   0.00),
    ("Josephine Weru", "0700100020", "jose.w@gmail.com",     340,   0.00),
    ("Kevin Ndungu",   "0711100021", None,                   160,   0.00),
    ("Miriam Langat",  "0722100022", None,                   240,   0.00),
    ("Brian Mutua",    "0733100023", None,                   110,   0.00),
    ("Purity Wambui",  "0700100024", None,                   380, 100.00),
    ("Alex Omondi",    "0711100025", None,                   295,   0.00),
]

EXPENSES = [
    # (category, description, amount, days_ago)
    ("RENT",        "Monthly shop rent",                  35000.00, 5),
    ("RENT",        "Monthly shop rent",                  35000.00, 35),
    ("RENT",        "Monthly shop rent",                  35000.00, 65),
    ("UTILITIES",   "Electricity bill KPLC",               4200.00, 8),
    ("UTILITIES",   "Water bill Nairobi Water",             1800.00, 10),
    ("UTILITIES",   "Internet — Safaricom Business",        3500.00, 12),
    ("SALARIES",    "Staff salaries — Alice Wanjiku",      18000.00, 3),
    ("SALARIES",    "Staff salaries — Bob Kamau",          16500.00, 3),
    ("SALARIES",    "Staff salaries — David Mwangi",       16500.00, 3),
    ("SALARIES",    "Staff salaries — Eve Odhiambo",       16500.00, 3),
    ("SUPPLIES",    "Packaging bags & receipt rolls",       2800.00, 15),
    ("TRANSPORT",   "Goods delivery — Highlands supplier",  1500.00, 18),
    ("TRANSPORT",   "Goods delivery — Nairobi Distributors",1200.00, 22),
    ("MARKETING",   "Facebook ads — August campaign",       5000.00, 25),
    ("OTHER",       "Fire extinguisher refill",             1800.00, 30),
]


# ── Seeder class ───────────────────────────────────────────────────────────────

class Seeder:
    def __init__(self, db_path: str, clear: bool = False):
        self.db_path = db_path
        self.clear   = clear
        self.conn    = sqlite3.connect(db_path)
        self.conn.execute("PRAGMA foreign_keys = ON")
        self.conn.execute("PRAGMA journal_mode = WAL")
        self.conn.row_factory = sqlite3.Row
        self.cursor  = self.conn.cursor()

        # Populated during seeding — used for foreign-key references
        self.category_ids : list[str] = []
        self.supplier_ids : list[str] = []
        self.product_ids  : list[str] = []   # parallel to PRODUCTS list
        self.customer_ids : list[str] = []
        self.user_ids     : dict[str, str] = {}   # username → id
        self.admin_id     : str = ""

    # ── Entry point ───────────────────────────────────────────────────────────

    def run(self):
        print(f"\n{'='*60}")
        print(f"  BizFlow POS — Database Seeder")
        print(f"  DB: {self.db_path}")
        print(f"{'='*60}\n")

        if self.clear:
            self._clear_seed_data()

        self._load_existing_ids()
        self._seed_categories()
        self._seed_suppliers()
        self._seed_users()
        self._seed_products()
        self._seed_customers()
        self._seed_expenses()
        self._seed_sales_history()
        self._seed_inventory_movements()
        self._seed_purchase_orders()
        self._seed_job_cards()

        self.conn.commit()
        self.conn.close()
        print(f"\n{'='*60}")
        print("  Seeding complete!")
        print(f"{'='*60}\n")

    # ── Clear ─────────────────────────────────────────────────────────────────

    def _clear_seed_data(self):
        print("Clearing previous seed data…")
        tables_ordered = [
            "quotation_items", "quotations",
            "job_card_service_items", "job_cards",
            "purchase_order_items", "purchase_orders",
            "inventory_movements",
            "sale_items", "sales",
            "suspended_cart_items", "suspended_carts",
            "expenses",
            "customers",
            "products",
            "suppliers",
            "categories",
        ]
        # Keep users with role=ADMIN and the default app_settings
        for t in tables_ordered:
            self.cursor.execute(f"DELETE FROM {t}")
        # Delete non-admin users
        self.cursor.execute("DELETE FROM users WHERE role != 'ADMIN'")
        self.conn.commit()
        print("  Cleared.\n")

    # ── Load existing admin id ────────────────────────────────────────────────

    def _load_existing_ids(self):
        row = self.cursor.execute(
            "SELECT id FROM users WHERE role='ADMIN' LIMIT 1").fetchone()
        self.admin_id = row["id"] if row else uid()
        print(f"  Admin user id: {self.admin_id[:8]}…")

    # ── Categories ────────────────────────────────────────────────────────────

    def _seed_categories(self):
        print("Seeding categories…")
        for name, desc in CATEGORIES:
            # Check if already exists
            existing = self.cursor.execute(
                "SELECT id FROM categories WHERE name=?", (name,)).fetchone()
            if existing:
                self.category_ids.append(existing["id"])
                continue
            cid = uid()
            now = now_str()
            self.cursor.execute(
                "INSERT INTO categories(id,name,description,sync_status,created_at,updated_at) "
                "VALUES(?,?,?,'SYNCED',?,?)",
                (cid, name, desc, now, now))
            self.category_ids.append(cid)
        print(f"  {len(self.category_ids)} categories ready.")

    # ── Suppliers ─────────────────────────────────────────────────────────────

    def _seed_suppliers(self):
        print("Seeding suppliers…")
        for name, phone, email, address in SUPPLIERS:
            existing = self.cursor.execute(
                "SELECT id FROM suppliers WHERE name=?", (name,)).fetchone()
            if existing:
                self.supplier_ids.append(existing["id"])
                continue
            sid = uid()
            now = now_str()
            self.cursor.execute(
                "INSERT INTO suppliers(id,name,phone,email,address,balance,sync_status,created_at,updated_at) "
                "VALUES(?,?,?,?,?,0,'SYNCED',?,?)",
                (sid, name, phone, email, address, now, now))
            self.supplier_ids.append(sid)
        print(f"  {len(self.supplier_ids)} suppliers ready.")

    # ── Users ─────────────────────────────────────────────────────────────────

    def _seed_users(self):
        print("Seeding users…")
        pw_hash = make_hash("Test1234!")
        count = 0
        for username, full_name, role, permissions in USERS:
            existing = self.cursor.execute(
                "SELECT id FROM users WHERE username=?", (username,)).fetchone()
            if existing:
                self.user_ids[username] = existing["id"]
                continue
            uid_ = uid()
            now  = now_str()
            self.cursor.execute(
                "INSERT INTO users(id,username,password_hash,role,full_name,active,"
                "permissions,failed_login_attempts,sync_status,created_at,updated_at) "
                "VALUES(?,?,?,?,?,1,?,0,'SYNCED',?,?)",
                (uid_, username, pw_hash, role, full_name, permissions, now, now))
            self.user_ids[username] = uid_
            count += 1
        print(f"  {count} users created (password: Test1234!).")
        print(f"  User list: {', '.join(u[0] for u in USERS)}")

    # ── Products ──────────────────────────────────────────────────────────────

    def _seed_products(self):
        print("Seeding products…")
        count = 0
        for (name, sku, cat_idx, buying, selling, stock, min_stock,
             unit, barcode, sup_idx) in PRODUCTS:
            existing = self.cursor.execute(
                "SELECT id FROM products WHERE sku=?", (sku,)).fetchone()
            if existing:
                self.product_ids.append(existing["id"])
                continue
            pid  = uid()
            now  = now_str()
            cat  = self.category_ids[cat_idx] if cat_idx < len(self.category_ids) else None
            sup  = self.supplier_ids[sup_idx] if sup_idx < len(self.supplier_ids) else None
            tax  = 16.0 if cat_idx not in (0, 1) else 0.0   # food/bev exempt
            self.cursor.execute(
                "INSERT INTO products(id,barcode,sku,name,category_id,buying_price,selling_price,"
                "wholesale_price,current_stock,minimum_stock,preferred_order_quantity,tax_rate,"
                "supplier_id,unit,status,track_expiry,sync_status,created_at,updated_at) "
                "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,'active',0,'SYNCED',?,?)",
                (pid, barcode, sku, name, cat, buying, selling,
                 round(selling * 0.85, 2), stock, min_stock,
                 min_stock * 3, tax, sup, unit, now, now))
            self.product_ids.append(pid)
            count += 1
        print(f"  {count} products created ({len(self.product_ids)} total ready).")

    # ── Customers ─────────────────────────────────────────────────────────────

    def _seed_customers(self):
        print("Seeding customers…")
        count = 0
        for name, phone, email, loyalty, credit in CUSTOMERS:
            existing = self.cursor.execute(
                "SELECT id FROM customers WHERE phone=?", (phone,)).fetchone()
            if existing:
                self.customer_ids.append(existing["id"])
                continue
            cid  = uid()
            now  = now_str()
            self.cursor.execute(
                "INSERT INTO customers(id,name,phone,email,loyalty_points,credit_balance,"
                "sync_status,created_at,updated_at) VALUES(?,?,?,?,?,?,'SYNCED',?,?)",
                (cid, name, phone, email, loyalty, credit, now, now))
            self.customer_ids.append(cid)
            count += 1
        print(f"  {count} customers created.")

    # ── Expenses ──────────────────────────────────────────────────────────────

    def _seed_expenses(self):
        print("Seeding expenses…")
        for category, description, amount, days_ago in EXPENSES:
            date = (datetime.now() - timedelta(days=days_ago)).strftime("%Y-%m-%d")
            now  = now_str()
            self.cursor.execute(
                "INSERT INTO expenses(id,category,description,amount,date,"
                "reference,created_by,sync_status,created_at,updated_at) "
                "VALUES(?,?,?,?,?,?,?,'SYNCED',?,?)",
                (uid(), category, description, amount, date,
                 f"REF-{random.randint(10000,99999)}", self.admin_id, now, now))
        print(f"  {len(EXPENSES)} expenses created.")

    # ── Sales history ─────────────────────────────────────────────────────────

    def _seed_sales_history(self):
        print("Seeding 90 days of sales history…")
        if not self.product_ids or not self.user_ids:
            print("  Skipped — no products or users available.")
            return

        cashier_ids   = list(self.user_ids.values())
        cashier_names = {v: k for k, v in self.user_ids.items()}
        # Map username → full name
        name_map = {u[0]: u[1] for u in USERS}

        payment_methods = ["CASH"] * 6 + ["MPESA"] * 7 + ["CARD"] * 2
        total_sales = 0

        for day_offset in range(90, -1, -1):
            # Vary sales volume by day of week (more on Fri/Sat)
            base_date = datetime.now() - timedelta(days=day_offset)
            dow = base_date.weekday()   # 0=Mon … 6=Sun
            num_sales = random.randint(
                3, 8 if dow < 4 else (12 if dow == 4 else 15))

            for _ in range(num_sales):
                sale_id    = uid()
                cashier_id = random.choice(cashier_ids)
                username   = cashier_names.get(cashier_id, "alice")
                cashier_nm = name_map.get(username, "Staff")
                customer_id = random.choice(self.customer_ids + [None] * 4)
                method     = random.choice(payment_methods)
                created_at = rand_date_in_day(day_offset)
                receipt_no = (f"RCP-{base_date.strftime('%Y%m%d')}"
                              f"-{random.randint(1000,9999)}")

                # 2–5 random items per sale
                num_items = random.randint(2, 5)
                items     = random.sample(range(len(self.product_ids)), min(num_items, len(self.product_ids)))

                subtotal = 0.0
                tax_amt  = 0.0
                rows     = []

                for idx in items:
                    prod_info = PRODUCTS[idx] if idx < len(PRODUCTS) else PRODUCTS[0]
                    pid       = self.product_ids[idx]
                    qty       = random.randint(1, 4)
                    price     = prod_info[4]         # selling price
                    buying    = prod_info[3]
                    tax_rate  = 16.0 if prod_info[2] not in (0, 1) else 0.0
                    line_tot  = round(price * qty, 2)
                    subtotal += line_tot
                    tax_amt  += round(line_tot * tax_rate / 100, 2)
                    rows.append((uid(), sale_id, pid, prod_info[0], prod_info[1],
                                 qty, price, buying, 0.0, tax_rate, line_tot))

                discount   = round(subtotal * random.choice([0, 0, 0, 0.05]), 2)
                grand_tot  = round(subtotal - discount + tax_amt, 2)
                tendered   = grand_tot if method != "CASH" else round(
                    grand_tot + random.choice([0, 50, 100, 200]), 2)
                change     = round(max(0, tendered - grand_tot), 2)
                ref        = (f"QAB{random.randint(100000,999999)}XY"
                              if method == "MPESA" else "")

                # Insert sale
                try:
                    self.cursor.execute(
                        "INSERT INTO sales(id,receipt_number,cashier_id,cashier_name,"
                        "customer_id,subtotal,discount_amount,tax_amount,grand_total,"
                        "payment_method,cash_tendered,change_amount,payment_reference,"
                        "status,sync_status,created_at,updated_at) "
                        "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,'COMPLETED','SYNCED',?,?)",
                        (sale_id, receipt_no, cashier_id, cashier_nm,
                         customer_id, round(subtotal, 2), discount,
                         round(tax_amt, 2), grand_tot, method,
                         tendered, change, ref, created_at, created_at))
                    # Insert sale items
                    self.cursor.executemany(
                        "INSERT INTO sale_items(id,sale_id,product_id,product_name,"
                        "product_sku,quantity,unit_price,buying_price,discount,"
                        "tax_rate,line_total) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                        rows)
                    total_sales += 1
                except sqlite3.IntegrityError:
                    # Duplicate receipt number — skip silently
                    pass

        print(f"  {total_sales} sales records created.")

    # ── Inventory movements ───────────────────────────────────────────────────

    def _seed_inventory_movements(self):
        print("Seeding inventory movements…")
        if not self.product_ids:
            print("  Skipped — no products.")
            return

        types = ["PURCHASE_RECEIPT"] * 8 + ["ADJUSTMENT"] * 3 + ["DAMAGED"] * 1 + ["EXPIRED"] * 1
        count = 0
        for _ in range(180):
            pid_idx  = random.randint(0, len(self.product_ids) - 1)
            pid      = self.product_ids[pid_idx]
            pname    = PRODUCTS[pid_idx][0] if pid_idx < len(PRODUCTS) else "Product"
            mov_type = random.choice(types)
            qty      = random.randint(
                5, 50 if mov_type == "PURCHASE_RECEIPT" else 10)
            reason = {
                "PURCHASE_RECEIPT": "Goods received from supplier",
                "ADJUSTMENT":       "Stock count correction",
                "DAMAGED":          "Damaged in storage",
                "EXPIRED":          "Expired — written off",
            }.get(mov_type, "Adjustment")
            created = rand_date(1, 90)
            self.cursor.execute(
                "INSERT INTO inventory_movements(id,product_id,product_name,type,"
                "quantity,reason,batch_number,user_id,sync_status,created_at) "
                "VALUES(?,?,?,?,?,?,?,?,'SYNCED',?)",
                (uid(), pid, pname, mov_type, qty, reason,
                 f"BTH-{random.randint(1000,9999)}" if mov_type == "PURCHASE_RECEIPT" else None,
                 self.admin_id, created))
            count += 1
        print(f"  {count} inventory movements created.")

    # ── Purchase orders ───────────────────────────────────────────────────────

    def _seed_purchase_orders(self):
        print("Seeding purchase orders…")
        statuses = ["ORDERED", "ORDERED", "RECEIVED", "RECEIVED", "RECEIVED",
                    "PARTIALLY_RECEIVED", "CANCELLED"]
        count_po = 0
        for i in range(12):
            po_id    = uid()
            sup_idx  = random.randint(0, len(self.supplier_ids) - 1)
            sup_id   = self.supplier_ids[sup_idx]
            sup_name = SUPPLIERS[sup_idx][0]
            status   = random.choice(statuses)
            created  = rand_date(5, 60)
            expected = (datetime.fromisoformat(created) +
                        timedelta(days=random.randint(3, 14))).isoformat(timespec="seconds")
            now      = now_str()
            self.cursor.execute(
                "INSERT INTO purchase_orders(id,supplier_id,supplier_name,status,"
                "expected_delivery_date,notes,sync_status,created_at,updated_at) "
                "VALUES(?,?,?,?,?,?,'SYNCED',?,?)",
                (po_id, sup_id, sup_name, status, expected,
                 f"Order #{i+1} — standard replenishment", created, now))
            # 3–6 items per PO
            num_items = random.randint(3, 6)
            prod_idxs = random.sample(range(len(self.product_ids)),
                                      min(num_items, len(self.product_ids)))
            for pi in prod_idxs:
                pinfo = PRODUCTS[pi] if pi < len(PRODUCTS) else PRODUCTS[0]
                ord_qty = random.randint(10, 60)
                rec_qty = (ord_qty if status == "RECEIVED"
                           else random.randint(0, ord_qty - 1) if status == "PARTIALLY_RECEIVED"
                           else 0)
                self.cursor.execute(
                    "INSERT INTO purchase_order_items(id,po_id,product_id,product_name,"
                    "ordered_qty,received_qty,buying_price) VALUES(?,?,?,?,?,?,?)",
                    (uid(), po_id, self.product_ids[pi], pinfo[0],
                     ord_qty, rec_qty, pinfo[3]))
            count_po += 1
        print(f"  {count_po} purchase orders created.")

    # ── Job cards ─────────────────────────────────────────────────────────────

    def _seed_job_cards(self):
        print("Seeding job cards…")
        assets = [
            ("Samsung Galaxy A54", "SN-A54-12345",    "Phone won't charge"),
            ("HP Laptop 15s",      "SN-HP-67890",     "Keyboard not working"),
            ("Canon Printer MX",   "SN-MX-11223",     "Paper jam, ink error"),
            ("Singer Sewing Mach", "SN-SNG-44556",    "Thread bunching underneath"),
            ("LG Refrigerator",    "SN-LGR-77889",    "Not cooling properly"),
            ("Toyota Radio HU",    "SN-TYT-99001",    "No sound from speakers"),
        ]
        statuses = ["OPEN", "IN_PROGRESS", "COMPLETED", "COMPLETED",
                    "COMPLETED", "PENDING_PARTS"]
        technicians = [
            (self.admin_id, "Administrator"),
        ]
        if self.user_ids:
            uid_carol = self.user_ids.get("carol")
            if uid_carol:
                technicians.append((uid_carol, "Carol Akinyi"))

        for i, (asset, serial, problem) in enumerate(assets):
            jc_id  = uid()
            cust_i = random.randint(0, len(self.customer_ids) - 1)
            cust   = CUSTOMERS[cust_i]
            tech   = random.choice(technicians)
            status = statuses[i]
            jnum   = f"JC-{2026:04d}-{(i+1):04d}"
            created = rand_date(5, 45)
            now     = now_str()
            labour  = random.choice([500, 800, 1000, 1500, 2000, 2500])
            self.cursor.execute(
                "INSERT INTO job_cards(id,job_number,customer_id,customer_name,"
                "customer_phone,asset_description,asset_serial,problem_description,"
                "diagnosis,resolution,technician_id,technician_name,labour_charge,"
                "status,sync_status,created_at,updated_at) "
                "VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,'SYNCED',?,?)",
                (jc_id, jnum,
                 self.customer_ids[cust_i], cust[0], cust[1],
                 asset, serial, problem,
                 "Hardware fault identified" if status != "OPEN" else None,
                 "Replaced faulty component" if status == "COMPLETED" else None,
                 tech[0], tech[1], labour, status, created, now))

            # Service items
            svc_items = [
                ("Diagnostic fee",       500.0),
                ("Labour charge",        labour),
                ("Replacement part",     random.choice([800, 1200, 1500, 2000, 2500])),
            ]
            for desc, charge in svc_items[:random.randint(1, 3)]:
                self.cursor.execute(
                    "INSERT INTO job_card_service_items(id,job_card_id,description,"
                    "charge,quantity) VALUES(?,?,?,?,1)",
                    (uid(), jc_id, desc, charge))

            # Quotation for each job card
            q_id   = uid()
            q_num  = f"QT-{2026:04d}-{(i+1):04d}"
            subtot = float(labour) + 500.0
            tax_q  = round(subtot * 0.16, 2)
            grand  = round(subtot + tax_q, 2)
            q_stat = "ACCEPTED" if status == "COMPLETED" else "DRAFT"
            self.cursor.execute(
                "INSERT INTO quotations(id,quotation_number,job_card_id,job_card_number,"
                "customer_id,customer_name,customer_phone,subtotal,discount_amount,"
                "tax_amount,labour_total,grand_total,status,created_by_id,created_by_name,"
                "sync_status,created_at,updated_at) "
                "VALUES(?,?,?,?,?,?,?,?,0,?,?,?,?,?,?,'SYNCED',?,?)",
                (q_id, q_num, jc_id, jnum,
                 self.customer_ids[cust_i], cust[0], cust[1],
                 subtot, tax_q, float(labour), grand, q_stat,
                 tech[0], tech[1], created, now))

            # Quotation items (link to a random product as a part)
            if self.product_ids:
                pi  = random.randint(0, len(self.product_ids) - 1)
                pi_info = PRODUCTS[pi] if pi < len(PRODUCTS) else PRODUCTS[0]
                self.cursor.execute(
                    "INSERT INTO quotation_items(id,quotation_id,product_id,product_name,"
                    "product_sku,quantity,unit_price,buying_price,discount,tax_rate,"
                    "line_total) VALUES(?,?,?,?,?,1,?,?,0,16.0,?)",
                    (uid(), q_id, self.product_ids[pi], pi_info[0], pi_info[1],
                     pi_info[4], pi_info[3],
                     round(pi_info[4] * 1.16, 2)))

        print(f"  {len(assets)} job cards with quotations created.")


# ── CLI entry point ────────────────────────────────────────────────────────────

def main():
    parser = argparse.ArgumentParser(
        description="BizFlow POS — Database Seeder",
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog=__doc__
    )
    parser.add_argument(
        "--db",
        default=default_db_path(),
        help=f"Path to the SQLite database file (default: {default_db_path()})"
    )
    parser.add_argument(
        "--clear",
        action="store_true",
        help="Clear existing seed data before inserting (keeps admin user & settings)"
    )
    args = parser.parse_args()

    if not os.path.isfile(args.db):
        print(f"ERROR: Database file not found: {args.db}")
        print("  Start the application at least once to create the database, then run the seeder.")
        sys.exit(1)

    print(f"\nSeeding: {args.db}")
    if args.clear:
        confirm = input("--clear will DELETE all non-admin data. Type YES to continue: ")
        if confirm.strip().upper() != "YES":
            print("Aborted.")
            sys.exit(0)

    seeder = Seeder(db_path=args.db, clear=args.clear)
    seeder.run()

    print("\nSeed summary:")
    conn = sqlite3.connect(args.db)
    for table in ["categories", "suppliers", "users", "products",
                  "customers", "sales", "sale_items", "inventory_movements",
                  "purchase_orders", "expenses", "job_cards", "quotations"]:
        row = conn.execute(f"SELECT COUNT(*) FROM {table}").fetchone()
        print(f"  {table:<25} {row[0]:>6} rows")
    conn.close()
    print()


if __name__ == "__main__":
    main()
