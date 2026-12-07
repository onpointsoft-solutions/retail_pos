<?php
/**
 * BizFlow POS — Super-Admin Dashboard v3.1 (corrected)
 * Premium UI, POS Users management, eTIMS management.
 */
ini_set('display_errors', '0');
ini_set('log_errors', '1');
error_reporting(E_ALL);

$backendRoot = dirname(__DIR__, 2);
require_once $backendRoot . '/config/config.php';
require_once $backendRoot . '/config/database.php';

define('SA_USERNAME', getenv('SA_USERNAME') ?: 'superadmin');
define('SA_PASSWORD', getenv('SA_PASSWORD') ?: 'BizFlow@SuperAdmin2026');
define('SA_SESSION_H', 8);

header('X-Frame-Options: DENY');
header('X-Content-Type-Options: nosniff');
header('Referrer-Policy: same-origin');

session_name('bizflow_sa');
session_set_cookie_params([
    'lifetime' => SA_SESSION_H * 3600,
    'path'     => '/',
    'httponly' => true,
    'secure'   => !empty($_SERVER['HTTPS']) && $_SERVER['HTTPS'] !== 'off',
    'samesite' => 'Lax',
]);
session_start();
if (empty($_SESSION['csrf'])) $_SESSION['csrf'] = bin2hex(random_bytes(24));
$csrf = $_SESSION['csrf'];

/* ── Helpers ──────────────────────────────────────────────────────────────── */
function csrf_ok(): bool { return isset($_POST['_csrf']) && hash_equals($_SESSION['csrf'], (string)$_POST['_csrf']); }
function logged_in(): bool { return !empty($_SESSION['sa_ok']) && ($_SESSION['sa_exp'] ?? 0) > time(); }
function require_auth(): void { if (!logged_in()) { header('Location: ?page=login'); exit; } }
function db(): PDO { return Database::getConnection(); }
function q(string $sql, array $p = []): array { $s = db()->prepare($sql); $s->execute($p); return $s->fetchAll(PDO::FETCH_ASSOC); }
function q1(string $sql, array $p = []): ?array { $r = q($sql, $p); return $r[0] ?? null; }
function qv(string $sql, array $p = []): mixed { $s = db()->prepare($sql); $s->execute($p); return $s->fetchColumn(); }
/** Null-safe HTML escape. */
function e(mixed $v): string { return htmlspecialchars((string)($v ?? ''), ENT_QUOTES, 'UTF-8'); }
/** JSON safe for use inside a double-quoted HTML attribute (onclick="fn(<?= jattr($x) ?>)"). */
function jattr(mixed $v): string { return htmlspecialchars(json_encode($v, JSON_UNESCAPED_UNICODE), ENT_QUOTES, 'UTF-8'); }

function gen_key(): string {
    $a = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; $parts = [];
    for ($g = 0; $g < 4; $g++) { $p = ''; for ($i = 0; $i < 5; $i++) $p .= $a[random_int(0, strlen($a)-1)]; $parts[] = $p; }
    return 'BIZF-' . implode('-', $parts);
}
function flash(string $t, string $m, bool $sticky = false): void { $_SESSION['flash'] = ['t' => $t, 'm' => $m, 'sticky' => $sticky]; }
function pop_flash(): ?array { $f = $_SESSION['flash'] ?? null; unset($_SESSION['flash']); return $f; }

/** ACTIVE licenses past their expiry are effectively EXPIRED. */
function effStatus(array $lic): string {
    if ($lic['status'] === 'ACTIVE' && strtotime($lic['expires_at'] . ' UTC') < time()) return 'EXPIRED';
    return $lic['status'];
}

/* ── One-time setup (authenticated requests only) ─────────────────────────── */
if (logged_in()) {
    // eTIMS migration if tables don't exist yet
    (function () use ($backendRoot) {
        $etimsSql = $backendRoot . '/sql/etims.sql';
        if (!file_exists($etimsSql)) return;
        try {
            db()->query("SELECT 1 FROM etims_credentials LIMIT 1");
        } catch (PDOException $ex) {
            $sql = (string)file_get_contents($etimsSql);
            $sql = preg_replace('/^\s*--.*$/m', '', $sql);          // strip comment lines first
            foreach (array_filter(array_map('trim', explode(';', $sql))) as $stmt) {
                try { db()->exec($stmt); } catch (PDOException $ignored) {}
            }
        }
    })();

    // Seed license plans if table is empty
    (function () {
        try {
            if ((int)qv("SELECT COUNT(*) FROM license_plans") === 0) {
                $seed = db()->prepare(
                    'INSERT INTO license_plans
                     (code, name, description, monthly_price, annual_price, max_devices, features, display_order)
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                     ON DUPLICATE KEY UPDATE name = VALUES(name)'
                );
                $plans = [
                    ['STARTER','Starter','For a single growing shop', 2500, 25000, 1,
                     json_encode(['Complete POS and inventory','Professional receipts and reports','Product image sync','Email support']), 1],
                    ['BUSINESS','Business','For established shops and small chains', 5500, 55000, 5,
                     json_encode(['Everything in Starter','Up to 5 synchronized computers','M-Pesa Bridge transactions','Priority WhatsApp support']), 2],
                    ['ENTERPRISE','Enterprise','For multi-branch retail operations', 12000, 120000, 20,
                     json_encode(['Everything in Business','Up to 20 synchronized computers','Multi-branch deployment support','Priority onboarding and backups']), 3],
                ];
                foreach ($plans as $plan) $seed->execute($plan);
            }
        } catch (PDOException $ignored) {}
    })();
}

/* ── Icons ────────────────────────────────────────────────────────────────── */
function icon(string $name, string $cls = 'w-5 h-5'): string {
    static $p = null;
    if ($p === null) {
        $p = [
            'dashboard' => 'M3 12l2-2m0 0l7-7 7 7M5 10v10a1 1 0 001 1h3m10-11l2 2m-2-2v10a1 1 0 01-1 1h-3m-6 0a1 1 0 001-1v-4a1 1 0 011-1h2a1 1 0 011 1v4a1 1 0 001 1m-6 0h6',
            'license'   => 'M15 7a2 2 0 012 2m4 0a6 6 0 01-7.743 5.743L11 17H9v2H7v2H4a1 1 0 01-1-1v-2.586a1 1 0 01.293-.707l5.964-5.964A6 6 0 1121 9z',
            'plus'      => 'M12 9v3m0 0v3m0-3h3m-3 0H9m12 0a9 9 0 11-18 0 9 9 0 0118 0z',
            'plans'     => 'M9 5H7a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2V7a2 2 0 00-2-2h-2M9 5a2 2 0 002 2h2a2 2 0 002-2M9 5a2 2 0 012-2h2a2 2 0 012 2',
            'devices'   => 'M9.75 17L9 20l-1 1h8l-1-1-.75-3M3 13h18M5 17h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z',
            'trials'    => 'M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z',
            'health'    => 'M9 19v-6a2 2 0 00-2-2H5a2 2 0 00-2 2v6a2 2 0 002 2h2a2 2 0 002-2zm0 0V9a2 2 0 012-2h2a2 2 0 012 2v10m-6 0a2 2 0 002 2h2a2 2 0 002-2m0 0V5a2 2 0 012-2h2a2 2 0 012 2v14a2 2 0 01-2 2h-2a2 2 0 01-2-2z',
            'users'     => 'M17 20h5v-2a3 3 0 00-5.356-1.857M17 20H7m10 0v-2c0-.656-.126-1.283-.356-1.857M7 20H2v-2a3 3 0 015.356-1.857M7 20v-2c0-.656.126-1.283.356-1.857m0 0a5.002 5.002 0 019.288 0M15 7a3 3 0 11-6 0 3 3 0 016 0z',
            'etims'     => 'M9 12.75L11.25 15 15 9.75m-3-7.036A11.959 11.959 0 013.598 6 11.99 11.99 0 003 9.749c0 5.592 3.824 10.29 9 11.623 5.176-1.332 9-6.03 9-11.622 0-1.31-.21-2.571-.598-3.751h-.152c-3.196 0-6.1-1.248-8.25-3.285z',
            'key'       => 'M15 7a2 2 0 012 2m4 0a6 6 0 01-7.743 5.743L11 17H9v2H7v2H4a1 1 0 01-1-1v-2.586a1 1 0 01.293-.707l5.964-5.964A6 6 0 1121 9z',
            'check'     => 'M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z',
            'monitor'   => 'M9.75 17L9 20l-1 1h8l-1-1-.75-3M3 13h18M5 17h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z',
            'clock'     => 'M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z',
            'warning'   => 'M12 9v3.75m-9.303 3.376c-.866 1.5.217 3.374 1.948 3.374h14.71c1.73 0 2.813-1.874 1.948-3.374L13.949 4.75c-.866-1.5-3.032-1.5-3.898 0L2.697 16.126zM12 15.75h.007v.008H12v-.008z',
            'x-circle'  => 'M9.75 9.75l4.5 4.5m0-4.5l-4.5 4.5M12 21a9 9 0 100-18 9 9 0 000 18z',
            'ban'       => 'M18.364 18.364A9 9 0 105.636 5.636a9 9 0 0012.728 12.728zM5.636 5.636l12.728 12.728',
            'flask'     => 'M9.75 3.104v5.714a2.25 2.25 0 01-.659 1.591L5.106 14.4c-1.298 1.298-.378 3.5 1.453 3.5h10.882c1.831 0 2.751-2.202 1.453-3.5l-3.985-3.985a2.25 2.25 0 01-.659-1.591V3.104M9.75 3.104h4.5',
            'shield'    => 'M9 12.75L11.25 15 15 9.75m-3-7.036A11.959 11.959 0 013.598 6 11.99 11.99 0 003 9.749c0 5.592 3.824 10.29 9 11.623 5.176-1.332 9-6.03 9-11.622 0-1.31-.21-2.571-.598-3.751h-.152c-3.196 0-6.1-1.248-8.25-3.285z',
            'search'    => 'M21 21l-5.197-5.197m0 0A7.5 7.5 0 105.196 5.196a7.5 7.5 0 0010.607 10.607z',
            'logout'    => 'M15.75 9V5.25A2.25 2.25 0 0013.5 3h-6a2.25 2.25 0 00-2.25 2.25v13.5A2.25 2.25 0 007.5 21h6a2.25 2.25 0 002.25-2.25V15m3 0-3-3m0 0-3 3m3-3H9',
            'chevron-r' => 'M8.25 4.5l7.5 7.5-7.5 7.5',
            'edit'      => 'M16.862 4.487l1.687-1.688a1.875 1.875 0 112.652 2.652L10.582 16.07a4.5 4.5 0 01-1.897 1.13L6 18l.8-2.685a4.5 4.5 0 011.13-1.897l8.932-8.931zm0 0L19.5 7.125M18 14v4.75A2.25 2.25 0 0115.75 21H5.25A2.25 2.25 0 013 18.75V8.25A2.25 2.25 0 015.25 6H10',
            'trash'     => 'M14.74 9l-.346 9m-4.788 0L9.26 9m9.968-3.21c.342.052.682.107 1.022.166m-1.022-.165L18.16 19.673a2.25 2.25 0 01-2.244 2.077H8.084a2.25 2.25 0 01-2.244-2.077L4.772 5.79m14.456 0a48.108 48.108 0 00-3.478-.397m-12 .562c.34-.059.68-.114 1.022-.165m0 0a48.11 48.11 0 013.478-.397m7.5 0v-.916c0-1.18-.91-2.164-2.09-2.201a51.964 51.964 0 00-3.32 0c-1.18.037-2.09 1.022-2.09 2.201v.916m7.5 0a48.667 48.667 0 00-7.5 0',
            'lock'      => 'M16.5 10.5V6.75a4.5 4.5 0 10-9 0v3.75m-.75 11.25h10.5a2.25 2.25 0 002.25-2.25v-6.75a2.25 2.25 0 00-2.25-2.25H6.75a2.25 2.25 0 00-2.25 2.25v6.75a2.25 2.25 0 002.25 2.25z',
            'unlock'    => 'M13.5 10.5V6.75a4.5 4.5 0 119 0v3.75M3.75 21.75h10.5a2.25 2.25 0 002.25-2.25v-6.75a2.25 2.25 0 00-2.25-2.25H3.75a2.25 2.25 0 00-2.25 2.25v6.75a2.25 2.25 0 002.25 2.25z',
            'refresh'   => 'M16.023 9.348h4.992v-.001M2.985 19.644v-4.992m0 0h4.992m-4.993 0l3.181 3.183a8.25 8.25 0 0013.803-3.7M4.031 9.865a8.25 8.25 0 0113.803-3.7l3.181 3.182m0-4.991v4.99',
            'sun'       => 'M12 3v2.25m6.364.386-1.591 1.591M21 12h-2.25m-.386 6.364-1.591-1.591M12 18.75V21m-6.364-.386 1.591-1.591M3 12h2.25m.386-6.364 1.591 1.591M15 12a3 3 0 11-6 0 3 3 0 016 0z',
            'moon'      => 'M21.752 15.002A9.72 9.72 0 0118 15.75c-5.385 0-9.75-4.365-9.75-9.75 0-1.33.266-2.597.748-3.752A9.753 9.753 0 003 11.25C3 16.635 7.365 21 12.75 21a9.753 9.753 0 009.002-5.998z',
        ];
        // nav aliases (page slugs that differ from icon names)
        $p['licenses'] = $p['license'];
        $p['issue']    = $p['plus'];
    }
    $d = $p[$name] ?? $p['dashboard'];
    return "<svg class=\"{$cls}\" fill=\"none\" stroke=\"currentColor\" viewBox=\"0 0 24 24\"><path stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"1.75\" d=\"{$d}\"/></svg>";
}

/* ── Badge helpers ────────────────────────────────────────────────────────── */
function badge(string $s): string {
    $m = [
        'ACTIVE'    => 'badge-green',
        'REVOKED'   => 'badge-red',
        'EXPIRED'   => 'badge-amber',
        'TRIAL'     => 'badge-blue',
        'SUBMITTED' => 'badge-green',
        'PENDING'   => 'badge-amber',
        'FAILED'    => 'badge-red',
        'EXEMPT'    => 'badge-slate',
    ];
    $c = $m[$s] ?? 'badge-slate';
    return "<span class='badge {$c}'>" . e($s) . "</span>";
}
function pbadge(string $c): string {
    $m = ['STARTER' => 'badge-slate', 'BUSINESS' => 'badge-blue', 'ENTERPRISE' => 'badge-violet'];
    return "<span class='badge " . ($m[$c] ?? 'badge-slate') . "'>" . e($c) . "</span>";
}
function rbadge(string $r): string {
    return match ($r) {
        'ADMIN'   => "<span class='badge badge-violet'>ADMIN</span>",
        'MANAGER' => "<span class='badge badge-amber'>MANAGER</span>",
        default   => "<span class='badge badge-blue'>CASHIER</span>",
    };
}
function daysLeft(string $exp): string {
    $d = (int)ceil((strtotime($exp . ' UTC') - time()) / 86400);
    if ($d < 0)   return "<span class='text-red-500 dark:text-red-400 font-semibold text-xs'>Expired</span>";
    if ($d <= 7)  return "<span class='text-amber-600 dark:text-amber-400 font-semibold text-xs'>{$d}d left</span>";
    if ($d <= 30) return "<span class='text-yellow-600 dark:text-yellow-400 text-xs'>{$d}d left</span>";
    return "<span class='text-emerald-600 dark:text-emerald-400 text-xs'>{$d}d left</span>";
}
function statCard(string $ico, string $lbl, string|int $val, string $tint = 'blue', string $sub = ''): string {
    $tints = [
        'blue'    => 'from-blue-500/20 to-blue-600/10 text-blue-600 dark:text-blue-400',
        'emerald' => 'from-emerald-500/20 to-emerald-600/10 text-emerald-600 dark:text-emerald-400',
        'violet'  => 'from-violet-500/20 to-violet-600/10 text-violet-600 dark:text-violet-400',
        'amber'   => 'from-amber-500/20 to-amber-600/10 text-amber-600 dark:text-amber-400',
        'red'     => 'from-red-500/20 to-red-600/10 text-red-600 dark:text-red-400',
        'slate'   => 'from-slate-400/20 to-slate-500/10 text-slate-600 dark:text-slate-300',
    ];
    $t = $tints[$tint] ?? $tints['blue'];
    $v = is_numeric($val) ? number_format((float)$val) : e($val);
    $s = $sub ? "<div class='text-xs text-slate-400 dark:text-slate-500 mt-0.5'>" . e($sub) . "</div>" : '';
    return "
    <div class='stat-card group'>
        <div class='stat-icon bg-gradient-to-br {$t}'>" . icon($ico, 'w-5 h-5') . "</div>
        <div>
            <div class='stat-value'>{$v}</div>
            <div class='stat-label'>" . e($lbl) . "</div>
            {$s}
        </div>
    </div>";
}

/* ── POST handlers ────────────────────────────────────────────────────────── */
$act = (string)($_POST['action'] ?? '');

if ($act === 'login' && !logged_in()) {
    if (($_SESSION['login_lock'] ?? 0) > time()) {
        flash('e', 'Too many failed attempts. Try again in a few minutes.');
    } elseif (hash_equals(SA_USERNAME, trim((string)($_POST['username'] ?? '')))
           && hash_equals(SA_PASSWORD, (string)($_POST['password'] ?? ''))) {
        session_regenerate_id(true);
        $_SESSION['sa_ok']  = true;
        $_SESSION['sa_exp'] = time() + SA_SESSION_H * 3600;
        unset($_SESSION['login_fail'], $_SESSION['login_lock']);
        flash('s', 'Welcome back, ' . e(SA_USERNAME) . '.');
        header('Location: ?page=dashboard'); exit;
    } else {
        $_SESSION['login_fail'] = ($_SESSION['login_fail'] ?? 0) + 1;
        if ($_SESSION['login_fail'] >= 5) { $_SESSION['login_lock'] = time() + 300; $_SESSION['login_fail'] = 0; }
        flash('e', 'Invalid credentials. Please try again.');
    }
}
if ($act === 'logout') { session_destroy(); header('Location: ?page=login'); exit; }

$csrfFail = logged_in() && $act !== '' && $act !== 'login' && !csrf_ok();
if ($csrfFail) flash('e', 'Security token invalid or expired. Please retry.');

if (logged_in() && !$csrfFail) {
    /* ── License actions ──────────────────────────────────────────────────── */
    if ($act === 'issue_license') {
        $cn = trim($_POST['customer_name'] ?? '');
        $ce = trim($_POST['customer_email'] ?? '');
        $cp = trim($_POST['customer_phone'] ?? '');
        $pc = strtoupper(trim($_POST['plan_code'] ?? ''));
        // custom duration (if filled) wins over the radio buttons
        $days = (int)($_POST['custom_duration_days'] ?? 0);
        if ($days < 1) $days = (int)($_POST['duration_days'] ?? 365);
        $days = min(3650, max(1, $days));
        if ($cn && $pc) {
            $plan = q1('SELECT * FROM license_plans WHERE code=? AND active=1', [$pc]);
            if ($plan) {
                $raw  = gen_key(); $hash = hash('sha256', $raw); $pfx = substr($raw, 0, 9);
                $id   = bin2hex(random_bytes(18));
                $now  = gmdate('Y-m-d H:i:s');
                $exp  = gmdate('Y-m-d H:i:s', time() + $days * 86400);
                try {
                    db()->prepare('INSERT INTO licenses (id,license_key_hash,key_prefix,plan_code,customer_name,customer_email,customer_phone,status,max_devices,issued_at,expires_at,created_by) VALUES (?,?,?,?,?,?,?,\'ACTIVE\',?,?,?,\'superadmin\')')
                        ->execute([$id,$hash,$pfx,$pc,$cn,$ce?:null,$cp?:null,$plan['max_devices'],$now,$exp]);
                    flash('s', "License issued ({$days} days). Key: <strong class='font-mono' data-copy>{$raw}</strong> — copy now, shown once only.", true);
                } catch (Exception $ex) { flash('e', 'DB error: ' . e($ex->getMessage())); }
            } else { flash('e', 'Plan not found or inactive.'); }
        } else { flash('e', 'Customer name and plan are required.'); }
    }
    if ($act === 'revoke_license') {
        $id = trim($_POST['license_id'] ?? '');
        if ($id) { db()->prepare("UPDATE licenses SET status='REVOKED' WHERE id=?")->execute([$id]); flash('w', 'License revoked.'); }
    }
    if ($act === 'activate_license') {
        $id = trim($_POST['license_id'] ?? '');
        if ($id) { db()->prepare("UPDATE licenses SET status='ACTIVE' WHERE id=?")->execute([$id]); flash('s', 'License re-activated.'); }
    }
    if ($act === 'renew_license') {
        $id = trim($_POST['license_id'] ?? '');
        $d  = min(3650, max(1, (int)($_POST['extend_days'] ?? 365)));
        if ($id) {
            db()->prepare("UPDATE licenses SET expires_at=DATE_ADD(GREATEST(expires_at,UTC_TIMESTAMP()),INTERVAL ? DAY),status='ACTIVE' WHERE id=?")->execute([$d,$id]);
            flash('s', "Renewed by {$d} days.");
        }
    }
    if ($act === 'revoke_device') {
        $id = trim($_POST['activation_id'] ?? '');
        if ($id) { db()->prepare("UPDATE license_activations SET revoked_at=UTC_TIMESTAMP() WHERE id=?")->execute([$id]); flash('w', 'Device revoked.'); }
    }
    /* ── POS User actions ─────────────────────────────────────────────────── */
    if ($act === 'create_user') {
        $uname  = trim($_POST['username'] ?? '');
        $pwd    = (string)($_POST['password'] ?? '');
        $role   = strtoupper(trim($_POST['role'] ?? 'CASHIER'));
        $fname  = trim($_POST['full_name'] ?? '');
        $bid    = trim($_POST['business_id'] ?? '');
        $active = isset($_POST['active']) ? 1 : 0;
        if ($uname && strlen($pwd) >= 8 && in_array($role, ['ADMIN','CASHIER','MANAGER'], true)) {
            $hash = password_hash($pwd, PASSWORD_BCRYPT, ['cost' => 12]);
            try {
                db()->prepare("INSERT INTO users (id,username,password_hash,role,full_name,active,business_id,sync_status,created_at,updated_at) VALUES (UUID(),?,?,?,?,?,?,'PENDING',NOW(),NOW())")
                    ->execute([$uname,$hash,$role,$fname?:null,$active,$bid?:null]);
                flash('s', "User <strong>" . e($uname) . "</strong> created.");
            } catch (Exception $ex) { flash('e', 'Could not create user: ' . e($ex->getMessage())); }
        } else { flash('e', 'Username required, password ≥ 8 chars, valid role required.'); }
    }
    if ($act === 'update_user') {
        $uid    = trim($_POST['user_id'] ?? '');
        $fname  = trim($_POST['full_name'] ?? '');
        $role   = strtoupper(trim($_POST['role'] ?? ''));
        $bid    = trim($_POST['business_id'] ?? '');
        $active = isset($_POST['active']) ? 1 : 0;
        if ($uid && in_array($role, ['ADMIN','CASHIER','MANAGER'], true)) {
            db()->prepare("UPDATE users SET full_name=?,role=?,active=?,business_id=?,sync_status='PENDING',updated_at=NOW() WHERE id=?")
                ->execute([$fname?:null,$role,$active,$bid?:null,$uid]);
            flash('s', 'User updated.');
        } else { flash('e', 'Valid user and role required.'); }
    }
    if ($act === 'reset_password') {
        $uid = trim($_POST['user_id'] ?? '');
        $pwd = (string)($_POST['new_password'] ?? '');
        if ($uid && strlen($pwd) >= 8) {
            $hash = password_hash($pwd, PASSWORD_BCRYPT, ['cost' => 12]);
            db()->prepare("UPDATE users SET password_hash=?,failed_login_attempts=0,lockout_until=NULL,sync_status='PENDING',updated_at=NOW() WHERE id=?")->execute([$hash,$uid]);
            flash('s', 'Password reset.');
        } else { flash('e', 'Password must be at least 8 characters.'); }
    }
    if ($act === 'toggle_user') {
        $uid = trim($_POST['user_id'] ?? '');
        if ($uid) {
            db()->prepare("UPDATE users SET active=1-active,sync_status='PENDING',updated_at=NOW() WHERE id=?")->execute([$uid]);
            flash('s', 'User status toggled.');
        }
    }
    if ($act === 'unlock_user') {
        $uid = trim($_POST['user_id'] ?? '');
        if ($uid) {
            db()->prepare("UPDATE users SET failed_login_attempts=0,lockout_until=NULL,sync_status='PENDING',updated_at=NOW() WHERE id=?")->execute([$uid]);
            flash('s', 'User account unlocked.');
        }
    }
    if ($act === 'delete_user') {
        $uid = trim($_POST['user_id'] ?? '');
        if ($uid) {
            db()->prepare("UPDATE users SET deleted_at=NOW(),active=0,sync_status='DELETED',updated_at=NOW() WHERE id=?")->execute([$uid]);
            flash('w', 'User deleted.');
        }
    }
    /* ── eTIMS credential actions ─────────────────────────────────────────── */
    if ($act === 'save_etims_creds') {
        $bid = trim($_POST['business_id'] ?? '');
        $tin = strtoupper(trim($_POST['tin_no'] ?? ''));
        $bhf = trim($_POST['bhf_id'] ?? '00') ?: '00';
        $srl = trim($_POST['osdc_dvc_srl_no'] ?? '');
        $env = in_array($_POST['environment'] ?? '', ['production','sandbox'], true) ? $_POST['environment'] : 'sandbox';
        if ($bid && $tin) {
            if (!$srl) $srl = 'BIZF-' . strtoupper(substr(md5($bid . $bhf), 0, 10));
            try {
                db()->prepare("INSERT INTO etims_credentials (business_id,tin_no,bhf_id,osdc_dvc_srl_no,environment,initialized) VALUES (?,?,?,?,?,0) ON DUPLICATE KEY UPDATE tin_no=VALUES(tin_no),bhf_id=VALUES(bhf_id),osdc_dvc_srl_no=VALUES(osdc_dvc_srl_no),environment=VALUES(environment),updated_at=UTC_TIMESTAMP()")
                    ->execute([$bid,$tin,$bhf,$srl,$env]);
                flash('s', 'eTIMS credentials saved. Click "Init" to register the device with KRA.');
            } catch (Exception $ex) { flash('e', 'Error: ' . e($ex->getMessage())); }
        } else { flash('e', 'Business and KRA PIN are required.'); }
    }
    if ($act === 'init_etims_device') {
        $bid = trim($_POST['business_id'] ?? '');
        if ($bid) {
            require_once $backendRoot . '/services/EtimsService.php';
            try {
                $etims = new EtimsService(db(), $bid);
                $res   = $etims->initDevice();
                flash('s', 'Device initialized with KRA. Device: <strong>' . e($res['dvcSrlNo'] ?? '') . '</strong>');
            } catch (Throwable $ex) { flash('e', 'KRA init failed: ' . e($ex->getMessage())); }
        }
    }
    if ($act === 'sync_etims_codes') {
        $bid = trim($_POST['business_id'] ?? '');
        if ($bid) {
            require_once $backendRoot . '/services/EtimsService.php';
            try {
                (new EtimsService(db(), $bid))->syncCodeList();
                flash('s', 'KRA code lists synced.');
            } catch (Throwable $ex) { flash('e', 'Code sync failed: ' . e($ex->getMessage())); }
        }
    }
    if ($act === 'retry_etims') {
        $bid = trim($_POST['business_id'] ?? '');
        if ($bid) {
            require_once $backendRoot . '/services/EtimsService.php';
            try {
                $n = (int)(new EtimsService(db(), $bid))->retryPending();
                flash('s', "Resubmitted {$n} pending invoice(s).");
            } catch (Throwable $ex) { flash('e', 'Retry failed: ' . e($ex->getMessage())); }
        }
    }
    /* ── Plan management actions ──────────────────────────────────────────── */
    if ($act === 'save_plan') {
        $code  = strtoupper(trim($_POST['code'] ?? ''));
        $name  = trim($_POST['name'] ?? '');
        $desc  = trim($_POST['description'] ?? '');
        $mp    = max(0, (float)($_POST['monthly_price'] ?? 0));
        $ap    = max(0, (float)($_POST['annual_price'] ?? 0));
        $md    = max(1, (int)($_POST['max_devices'] ?? 1));
        $order = (int)($_POST['display_order'] ?? 0);
        $feats = array_values(array_filter(array_map('trim', explode("\n", (string)($_POST['features'] ?? '')))));
        $featsJson = json_encode($feats);
        if ($code && $name) {
            try {
                db()->prepare("INSERT INTO license_plans (code,name,description,monthly_price,annual_price,max_devices,features,display_order,active) VALUES (?,?,?,?,?,?,?,?,1)
                    ON DUPLICATE KEY UPDATE name=VALUES(name),description=VALUES(description),monthly_price=VALUES(monthly_price),annual_price=VALUES(annual_price),max_devices=VALUES(max_devices),features=VALUES(features),display_order=VALUES(display_order)")
                    ->execute([$code,$name,$desc,$mp,$ap,$md,$featsJson,$order]);
                flash('s', "Plan <strong>" . e($code) . "</strong> saved.");
            } catch (Exception $ex) { flash('e', 'Error saving plan: ' . e($ex->getMessage())); }
        } else { flash('e', 'Plan code and name are required.'); }
    }
    if ($act === 'toggle_plan') {
        $code = trim($_POST['plan_code'] ?? '');
        if ($code) {
            db()->prepare("UPDATE license_plans SET active=1-active WHERE code=?")->execute([$code]);
            flash('s', 'Plan status toggled.');
        }
    }
}

/* Post/Redirect/Get — stops refresh or the dashboard auto-reload from re-submitting actions */
if ($act !== '' && $act !== 'logout') {
    if (!logged_in() && $act !== 'login') flash('e', 'Session expired. Please sign in again.');
    header('Location: ' . (logged_in() ? ($_SERVER['REQUEST_URI'] ?? '?page=dashboard') : '?page=login'));
    exit;
}

/* ── Routing ──────────────────────────────────────────────────────────────── */
$page = (string)($_GET['page'] ?? 'dashboard');
if (!logged_in() && $page !== 'login') $page = 'login';
if (logged_in() && $page === 'login') $page = 'dashboard';

$titles = ['dashboard'=>'Dashboard','licenses'=>'Licenses','issue'=>'Issue License',
           'plans'=>'Plans & Pricing','devices'=>'Active Devices','trials'=>'Trial Accounts',
           'health'=>'System Health','users'=>'POS Users','etims'=>'eTIMS / KRA'];

$flash = pop_flash();
?>
<!DOCTYPE html>
<html lang="en" class="h-full">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="color-scheme" content="light dark">
<title>BizFlow · Super Admin</title>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700;800;900&family=JetBrains+Mono:wght@400;500&display=swap" rel="stylesheet">
<script src="https://cdn.tailwindcss.com"></script>
<script>
tailwind.config = {
  darkMode: 'class',
  theme: { extend: {
    fontFamily: { sans: ['Inter','system-ui','sans-serif'], mono: ['JetBrains Mono','monospace'] },
    colors: { navy: { 900:'#0b1120', 800:'#111827', 700:'#1f2937' } },
  }},
};
</script>
<script>
if (localStorage.getItem('bf_theme') === 'dark' || (!localStorage.getItem('bf_theme') && matchMedia('(prefers-color-scheme: dark)').matches))
  document.documentElement.classList.add('dark');
</script>
<style>
:root {
  --accent:#2563eb; --accent-h:#1d4ed8; --accent-glow:rgba(37,99,235,.35);
  --surface-1:#ffffff; --surface-2:#f8fafc; --surface-3:#f1f5f9;
  --border:#e2e8f0; --text:#1e293b; --text-2:#64748b; --text-3:#94a3b8;
}
.dark {
  --surface-1:#111827; --surface-2:#0f172a; --surface-3:#1e293b;
  --border:#1f2937; --text:#e2e8f0; --text-2:#94a3b8; --text-3:#64748b;
}
* { -webkit-font-smoothing:antialiased; }
body { font-family:'Inter',system-ui,sans-serif; background:var(--surface-2); color:var(--text); transition:background .2s,color .2s; }
.dark body { background:#0b1120; }
::selection { background:#bfdbfe; }
.dark ::selection { background:rgba(37,99,235,.3); }

/* ── Cards ─────────────────────────────────────────────────────────────── */
.card { background:var(--surface-1); border:1px solid var(--border); border-radius:1rem;
  box-shadow:0 1px 3px rgba(15,23,42,.04),0 4px 16px rgba(15,23,42,.03); padding:1.5rem; }
.stat-card { display:flex; align-items:center; gap:1rem; padding:1.25rem 1.5rem;
  background:var(--surface-1); border:1px solid var(--border); border-radius:1rem;
  box-shadow:0 1px 3px rgba(15,23,42,.04),0 4px 16px rgba(15,23,42,.03);
  transition:transform .2s,box-shadow .2s;
  animation:cardIn .4s ease-out both; }
.stat-card:hover { transform:translateY(-2px); box-shadow:0 4px 12px rgba(15,23,42,.08),0 12px 28px rgba(15,23,42,.05); }
.stat-icon { width:3rem; height:3rem; border-radius:.875rem; display:flex; align-items:center; justify-content:center; flex-shrink:0; }
.stat-value { font-size:1.875rem; font-weight:800; color:var(--text); line-height:1; font-variant-numeric:tabular-nums; }
.stat-label { font-size:.75rem; color:var(--text-2); margin-top:.25rem; }
@keyframes cardIn { from{opacity:0;transform:translateY(8px)} to{opacity:1;transform:translateY(0)} }

/* ── Sidebar ───────────────────────────────────────────────────────────── */
.sidebar { background:linear-gradient(180deg,#0d1424 0%,#0f172a 100%);
  border-right:1px solid rgba(59,130,246,.12); }
.sidebar-brand { display:flex; align-items:center; gap:.75rem; padding:1.25rem 1.25rem; border-bottom:1px solid rgba(255,255,255,.06); }
.sidebar-brand-icon { width:2.5rem; height:2.5rem; background:var(--accent); border-radius:.75rem;
  display:flex; align-items:center; justify-content:center;
  box-shadow:0 4px 14px var(--accent-glow); position:relative; }
.sidebar-brand-icon::after { content:''; position:absolute; inset:-4px; border-radius:.9rem;
  background:var(--accent); filter:blur(10px); opacity:.25; z-index:-1; }
.nav-group { font-size:10px; font-weight:700; letter-spacing:.08em; text-transform:uppercase;
  color:#475569; padding:1.25rem 1.25rem .25rem; }
.sl { display:flex; align-items:center; gap:.7rem; padding:.6rem .9rem; margin:0 .5rem;
  border-radius:.65rem; font-size:.84rem; font-weight:500; color:#94a3b8;
  transition:all .15s ease; cursor:pointer; }
.sl:hover { background:rgba(255,255,255,.05); color:#fff; transform:translateX(2px); }
.sl.on { background:linear-gradient(90deg,rgba(59,130,246,.18),rgba(59,130,246,.04));
  color:#fff; box-shadow:inset 3px 0 0 #3b82f6; }

/* ── Topbar (glass) ─────────────────────────────────────────────────────── */
.topbar { background:rgba(255,255,255,.72); backdrop-filter:blur(16px) saturate(180%);
  -webkit-backdrop-filter:blur(16px) saturate(180%); border-bottom:1px solid var(--border); position:sticky; top:0; z-index:10; }
.dark .topbar { background:rgba(15,23,42,.80); }

/* ── Forms ──────────────────────────────────────────────────────────────── */
.fi { width:100%; border:1px solid var(--border); border-radius:.6rem; padding:.6rem .85rem;
  font-size:.85rem; background:var(--surface-1); color:var(--text); transition:all .15s; }
.fi:focus { outline:none; box-shadow:0 0 0 3px rgba(37,99,235,.18); border-color:var(--accent);
  background:rgba(37,99,235,.02); }
.fi[readonly] { opacity:.65; cursor:not-allowed; }
.fl { display:block; font-size:.7rem; font-weight:600; color:var(--text-2); margin-bottom:.3rem;
  text-transform:uppercase; letter-spacing:.03em; }
.bp { background:var(--accent); color:#fff; padding:.6rem 1.2rem; border-radius:.6rem;
  font-size:.83rem; font-weight:600; display:inline-flex; align-items:center; gap:.4rem;
  transition:all .15s; border:none; cursor:pointer; }
.bp:hover { background:var(--accent-h); transform:translateY(-1px); box-shadow:0 4px 12px var(--accent-glow); }
.bs { background:var(--surface-3); color:var(--text-2); padding:.45rem .9rem; border-radius:.55rem;
  font-size:.76rem; font-weight:500; border:1px solid var(--border); cursor:pointer; transition:all .15s;
  display:inline-flex; align-items:center; gap:.3rem; }
.bs:hover { background:var(--border); }
.bd { background:rgba(239,68,68,.08); color:#dc2626; padding:.4rem .75rem; border-radius:.55rem;
  font-size:.74rem; font-weight:600; border:1px solid rgba(239,68,68,.15); cursor:pointer; transition:all .15s;
  display:inline-flex; align-items:center; gap:.3rem; }
.bd:hover { background:rgba(239,68,68,.15); }
.bg2 { background:rgba(16,185,129,.08); color:#059669; padding:.4rem .75rem; border-radius:.55rem;
  font-size:.74rem; font-weight:600; border:1px solid rgba(16,185,129,.15); cursor:pointer; transition:all .15s;
  display:inline-flex; align-items:center; gap:.3rem; }
.bg2:hover { background:rgba(16,185,129,.15); }
.dark .bd { background:rgba(239,68,68,.1); color:#f87171; }
.dark .bg2 { background:rgba(16,185,129,.1); color:#34d399; }

/* ── Tables ────────────────────────────────────────────────────────────── */
.table-wrap { background:var(--surface-1); border:1px solid var(--border); border-radius:1rem;
  overflow-x:auto; box-shadow:0 1px 4px rgba(0,0,0,.04); }
table { width:100%; border-collapse:collapse; }
table thead th { padding:.7rem 1rem; font-size:.68rem; font-weight:700; color:var(--text-3);
  text-transform:uppercase; letter-spacing:.04em; text-align:left;
  background:var(--surface-2); position:sticky; top:0; }
table tbody td { padding:.7rem 1rem; font-size:.84rem; color:var(--text); border-top:1px solid var(--border); }
table tbody tr { transition:background .1s; }
table tbody tr:hover td { background:rgba(59,130,246,.03); }

/* ── Badges ────────────────────────────────────────────────────────────── */
.badge { display:inline-flex; align-items:center; padding:.15rem .6rem; border-radius:9999px;
  font-size:11px; font-weight:600; letter-spacing:.02em; }
.badge-green  { background:rgba(16,185,129,.1); color:#059669; border:1px solid rgba(16,185,129,.2); }
.badge-red    { background:rgba(239,68,68,.1); color:#dc2626; border:1px solid rgba(239,68,68,.2); }
.badge-amber  { background:rgba(245,158,11,.1); color:#d97706; border:1px solid rgba(245,158,11,.2); }
.badge-blue   { background:rgba(59,130,246,.1); color:#2563eb; border:1px solid rgba(59,130,246,.2); }
.badge-violet { background:rgba(124,58,237,.1); color:#7c3aed; border:1px solid rgba(124,58,237,.2); }
.badge-slate  { background:var(--surface-3); color:var(--text-2); border:1px solid var(--border); }
.dark .badge-green { color:#34d399; }
.dark .badge-red { color:#f87171; }
.dark .badge-amber { color:#fbbf24; }
.dark .badge-blue { color:#60a5fa; }
.dark .badge-violet { color:#a78bfa; }

/* ── Toast system ──────────────────────────────────────────────────────── */
#toast-container { position:fixed; bottom:1.5rem; right:1.5rem; z-index:9999; display:flex; flex-direction:column; gap:.5rem; }
.toast { display:flex; align-items:flex-start; gap:.6rem; padding:.9rem 1.1rem; border-radius:.8rem;
  font-size:.85rem; font-weight:500; max-width:460px; box-shadow:0 8px 32px rgba(0,0,0,.12);
  animation:toastIn .3s ease-out; border-left:4px solid; word-break:break-word; }
.toast-success { background:#fff; color:#064e3b; border-color:#10b981; }
.toast-warning { background:#fff; color:#78350f; border-color:#f59e0b; }
.toast-error   { background:#fff; color:#991b1b; border-color:#ef4444; }
.toast-info    { background:#fff; color:#1e293b; border-color:#3b82f6; }
.dark .toast-success { background:#111827; color:#6ee7b7; }
.dark .toast-warning { background:#111827; color:#fcd34d; }
.dark .toast-error   { background:#111827; color:#fca5a5; }
.dark .toast-info    { background:#111827; color:#93c5fd; }
@keyframes toastIn { from{opacity:0;transform:translateX(120%)} to{opacity:1;transform:translateX(0)} }
.toast.fade-out { opacity:0; transform:translateX(120%); transition:all .3s; }

/* ── Modal (<dialog>) ──────────────────────────────────────────────────── */
/* display:flex must only apply while open, otherwise the dialog is always visible */
dialog.modal-backdrop { border:0; padding:0; margin:0; max-width:none; max-height:none;
  width:100%; height:100%; background:rgba(0,0,0,.5); backdrop-filter:blur(4px);
  position:fixed; inset:0; z-index:1000; color:inherit; }
dialog.modal-backdrop[open] { display:flex; align-items:center; justify-content:center; }
dialog.modal-backdrop::backdrop { background:transparent; }
.modal-box { background:var(--surface-1); border:1px solid var(--border); border-radius:1rem;
  box-shadow:0 24px 64px rgba(0,0,0,.2); max-width:520px; width:90%; padding:2rem; max-height:90vh; overflow-y:auto; }

/* ── Login ─────────────────────────────────────────────────────────────── */
.login-bg { background:linear-gradient(135deg,#0d1424,#0f172a 40%,#1a2340 80%,#0c1f3a);
  position:relative; overflow:hidden; }
.login-bg::before { content:''; position:absolute; inset:0;
  background:radial-gradient(ellipse 60% 40% at 50% 40%,rgba(37,99,235,.18),transparent 70%); }
.login-bg::after { content:''; position:absolute; top:-30%; left:-20%; width:140%; height:160%;
  background:radial-gradient(circle at 70% 30%,rgba(124,58,237,.08),transparent 40%),
             radial-gradient(circle at 20% 70%,rgba(14,165,233,.06),transparent 40%);
  animation:meshShift 12s ease-in-out infinite alternate; pointer-events:none; }
@keyframes meshShift { from{transform:scale(1) rotate(0deg)} to{transform:scale(1.1) rotate(3deg)} }
.login-card { background:var(--surface-1); border-radius:1.5rem;
  box-shadow:0 24px 64px rgba(0,0,0,.4); border:1px solid var(--border); }
.dark .login-card { background:#111827; box-shadow:0 24px 64px rgba(0,0,0,.6); }
.login-icon { width:3.5rem; height:3.5rem; background:var(--accent); border-radius:1rem;
  display:flex; align-items:center; justify-content:center;
  box-shadow:0 0 0 4px rgba(37,99,235,.2),0 8px 24px var(--accent-glow);
  animation:float 4s ease-in-out infinite; }
@keyframes float { 0%,100%{transform:translateY(0)} 50%{transform:translateY(-6px)} }
.login-input { width:100%; border:1px solid var(--border); border-radius:.7rem; padding:.75rem 1rem;
  font-size:.95rem; background:var(--surface-2); color:var(--text); transition:all .15s; }
.login-input:focus { outline:none; border-color:var(--accent); box-shadow:0 0 0 4px rgba(37,99,235,.12);
  background:var(--surface-1); }
.login-btn { width:100%; padding:.85rem; border-radius:.7rem; font-size:1rem; font-weight:600;
  background:linear-gradient(135deg,var(--accent),#7c3aed); color:#fff; border:none; cursor:pointer;
  transition:all .2s; position:relative; overflow:hidden; }
.login-btn:hover { transform:translateY(-1px); box-shadow:0 8px 24px var(--accent-glow); }
.login-btn::after { content:''; position:absolute; top:0; left:-100%; width:100%; height:100%;
  background:linear-gradient(90deg,transparent,rgba(255,255,255,.2),transparent);
  transition:left .5s; }
.login-btn:hover::after { left:100%; }

/* ── Empty states ──────────────────────────────────────────────────────── */
.empty-state { text-align:center; padding:3.5rem 1rem; color:var(--text-3); }
.empty-state svg { opacity:.4; }

/* ── Scrollbar ─────────────────────────────────────────────────────────── */
::-webkit-scrollbar { width:8px; height:8px; }
::-webkit-scrollbar-track { background:transparent; }
::-webkit-scrollbar-thumb { background:var(--border); border-radius:4px; }
::-webkit-scrollbar-thumb:hover { background:var(--text-3); }
</style>
</head>
<body class="h-full">
<div id="toast-container"></div>

<?php if ($page === 'login'): ?>
<div class="login-bg min-h-screen flex items-center justify-center px-4 relative">
  <div class="login-card w-full max-w-md p-8 relative z-10">
    <div class="text-center mb-8">
      <div class="login-icon inline-flex items-center justify-center mb-4"><?= icon('shield','w-7 h-7 text-white') ?></div>
      <h1 class="text-2xl font-extrabold text-slate-800 dark:text-white tracking-tight">BizFlow POS</h1>
      <p class="text-slate-500 dark:text-slate-400 text-sm mt-1">Super Administrator Portal</p>
    </div>
    <?php if ($flash): ?>
    <div class="mb-4 px-4 py-3 rounded-xl <?= $flash['t']==='s' ? 'bg-emerald-50 text-emerald-700 border-emerald-200 dark:bg-emerald-500/10 dark:text-emerald-300 dark:border-emerald-500/20' : 'bg-red-50 text-red-700 border-red-200 dark:bg-red-500/10 dark:text-red-300 dark:border-red-500/20' ?> text-sm border">
      <?= icon($flash['t']==='s' ? 'check' : 'x-circle', 'w-4 h-4 inline mr-1') ?><?= $flash['m'] ?>
    </div>
    <?php endif; ?>
    <form method="post" class="space-y-4">
      <input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
      <input type="hidden" name="action" value="login">
      <div><label class="fl">Username</label>
        <input name="username" type="text" class="login-input" placeholder="superadmin" autocomplete="username" required autofocus></div>
      <div><label class="fl">Password</label>
        <input name="password" type="password" class="login-input" placeholder="••••••••" autocomplete="current-password" required></div>
      <button type="submit" class="login-btn">Sign In <?= icon('chevron-r','w-4 h-4 inline') ?></button>
    </form>
    <p class="text-center text-xs text-slate-400 dark:text-slate-600 mt-6 font-mono">BizFlow POS Admin · <?= e(APP_VERSION) ?></p>
  </div>
</div>

<?php else:
require_auth();
$nav = [
    'dashboard' => 'Dashboard',
    'licenses'  => 'Licenses',
    'issue'     => 'Issue License',
    'plans'     => 'Plans & Pricing',
    'devices'   => 'Active Devices',
    'trials'    => 'Trial Accounts',
];
$navMgmt = [
    'users'     => 'POS Users',
    'etims'     => 'eTIMS / KRA',
];
$navSys = [
    'health'    => 'System Health',
];
?>
<div class="flex h-screen overflow-hidden">
  <aside class="sidebar w-60 flex flex-col flex-shrink-0">
    <div class="sidebar-brand">
      <div class="sidebar-brand-icon"><?= icon('shield','w-5 h-5 text-white') ?></div>
      <div><div class="text-white font-bold text-sm leading-none">BizFlow POS</div>
      <div class="text-slate-400 text-xs mt-1">Super Admin</div></div>
    </div>
    <nav class="flex-1 overflow-y-auto py-2">
      <?php foreach ($nav as $pg => $lbl): ?>
      <a href="?page=<?= $pg ?>" class="sl <?= $page === $pg ? 'on' : '' ?>" title="<?= e($lbl) ?>"><?= icon($pg, 'w-4 h-4 flex-shrink-0') ?> <?= e($lbl) ?></a>
      <?php endforeach; ?>
      <div class="nav-group">Management</div>
      <?php foreach ($navMgmt as $pg => $lbl): ?>
      <a href="?page=<?= $pg ?>" class="sl <?= $page === $pg ? 'on' : '' ?>" title="<?= e($lbl) ?>"><?= icon($pg, 'w-4 h-4 flex-shrink-0') ?> <?= e($lbl) ?></a>
      <?php endforeach; ?>
      <div class="nav-group">System</div>
      <?php foreach ($navSys as $pg => $lbl): ?>
      <a href="?page=<?= $pg ?>" class="sl <?= $page === $pg ? 'on' : '' ?>" title="<?= e($lbl) ?>"><?= icon($pg, 'w-4 h-4 flex-shrink-0') ?> <?= e($lbl) ?></a>
      <?php endforeach; ?>
    </nav>
    <div class="px-4 py-3 border-t border-white/5">
      <div class="flex items-center gap-2 mb-2">
        <div class="w-7 h-7 rounded-full bg-blue-600 flex items-center justify-center text-white text-xs font-bold"><?= e(strtoupper(substr(SA_USERNAME,0,1))) ?></div>
        <div class="text-xs text-slate-400">Signed in as <strong class="text-slate-200"><?= e(SA_USERNAME) ?></strong></div>
      </div>
      <form method="post" class="inline">
        <input type="hidden" name="action" value="logout"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
        <button class="flex items-center gap-1.5 text-xs text-slate-400 hover:text-red-400 transition-colors cursor-pointer">
          <?= icon('logout','w-3.5 h-3.5') ?> Sign out
        </button>
      </form>
    </div>
  </aside>

  <main class="flex-1 overflow-y-auto">
    <header class="topbar px-8 py-4 flex items-center justify-between">
      <div class="flex items-center gap-2 text-sm">
        <span class="text-slate-400 dark:text-slate-500">Super Admin</span>
        <span class="text-slate-300 dark:text-slate-600">›</span>
        <h2 class="font-bold text-slate-800 dark:text-slate-100 text-lg"><?= e($titles[$page] ?? 'Admin') ?></h2>
      </div>
      <div class="flex items-center gap-4">
        <span class="text-xs text-slate-400 dark:text-slate-500 flex items-center gap-2">
          <span class="w-2 h-2 bg-emerald-400 rounded-full animate-pulse"></span>
          <?= gmdate('D d M Y H:i') ?> UTC
        </span>
        <button id="themeToggle" type="button" class="w-8 h-8 rounded-lg flex items-center justify-center text-slate-400 hover:text-slate-700 dark:hover:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors cursor-pointer" aria-label="Toggle dark mode">
          <span id="iconSun"><?= icon('sun','w-4 h-4') ?></span>
          <span id="iconMoon" class="hidden"><?= icon('moon','w-4 h-4') ?></span>
        </button>
      </div>
    </header>
    <div class="px-8 py-6">
    <?php if ($flash): ?>
    <script>window.__flash = <?= json_encode($flash, JSON_HEX_TAG | JSON_HEX_AMP) ?>;</script>
    <?php endif; ?>

<?php
/* ═══ DASHBOARD ════════════════════════════════════════════════════════════ */
if ($page === 'dashboard'):
    $s = [
        'total'    => (int)qv("SELECT COUNT(*) FROM licenses"),
        'active'   => (int)qv("SELECT COUNT(*) FROM licenses WHERE status='ACTIVE' AND expires_at >= UTC_TIMESTAMP()"),
        'expiring' => (int)qv("SELECT COUNT(*) FROM licenses WHERE status='ACTIVE' AND expires_at BETWEEN UTC_TIMESTAMP() AND DATE_ADD(UTC_TIMESTAMP(),INTERVAL 30 DAY)"),
        'expired'  => (int)qv("SELECT COUNT(*) FROM licenses WHERE status='ACTIVE' AND expires_at < UTC_TIMESTAMP()"),
        'revoked'  => (int)qv("SELECT COUNT(*) FROM licenses WHERE status='REVOKED'"),
        'devices'  => (int)qv("SELECT COUNT(*) FROM license_activations WHERE revoked_at IS NULL"),
        'trialsA'  => (int)qv("SELECT COUNT(*) FROM license_trials WHERE expires_at > UTC_TIMESTAMP()"),
        'trialsT'  => (int)qv("SELECT COUNT(*) FROM license_trials"),
        'etimsS'   => (int)qv("SELECT COUNT(*) FROM etims_invoices WHERE etims_status='SUBMITTED'"),
        'etimsF'   => (int)qv("SELECT COUNT(*) FROM etims_invoices WHERE etims_status='FAILED'"),
    ];
?>
    <div class="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-5">
        <?= statCard('key','Total Licenses',$s['total'],'blue') ?>
        <?= statCard('check','Active',$s['active'],'emerald') ?>
        <?= statCard('monitor','Active Devices',$s['devices'],'violet') ?>
        <?= statCard('flask','Active Trials',$s['trialsA'],'amber', $s['trialsT'] . ' total') ?>
    </div>
    <div class="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-8">
        <?= statCard('warning','Expiring (30d)',$s['expiring'],'amber') ?>
        <?= statCard('x-circle','Overdue',$s['expired'],'red') ?>
        <?= statCard('etims','eTIMS Submitted',$s['etimsS'],'emerald', ($s['etimsF'] ? $s['etimsF'] . ' failed' : '')) ?>
        <?= statCard('ban','Revoked',$s['revoked'],'red') ?>
    </div>
    <div class="grid grid-cols-1 lg:grid-cols-3 gap-6">
      <div class="card">
        <h3 class="font-bold text-slate-700 dark:text-slate-200 mb-4 text-sm">License Plans</h3>
        <?php $plans = q("SELECT * FROM license_plans WHERE active=1 ORDER BY display_order"); $mrr = 0;
        foreach ($plans as $pl): $cnt = (int)qv("SELECT COUNT(*) FROM licenses WHERE plan_code=? AND status='ACTIVE' AND expires_at >= UTC_TIMESTAMP()",[$pl['code']]); $mrr += $cnt * (float)$pl['monthly_price']; ?>
        <div class="flex items-center justify-between mb-3">
          <div><?= pbadge($pl['code']) ?>
            <div class="text-xs text-slate-400 mt-0.5">KES <?= number_format((float)$pl['monthly_price']) ?>/mo · <?= (int)$pl['max_devices'] ?> dev<?= $pl['max_devices']>1?'s':'' ?></div>
          </div>
          <span class="text-lg font-bold text-slate-700 dark:text-slate-200"><?= $cnt ?></span>
        </div>
        <?php endforeach; ?>
        <div class="mt-3 pt-3 border-t border-slate-100 dark:border-slate-800">
          <div class="text-xs text-slate-400">Est. MRR</div>
          <div class="text-xl font-bold text-emerald-600 dark:text-emerald-400">KES <?= number_format($mrr) ?></div>
        </div>
      </div>
      <div class="lg:col-span-2 card">
        <div class="flex items-center justify-between mb-4">
          <h3 class="font-bold text-slate-700 dark:text-slate-200 text-sm">Recent Licenses</h3>
          <a href="?page=licenses" class="text-xs text-blue-600 dark:text-blue-400 hover:underline">View all →</a>
        </div>
        <div class="table-wrap" style="border:none;box-shadow:none">
          <table><thead><tr><th>Customer</th><th>Plan</th><th>Status</th><th>Expires</th></tr></thead><tbody>
          <?php foreach (q("SELECT l.*,p.name AS pn FROM licenses l LEFT JOIN license_plans p ON p.code=l.plan_code ORDER BY l.created_at DESC LIMIT 8") as $lic): ?>
          <tr><td><div class="font-medium"><?= e($lic['customer_name']) ?></div><div class="text-xs text-slate-400"><?= e($lic['customer_email']) ?></div></td>
            <td><?= pbadge($lic['plan_code']) ?></td><td><?= badge(effStatus($lic)) ?></td>
            <td><?= daysLeft($lic['expires_at']) ?><div class="text-xs text-slate-400"><?= e(substr($lic['expires_at'],0,10)) ?></div></td></tr>
          <?php endforeach; ?>
          </tbody></table>
        </div>
      </div>
    </div>

<?php
/* ═══ LICENSES ═══════════════════════════════════════════════════════════════ */
elseif ($page === 'licenses'):
    $sq = trim((string)($_GET['q'] ?? '')); $ss = (string)($_GET['status'] ?? '');
    $lp = max(1,(int)($_GET['lp'] ?? 1)); $lpp = 20;
    $wh = []; $bn = [];
    if ($sq) { $wh[] = '(l.customer_name LIKE ? OR l.customer_email LIKE ? OR l.key_prefix LIKE ?)'; $like = "%{$sq}%"; $bn = array_merge($bn,[$like,$like,$like]); }
    // EXPIRED is derived (ACTIVE + past expiry), never stored in status
    if ($ss === 'ACTIVE')       $wh[] = "(l.status='ACTIVE' AND l.expires_at >= UTC_TIMESTAMP())";
    elseif ($ss === 'EXPIRED')  $wh[] = "(l.status='ACTIVE' AND l.expires_at < UTC_TIMESTAMP())";
    elseif ($ss === 'REVOKED')  $wh[] = "l.status='REVOKED'";
    $ws  = $wh ? 'WHERE ' . implode(' AND ',$wh) : '';
    $tot = (int)qv("SELECT COUNT(*) FROM licenses l {$ws}",$bn);
    $off = ($lp-1)*$lpp;
    $lics = q("SELECT l.*,p.name AS pn FROM licenses l LEFT JOIN license_plans p ON p.code=l.plan_code {$ws} ORDER BY l.created_at DESC LIMIT {$lpp} OFFSET {$off}",$bn);
    $tp  = (int)ceil($tot/$lpp);
    $qs  = '&q=' . urlencode($sq) . '&status=' . urlencode($ss);
?>
    <form method="get" class="flex flex-wrap gap-3 mb-6 items-center">
      <input type="hidden" name="page" value="licenses">
      <div class="relative"><?= icon('search','w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-slate-400') ?>
        <input type="text" name="q" value="<?= e($sq) ?>" placeholder="Search name, email, key…" class="fi max-w-xs pl-9"></div>
      <select name="status" class="fi w-auto"><option value="">All statuses</option>
        <?php foreach (['ACTIVE','REVOKED','EXPIRED'] as $sv): ?><option value="<?= $sv ?>" <?= $ss===$sv?'selected':'' ?>><?= $sv ?></option><?php endforeach; ?>
      </select>
      <button type="submit" class="bp">Search</button>
      <?php if ($sq||$ss): ?><a href="?page=licenses" class="bs">Clear</a><?php endif; ?>
      <a href="?page=issue" class="bp ml-auto"><?= icon('plus','w-4 h-4') ?> Issue New</a>
    </form>
    <div class="table-wrap">
      <table><thead><tr><th>Key</th><th>Customer</th><th>Plan</th><th>Status</th><th>Devices</th><th>Expires</th><th>Actions</th></tr></thead><tbody>
      <?php foreach ($lics as $lic): $dc = (int)qv("SELECT COUNT(*) FROM license_activations WHERE license_id=? AND revoked_at IS NULL",[$lic['id']]); $md = (int)$lic['max_devices']; ?>
      <tr><td><code class="text-xs font-mono bg-slate-100 dark:bg-slate-800 px-1.5 py-0.5 rounded"><?= e($lic['key_prefix']) ?>●●●●</code></td>
        <td><div class="font-medium"><?= e($lic['customer_name']) ?></div><div class="text-xs text-slate-400"><?= e($lic['customer_email']) ?></div></td>
        <td><?= pbadge($lic['plan_code']) ?></td><td><?= badge(effStatus($lic)) ?></td>
        <td><span class="text-sm"><?= $dc ?>/<?= $md ?></span>
          <div class="w-16 bg-slate-200 dark:bg-slate-700 rounded-full h-1 mt-1"><div class="bg-blue-500 h-1 rounded-full" style="width:<?= min(100,$md>0?round($dc/$md*100):0) ?>%"></div></div></td>
        <td><?= daysLeft($lic['expires_at']) ?><div class="text-xs text-slate-400"><?= e(substr($lic['expires_at'],0,10)) ?></div></td>
        <td><div class="flex gap-1 flex-wrap">
          <form method="post" class="inline" data-confirm="Renew 1 year?"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="renew_license"><input type="hidden" name="license_id" value="<?= e($lic['id']) ?>"><input type="hidden" name="extend_days" value="365"><button class="bg2">+1yr</button></form>
          <?php if ($lic['status']==='ACTIVE'): ?>
          <form method="post" class="inline" data-confirm="Revoke this license?"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="revoke_license"><input type="hidden" name="license_id" value="<?= e($lic['id']) ?>"><button class="bd">Revoke</button></form>
          <?php else: ?>
          <form method="post" class="inline"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="activate_license"><input type="hidden" name="license_id" value="<?= e($lic['id']) ?>"><button class="bg2">Restore</button></form>
          <?php endif; ?>
          <a href="?page=licenses&detail=<?= urlencode($lic['id']) ?>&lp=<?= $lp . $qs ?>" class="bs">Details</a>
        </div></td></tr>
      <?php endforeach; ?>
      <?php if (empty($lics)): ?>
      <tr><td colspan="7"><div class="empty-state"><?= icon('license','w-10 h-10 mx-auto mb-2') ?><p>No licenses found.</p></div></td></tr>
      <?php endif; ?>
      </tbody></table>
      <?php if ($tp > 1): ?>
      <div class="px-4 py-3 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between text-sm">
        <span class="text-slate-500">Page <?= $lp ?> / <?= $tp ?> (<?= $tot ?> total)</span>
        <div class="flex gap-2">
          <?php if ($lp > 1): ?><a href="?page=licenses&lp=<?= $lp-1 . $qs ?>" class="bs">← Prev</a><?php endif; ?>
          <?php if ($lp < $tp): ?><a href="?page=licenses&lp=<?= $lp+1 . $qs ?>" class="bs">Next →</a><?php endif; ?>
        </div>
      </div>
      <?php endif; ?>
    </div>

    <?php
    /* License detail */
    $did = $_GET['detail'] ?? null;
    if ($did): $det = q1("SELECT l.*,p.name AS pn,p.monthly_price,p.annual_price FROM licenses l LEFT JOIN license_plans p ON p.code=l.plan_code WHERE l.id=?",[(string)$did]);
    if ($det): $acts = q("SELECT * FROM license_activations WHERE license_id=? ORDER BY activated_at DESC",[$det['id']]); ?>
    <div class="mt-6 card">
      <div class="flex items-start justify-between mb-6">
        <div><h3 class="text-lg font-bold"><?= e($det['customer_name']) ?></h3>
        <div class="text-sm text-slate-500"><?= e($det['customer_email']) ?> · <?= e($det['customer_phone']) ?></div></div>
        <div class="text-right"><?= badge(effStatus($det)) ?><div class="text-xs text-slate-400 mt-1">Issued: <?= e(substr($det['issued_at'],0,10)) ?></div></div>
      </div>
      <div class="grid grid-cols-2 md:grid-cols-4 gap-4 mb-5">
        <?php foreach ([['Plan',$det['pn'] ?? $det['plan_code']],['Key prefix',$det['key_prefix'].'●●●●'],['Max devices',$det['max_devices']],['Expires',substr($det['expires_at'],0,10)]] as [$l,$v]): ?>
        <div class="bg-slate-50 dark:bg-slate-800/60 rounded-lg p-3"><div class="text-xs text-slate-400"><?= e($l) ?></div><div class="font-semibold"><?= e($v) ?></div></div>
        <?php endforeach; ?>
      </div>
      <details class="mb-4"><summary class="cursor-pointer text-sm text-blue-600 dark:text-blue-400 font-medium">Custom renewal</summary>
        <form method="post" class="flex gap-3 mt-2"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="renew_license"><input type="hidden" name="license_id" value="<?= e($det['id']) ?>"><input type="number" name="extend_days" value="365" min="1" max="3650" class="fi w-32"><span class="text-sm self-center">days</span><button type="submit" class="bp">Renew</button></form>
      </details>
      <h4 class="font-semibold text-slate-700 dark:text-slate-200 text-sm mb-3">Devices (<?= count($acts) ?>)</h4>
      <?php if ($acts): ?>
      <table><thead><tr><th>Machine ID</th><th>Store</th><th>Version</th><th>Last Seen</th><th>Status</th><th></th></tr></thead><tbody>
      <?php foreach ($acts as $a): ?>
      <tr><td><code class="text-xs font-mono"><?= e(substr((string)$a['machine_id'],0,14)) ?>…</code></td><td><?= e($a['store_name'] ?? '—') ?></td><td class="text-xs"><?= e($a['app_version'] ?? '—') ?></td><td class="text-xs"><?= e($a['last_seen_at']) ?></td>
        <td><?= $a['revoked_at'] ? "<span class='badge badge-red'>Revoked</span>" : "<span class='badge badge-green'>Active</span>" ?></td>
        <td><?php if (!$a['revoked_at']): ?><form method="post" class="inline" data-confirm="Revoke device?"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="revoke_device"><input type="hidden" name="activation_id" value="<?= e($a['id']) ?>"><button class="bd">Revoke</button></form><?php endif; ?></td></tr>
      <?php endforeach; ?></tbody></table>
      <?php else: ?><p class="text-sm text-slate-400">No devices activated yet.</p><?php endif; ?>
    </div>
    <?php endif; endif; ?>
<?php
/* ═══ ISSUE LICENSE ══════════════════════════════════════════════════════════ */
elseif ($page === 'issue'): $plans = q("SELECT * FROM license_plans WHERE active=1 ORDER BY display_order"); ?>
    <div class="max-w-2xl">
      <p class="text-slate-500 dark:text-slate-400 text-sm mb-6">Generate a new license key. The raw key is shown <strong>only once</strong> — copy it immediately.</p>
      <div class="card">
        <form method="post"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="issue_license">
          <div class="grid grid-cols-1 md:grid-cols-2 gap-5 mb-5">
            <div><label class="fl">Customer Name *</label><input type="text" name="customer_name" class="fi" required placeholder="e.g. Nairobi General Store"></div>
            <div><label class="fl">Customer Email</label><input type="email" name="customer_email" class="fi" placeholder="owner@store.co.ke"></div>
            <div><label class="fl">Customer Phone</label><input type="text" name="customer_phone" class="fi" placeholder="0712…"></div>
            <div><label class="fl">License Plan *</label><select name="plan_code" class="fi" required>
              <?php foreach ($plans as $pl): ?><option value="<?= e($pl['code']) ?>"><?= e($pl['name']) ?> — KES <?= number_format((float)$pl['monthly_price']) ?>/mo (<?= (int)$pl['max_devices'] ?> dev<?= $pl['max_devices']>1?'s':'' ?>)</option><?php endforeach; ?>
            </select></div>
            <div class="md:col-span-2"><label class="fl">Duration</label>
              <div class="flex flex-wrap gap-4 mt-1">
                <?php foreach ([30=>'30 days',90=>'90 days',180=>'6 months',365=>'1 year',730=>'2 years'] as $d=>$lbl): ?>
                <label class="flex items-center gap-1.5 cursor-pointer text-sm"><input type="radio" name="duration_days" value="<?= $d ?>" <?= $d===365?'checked':'' ?> class="accent-blue-600"> <?= $lbl ?></label>
                <?php endforeach; ?>
              </div>
              <div class="mt-2 flex items-center gap-2"><input type="number" name="custom_duration_days" id="cdays" placeholder="Custom days" min="1" max="3650" class="fi w-36"><span class="text-xs text-slate-400">or enter custom (overrides the choice above)</span></div>
            </div>
          </div>
          <div class="bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/20 rounded-lg p-4 mb-5 text-sm text-amber-800 dark:text-amber-300 flex gap-2">
            <?= icon('warning','w-4 h-4 flex-shrink-0 mt-0.5') ?><span>The raw key is shown <strong>only once</strong>. The success message stays on screen until you close it — use its Copy button.</span>
          </div>
          <button type="submit" class="bp w-full justify-center py-3 text-base"><?= icon('plus','w-4 h-4') ?> Generate &amp; Issue License</button>
        </form>
      </div>
    </div>

<?php
/* ═══ PLANS ══════════════════════════════════════════════════════════════════ */
elseif ($page === 'plans'): $allPlans = q("SELECT p.*,(SELECT COUNT(*) FROM licenses l WHERE l.plan_code=p.code AND l.status='ACTIVE' AND l.expires_at>=UTC_TIMESTAMP()) AS ac,(SELECT COUNT(*) FROM licenses l WHERE l.plan_code=p.code) AS tc FROM license_plans p ORDER BY display_order"); ?>
    <div class="flex items-center justify-between mb-6">
      <h3 class="font-bold text-slate-700 dark:text-slate-200 text-sm">Subscription Packages</h3>
      <button type="button" class="bp" onclick="openPlanModal()"><?= icon('plus','w-4 h-4') ?> New Package</button>
    </div>

    <div class="grid grid-cols-1 md:grid-cols-3 gap-6 mb-8">
      <?php foreach ($allPlans as $pl): $feats = json_decode((string)$pl['features'],true) ?: []; $pop = $pl['code']==='BUSINESS'; ?>
      <div class="card relative <?= $pop ? 'border-blue-400 dark:border-blue-500' : '' ?> <?= !$pl['active'] ? 'opacity-60' : '' ?>" style="<?= $pop ? 'box-shadow:0 4px 24px rgba(37,99,235,.12)' : '' ?>">
        <?php if ($pop): ?><div class="absolute -top-3 left-1/2 -translate-x-1/2 bg-blue-600 text-white text-xs font-bold px-4 py-1 rounded-full shadow-lg">POPULAR</div><?php endif; ?>
        <?php if (!$pl['active']): ?><div class="absolute top-3 right-3"><span class="badge badge-slate">Inactive</span></div><?php endif; ?>

        <div class="mb-4">
          <?= pbadge($pl['code']) ?>
          <h3 class="text-xl font-bold mt-2 text-slate-800 dark:text-slate-100"><?= e($pl['name']) ?></h3>
          <p class="text-sm text-slate-500 dark:text-slate-400"><?= e($pl['description']) ?></p>
        </div>

        <div class="mb-4 bg-slate-50 dark:bg-slate-800/40 rounded-lg p-4 -mx-2">
          <div class="flex items-baseline gap-1">
            <span class="text-3xl font-extrabold text-slate-800 dark:text-slate-100">KES <?= number_format((float)$pl['monthly_price']) ?></span>
            <span class="text-sm font-normal text-slate-400">/mo</span>
          </div>
          <div class="text-sm text-slate-500 dark:text-slate-400 mt-1">
            KES <?= number_format((float)$pl['annual_price']) ?>/yr
            <?php $save = $pl['monthly_price']>0 ? (int)round((1-$pl['annual_price']/($pl['monthly_price']*12))*100) : 0; if ($save > 0): ?>
            <span class="badge badge-green ml-1">save <?= $save ?>%</span>
            <?php endif; ?>
          </div>
        </div>

        <div class="mb-4 pb-4 border-b border-slate-100 dark:border-slate-800 flex items-center gap-2 text-sm">
          <?= icon('devices','w-4 h-4 text-blue-500') ?>
          <span>Up to <strong><?= (int)$pl['max_devices'] ?></strong> device<?= $pl['max_devices']>1?'s':'' ?></span>
        </div>

        <ul class="space-y-2 mb-5">
          <?php foreach ($feats as $f): ?>
          <li class="flex items-start gap-2 text-sm text-slate-600 dark:text-slate-300">
            <span class="w-5 h-5 rounded-full bg-emerald-100 dark:bg-emerald-500/10 flex items-center justify-center flex-shrink-0 mt-0.5"><?= icon('check','w-3 h-3 text-emerald-600 dark:text-emerald-400') ?></span>
            <?= e($f) ?>
          </li>
          <?php endforeach; ?>
        </ul>

        <div class="flex items-center justify-between pt-4 border-t border-slate-100 dark:border-slate-800">
          <div class="flex gap-4 text-sm">
            <div><strong class="text-slate-800 dark:text-slate-100"><?= (int)$pl['ac'] ?></strong> <span class="text-slate-400">active</span></div>
            <div><strong class="text-slate-800 dark:text-slate-100"><?= (int)$pl['tc'] ?></strong> <span class="text-slate-400">total</span></div>
          </div>
          <div class="flex gap-1">
            <a href="?page=issue" class="bp text-xs py-1.5">Issue</a>
            <button type="button" class="bs text-xs" onclick="editPlan(<?= jattr(["code"=>$pl["code"],"name"=>$pl["name"],"description"=>$pl["description"] ?? "","monthly_price"=>$pl["monthly_price"],"annual_price"=>$pl["annual_price"],"max_devices"=>$pl["max_devices"],"display_order"=>$pl["display_order"],"features"=>implode("\n",$feats)]) ?>)"><?= icon('edit','w-3 h-3') ?> Edit</button>
            <form method="post" class="inline">
              <input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
              <input type="hidden" name="action" value="toggle_plan">
              <input type="hidden" name="plan_code" value="<?= e($pl['code']) ?>">
              <button class="bs text-xs" title="<?= $pl['active'] ? 'Deactivate' : 'Activate' ?>"><?= $pl['active'] ? 'Disable' : 'Enable' ?></button>
            </form>
          </div>
        </div>
      </div>
      <?php endforeach; ?>
    </div>

    <div class="card p-0 overflow-hidden">
      <div class="px-5 py-4 border-b border-slate-100 dark:border-slate-800 flex items-center gap-2">
        <?= icon('dashboard','w-4 h-4 text-blue-500') ?>
        <span class="font-bold text-sm text-slate-700 dark:text-slate-200">Revenue Snapshot</span>
      </div>
      <table>
        <thead><tr><th>Plan</th><th>Active Licenses</th><th>MRR (est.)</th><th>ARR (est.)</th><th>Devices Limit</th></tr></thead>
        <tbody>
        <?php $tm=0;$ta=0; foreach ($allPlans as $pl): $m=$pl['ac']*$pl['monthly_price']; $a=$pl['ac']*$pl['annual_price']; $tm+=$m; $ta+=$a; ?>
        <tr>
          <td class="font-medium"><?= pbadge($pl['code']) ?> <?= e($pl['name']) ?></td>
          <td><?= number_format((float)$pl['ac']) ?></td>
          <td class="font-semibold text-emerald-600 dark:text-emerald-400">KES <?= number_format((float)$m) ?></td>
          <td class="font-semibold text-emerald-600 dark:text-emerald-400">KES <?= number_format((float)$a) ?></td>
          <td class="text-slate-400"><?= (int)$pl['max_devices'] ?> each</td>
        </tr>
        <?php endforeach; ?>
        <tr class="bg-slate-50 dark:bg-slate-800/60 font-bold">
          <td>TOTAL</td>
          <td><?= number_format((float)array_sum(array_column($allPlans,'ac'))) ?></td>
          <td class="text-emerald-700 dark:text-emerald-400">KES <?= number_format((float)$tm) ?></td>
          <td class="text-emerald-700 dark:text-emerald-400">KES <?= number_format((float)$ta) ?></td>
          <td></td>
        </tr>
        </tbody>
      </table>
    </div>

    <dialog id="planModal" class="modal-backdrop">
      <div class="modal-box" style="max-width:560px">
        <div class="flex items-center justify-between mb-6">
          <h3 class="text-lg font-bold" id="planModalTitle">New Package</h3>
          <button type="button" onclick="document.getElementById('planModal').close()" class="text-slate-400 hover:text-slate-600 text-xl cursor-pointer">✕</button>
        </div>
        <form method="post">
          <input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
          <input type="hidden" name="action" value="save_plan">
          <div class="space-y-4">
            <div class="grid grid-cols-2 gap-4">
              <div><label class="fl">Plan Code *</label><input type="text" name="code" id="planCode" class="fi" placeholder="STARTER" required style="text-transform:uppercase"></div>
              <div><label class="fl">Display Order</label><input type="number" name="display_order" id="planOrder" class="fi" value="0" min="0"></div>
            </div>
            <div><label class="fl">Plan Name *</label><input type="text" name="name" id="planName" class="fi" placeholder="Starter" required></div>
            <div><label class="fl">Description</label><input type="text" name="description" id="planDesc" class="fi" placeholder="For a single growing shop"></div>
            <div class="grid grid-cols-2 gap-4">
              <div><label class="fl">Monthly Price (KES) *</label><input type="number" name="monthly_price" id="planMonthly" class="fi" value="0" min="0" step="100" required></div>
              <div><label class="fl">Annual Price (KES) *</label><input type="number" name="annual_price" id="planAnnual" class="fi" value="0" min="0" step="100" required></div>
            </div>
            <div><label class="fl">Max Devices</label><input type="number" name="max_devices" id="planDevices" class="fi" value="1" min="1" max="100"></div>
            <div><label class="fl">Features (one per line)</label><textarea name="features" id="planFeatures" class="fi" rows="5" placeholder="Complete POS and inventory&#10;Professional receipts&#10;Email support"></textarea></div>
          </div>
          <div class="flex gap-3 mt-6">
            <button type="submit" class="bp flex-1 justify-center py-3">Save Package</button>
            <button type="button" class="bs py-3" onclick="document.getElementById('planModal').close()">Cancel</button>
          </div>
        </form>
      </div>
    </dialog>
    <script>
    function openPlanModal() {
      document.getElementById('planModalTitle').textContent = 'New Package';
      document.getElementById('planCode').value = '';
      document.getElementById('planCode').readOnly = false;
      document.getElementById('planName').value = '';
      document.getElementById('planDesc').value = '';
      document.getElementById('planMonthly').value = '0';
      document.getElementById('planAnnual').value = '0';
      document.getElementById('planDevices').value = '1';
      document.getElementById('planOrder').value = '0';
      document.getElementById('planFeatures').value = '';
      document.getElementById('planModal').showModal();
    }
    function editPlan(data) {
      document.getElementById('planModalTitle').textContent = 'Edit Package: ' + data.code;
      document.getElementById('planCode').value = data.code;
      document.getElementById('planCode').readOnly = true;
      document.getElementById('planName').value = data.name;
      document.getElementById('planDesc').value = data.description || '';
      document.getElementById('planMonthly').value = data.monthly_price;
      document.getElementById('planAnnual').value = data.annual_price;
      document.getElementById('planDevices').value = data.max_devices;
      document.getElementById('planOrder').value = data.display_order;
      document.getElementById('planFeatures').value = data.features || '';
      document.getElementById('planModal').showModal();
    }
    </script>

<?php
/* ═══ DEVICES ════════════════════════════════════════════════════════════════ */
elseif ($page === 'devices'):
    $dp = max(1,(int)($_GET['dp'] ?? 1)); $dpp = 25;
    $dt = (int)qv("SELECT COUNT(*) FROM license_activations"); $do = ($dp-1)*$dpp; $dtp = (int)ceil($dt/$dpp);
    $devs = q("SELECT a.*,l.customer_name,l.plan_code,l.status AS ls,l.expires_at AS lexp FROM license_activations a JOIN licenses l ON l.id=a.license_id ORDER BY a.last_seen_at DESC LIMIT {$dpp} OFFSET {$do}");
?>
    <div class="flex items-center gap-3 mb-4 text-sm flex-wrap">
      <span class="badge badge-green"><?= (int)qv("SELECT COUNT(*) FROM license_activations WHERE revoked_at IS NULL") ?> active</span>
      <span class="badge badge-red"><?= (int)qv("SELECT COUNT(*) FROM license_activations WHERE revoked_at IS NOT NULL") ?> revoked</span>
      <span class="badge badge-slate"><?= number_format($dt) ?> total</span>
    </div>
    <div class="table-wrap"><table><thead><tr><th>Machine ID</th><th>Customer</th><th>Plan</th><th>Store</th><th>Ver</th><th>Last Seen</th><th>Status</th><th></th></tr></thead><tbody>
    <?php foreach ($devs as $d): ?>
    <tr><td><code class="text-xs font-mono"><?= e(substr((string)$d['machine_id'],0,12)) ?>…</code></td><td class="font-medium"><?= e($d['customer_name']) ?></td><td><?= pbadge($d['plan_code']) ?></td><td class="text-xs"><?= e($d['store_name'] ?? '—') ?></td><td class="text-xs text-slate-400"><?= e($d['app_version'] ?? '—') ?></td><td class="text-xs text-slate-400"><?= e($d['last_seen_at']) ?></td>
      <td><?= $d['revoked_at'] ? "<span class='badge badge-red'>Revoked</span>" : badge(effStatus(['status'=>$d['ls'],'expires_at'=>$d['lexp']])) ?></td>
      <td><?php if (!$d['revoked_at']): ?><form method="post" class="inline" data-confirm="Revoke device?"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="revoke_device"><input type="hidden" name="activation_id" value="<?= e($d['id']) ?>"><button class="bd">Revoke</button></form><?php endif; ?></td></tr>
    <?php endforeach; ?>
    <?php if (empty($devs)): ?><tr><td colspan="8"><div class="empty-state"><?= icon('monitor','w-10 h-10 mx-auto mb-2') ?><p>No activations yet.</p></div></td></tr><?php endif; ?>
    </tbody></table>
    <?php if ($dtp > 1): ?>
    <div class="px-4 py-3 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between text-sm">
      <span class="text-slate-500">Page <?= $dp ?>/<?= $dtp ?></span>
      <div class="flex gap-2"><?php if ($dp > 1): ?><a href="?page=devices&dp=<?= $dp-1 ?>" class="bs">← Prev</a><?php endif; ?><?php if ($dp < $dtp): ?><a href="?page=devices&dp=<?= $dp+1 ?>" class="bs">Next →</a><?php endif; ?></div>
    </div><?php endif; ?>
    </div>

<?php
/* ═══ TRIALS ════════════════════════════════════════════════════════════════ */
elseif ($page === 'trials'): $trials = q("SELECT *,DATEDIFF(expires_at,UTC_TIMESTAMP()) AS dl FROM license_trials ORDER BY last_seen_at DESC LIMIT 300"); ?>
    <div class="flex gap-3 mb-5 text-sm flex-wrap">
      <span class="badge badge-blue"><?= (int)qv("SELECT COUNT(*) FROM license_trials WHERE expires_at > UTC_TIMESTAMP()") ?> active</span>
      <span class="badge badge-amber"><?= (int)qv("SELECT COUNT(*) FROM license_trials WHERE expires_at <= UTC_TIMESTAMP()") ?> expired</span>
      <span class="badge badge-slate"><?= (int)qv("SELECT COUNT(*) FROM license_trials") ?> total</span>
    </div>
    <div class="table-wrap"><table><thead><tr><th>Machine ID</th><th>Started</th><th>Expires</th><th>Days Left</th><th>Last Seen</th></tr></thead><tbody>
    <?php foreach ($trials as $t): $dl = (int)$t['dl']; ?>
    <tr><td><code class="text-xs font-mono"><?= e(substr((string)$t['machine_id'],0,16)) ?>…</code></td><td class="text-xs text-slate-400"><?= e(substr((string)$t['started_at'],0,10)) ?></td><td class="text-xs text-slate-400"><?= e(substr((string)$t['expires_at'],0,10)) ?></td>
      <td><?= $dl > 0 ? "<span class='text-emerald-600 dark:text-emerald-400 font-semibold text-sm'>{$dl}d</span>" : "<span class='text-red-500 text-sm font-medium'>Expired</span>" ?></td>
      <td class="text-xs text-slate-400"><?= e($t['last_seen_at']) ?></td></tr>
    <?php endforeach; ?>
    <?php if (empty($trials)): ?><tr><td colspan="5"><div class="empty-state"><?= icon('flask','w-10 h-10 mx-auto mb-2') ?><p>No trial registrations yet.</p></div></td></tr><?php endif; ?>
    </tbody></table></div>

<?php
/* ═══ SYSTEM HEALTH ══════════════════════════════════════════════════════════ */
elseif ($page === 'health'):
    $dbOk = false; $dbVer = '—'; $dbTables = 0;
    try { $dbVer = (string)qv("SELECT VERSION()"); $dbTables = (int)qv("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()"); $dbOk = true; } catch (Exception $ex) {}
    $df = @disk_free_space('/'); $dtot = @disk_total_space('/');
    $diskOk = ($df !== false && $dtot !== false && $dtot > 0);
    $dpct = $diskOk ? (int)round(($dtot-$df)/$dtot*100) : 0;
?>
    <div class="grid grid-cols-1 md:grid-cols-3 gap-5 mb-6">
      <div class="card"><div class="flex items-center justify-between mb-3"><span class="text-sm font-semibold text-slate-600 dark:text-slate-300">PHP Runtime</span><span class="w-2.5 h-2.5 bg-emerald-400 rounded-full"></span></div>
        <div class="text-2xl font-bold mb-1"><?= e(PHP_VERSION) ?></div><div class="text-xs text-slate-400">Peak mem: <?= round(memory_get_peak_usage(true)/1024/1024,1) ?> MB</div>
        <div class="mt-2 space-y-0.5 text-xs text-slate-500"><?php foreach (['pdo_mysql','json','mbstring','openssl','curl'] as $ext): $has = extension_loaded($ext); ?><div class="flex items-center gap-1.5"><span class="<?= $has ? 'text-emerald-500' : 'text-red-500' ?>"><?= icon($has ? 'check' : 'x-circle','w-3 h-3') ?></span><?= $ext ?></div><?php endforeach; ?></div>
      </div>
      <div class="card"><div class="flex items-center justify-between mb-3"><span class="text-sm font-semibold text-slate-600 dark:text-slate-300">Database</span><span class="w-2.5 h-2.5 <?= $dbOk?'bg-emerald-400':'bg-red-400' ?> rounded-full"></span></div>
        <div class="text-2xl font-bold mb-1"><?= $dbOk ? 'Connected' : 'Error' ?></div><div class="text-xs text-slate-400">MySQL <?= e($dbVer) ?></div><div class="text-xs text-slate-400"><?= $dbTables ?> tables</div></div>
      <div class="card"><div class="flex items-center justify-between mb-3"><span class="text-sm font-semibold text-slate-600 dark:text-slate-300">Disk</span><span class="w-2.5 h-2.5 <?= !$diskOk?'bg-slate-400':($dpct>85?'bg-red-400':($dpct>60?'bg-amber-400':'bg-emerald-400')) ?> rounded-full"></span></div>
        <?php if ($diskOk): ?>
        <div class="text-2xl font-bold mb-1"><?= $dpct ?>%</div><div class="text-xs text-slate-400"><?= round($df/1024/1024/1024,1) ?> GB free</div>
        <div class="mt-2 w-full bg-slate-200 dark:bg-slate-700 rounded-full h-2"><div class="<?= $dpct>85?'bg-red-500':($dpct>60?'bg-amber-500':'bg-emerald-500') ?> h-2 rounded-full" style="width:<?= $dpct ?>%"></div></div>
        <?php else: ?><div class="text-2xl font-bold mb-1">n/a</div><div class="text-xs text-slate-400">Disk info unavailable (open_basedir?)</div><?php endif; ?>
      </div>
    </div>
    <div class="grid grid-cols-1 md:grid-cols-2 gap-5">
      <div class="card"><div class="text-sm font-semibold mb-3">License Tables</div>
        <?php foreach (['license_plans','licenses','license_activations','license_trials','businesses','etims_credentials','etims_invoices'] as $tbl):
          try { $cnt = (int)qv("SELECT COUNT(*) FROM `{$tbl}`"); $ok = true; } catch (Exception $ex) { $cnt = 0; $ok = false; } ?>
        <div class="flex items-center justify-between mb-1 text-sm"><div class="flex items-center gap-2"><span class="<?= $ok?'text-emerald-500':'text-red-500' ?>"><?= icon($ok?'check':'x-circle','w-3 h-3') ?></span><code class="text-xs"><?= $tbl ?></code></div><span class="text-xs text-slate-400"><?= $ok ? number_format($cnt) . ' rows' : 'missing' ?></span></div>
        <?php endforeach; ?></div>
      <div class="card"><div class="text-sm font-semibold mb-3">Application</div>
        <?php foreach ([['API Version',APP_VERSION],['App Name',APP_NAME],['Auth Required',REQUIRE_AUTH?'Yes':'No'],['JWT Expiry',(JWT_EXPIRY/3600).'h'],['Server Time',date('Y-m-d H:i:s T')]] as [$l,$v]): ?>
        <div class="flex justify-between text-sm mb-1.5"><span class="text-slate-500"><?= e($l) ?></span><span class="font-medium"><?= e($v) ?></span></div>
        <?php endforeach; ?></div>
    </div>
<?php
/* ═══ POS USERS ══════════════════════════════════════════════════════════════ */
elseif ($page === 'users'):
    $sq  = trim((string)($_GET['q'] ?? ''));
    $sr  = (string)($_GET['role'] ?? '');
    $sbi = (string)($_GET['business_id'] ?? '');
    $up  = max(1,(int)($_GET['up'] ?? 1)); $upp = 25;
    $wh  = ['u.deleted_at IS NULL']; $bn = [];
    if ($sq) { $wh[] = '(u.username LIKE ? OR u.full_name LIKE ?)'; $like = "%{$sq}%"; $bn = array_merge($bn,[$like,$like]); }
    if ($sr) { $wh[] = 'u.role=?'; $bn[] = strtoupper($sr); }
    if ($sbi) { $wh[] = 'u.business_id=?'; $bn[] = $sbi; }
    $ws  = 'WHERE ' . implode(' AND ', $wh);
    $tot = (int)qv("SELECT COUNT(*) FROM users u {$ws}", $bn);
    $off = ($up-1)*$upp;
    $users = q("SELECT u.id,u.username,u.full_name,u.role,u.active,u.business_id,u.failed_login_attempts,u.lockout_until,u.created_at,u.updated_at,b.name AS business_name
                FROM users u LEFT JOIN businesses b ON b.id=u.business_id {$ws} ORDER BY b.name ASC,u.username ASC LIMIT {$upp} OFFSET {$off}", $bn);
    $tp  = (int)ceil($tot/$upp);
    $businesses = q("SELECT id,name FROM businesses WHERE status='ACTIVE' ORDER BY name ASC");
    $uqs = '&q=' . urlencode($sq) . '&role=' . urlencode($sr) . '&business_id=' . urlencode($sbi);
?>
    <div class="flex gap-3 mb-5 text-sm flex-wrap">
      <span class="badge badge-violet"><?= (int)qv("SELECT COUNT(*) FROM users WHERE deleted_at IS NULL AND role='ADMIN'") ?> admins</span>
      <span class="badge badge-amber"><?= (int)qv("SELECT COUNT(*) FROM users WHERE deleted_at IS NULL AND role='MANAGER'") ?> managers</span>
      <span class="badge badge-blue"><?= (int)qv("SELECT COUNT(*) FROM users WHERE deleted_at IS NULL AND role='CASHIER'") ?> cashiers</span>
    </div>
    <form method="get" class="flex flex-wrap gap-3 mb-6 items-center">
      <input type="hidden" name="page" value="users">
      <div class="relative"><?= icon('search','w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-slate-400') ?>
        <input type="text" name="q" value="<?= e($sq) ?>" placeholder="Search users…" class="fi max-w-xs pl-9"></div>
      <select name="role" class="fi w-auto"><option value="">All roles</option>
        <?php foreach (['ADMIN','MANAGER','CASHIER'] as $rv): ?><option value="<?= $rv ?>" <?= strtoupper($sr)===$rv?'selected':'' ?>><?= $rv ?></option><?php endforeach; ?>
      </select>
      <select name="business_id" class="fi w-auto"><option value="">All businesses</option>
        <?php foreach ($businesses as $bz): ?><option value="<?= e($bz['id']) ?>" <?= $sbi===(string)$bz['id']?'selected':'' ?>><?= e($bz['name']) ?></option><?php endforeach; ?>
      </select>
      <button type="submit" class="bp">Filter</button>
      <?php if ($sq||$sr||$sbi): ?><a href="?page=users" class="bs">Clear</a><?php endif; ?>
      <button type="button" class="bp ml-auto" onclick="openUserModal()"><?= icon('plus','w-4 h-4') ?> Add User</button>
    </form>

    <div class="table-wrap"><table><thead><tr><th>User</th><th>Business</th><th>Role</th><th>Status</th><th>Last Updated</th><th>Actions</th></tr></thead><tbody>
    <?php foreach ($users as $u):
      $locked = $u['lockout_until'] && strtotime($u['lockout_until']) > time();
      $statusBadge = $locked ? "<span class='badge badge-amber'>Locked</span>" : ($u['active'] ? "<span class='badge badge-green'>Active</span>" : "<span class='badge badge-slate'>Inactive</span>");
      $initials = strtoupper(substr((string)($u['full_name'] ?: $u['username']),0,1));
    ?>
    <tr>
      <td><div class="flex items-center gap-3">
        <div class="w-8 h-8 rounded-full bg-slate-200 dark:bg-slate-700 flex items-center justify-center text-xs font-bold text-slate-600 dark:text-slate-300"><?= e($initials) ?></div>
        <div><div class="font-medium"><?= e($u['full_name'] ?: $u['username']) ?></div><div class="text-xs text-slate-400">@<?= e($u['username']) ?></div></div>
      </div></td>
      <td class="text-sm"><?= e($u['business_name'] ?? '—') ?></td>
      <td><?= rbadge((string)$u['role']) ?></td>
      <td><?= $statusBadge ?></td>
      <td class="text-xs text-slate-400"><?= e(substr((string)$u['updated_at'],0,16)) ?></td>
      <td><div class="flex gap-1 flex-wrap">
        <button type="button" class="bs text-xs" onclick="editUser(<?= jattr(['id'=>$u['id'],'username'=>$u['username'],'full_name'=>$u['full_name'] ?? '','role'=>$u['role'],'active'=>(int)$u['active'],'business_id'=>$u['business_id'] ?? '']) ?>)"><?= icon('edit','w-3 h-3') ?> Edit</button>
        <?php if ($locked): ?>
        <form method="post" class="inline"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="unlock_user"><input type="hidden" name="user_id" value="<?= e($u['id']) ?>"><button class="bg2 text-xs"><?= icon('unlock','w-3 h-3') ?> Unlock</button></form>
        <?php endif; ?>
        <form method="post" class="inline"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="toggle_user"><input type="hidden" name="user_id" value="<?= e($u['id']) ?>"><button class="bs text-xs"><?= $u['active'] ? 'Disable' : 'Enable' ?></button></form>
        <button type="button" class="bs text-xs" onclick="resetPwd(<?= jattr(['id'=>$u['id'],'username'=>$u['username']]) ?>)"><?= icon('key','w-3 h-3') ?> Reset</button>
        <form method="post" class="inline" data-confirm="<?= e('Delete user ' . $u['username'] . '?') ?>"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="delete_user"><input type="hidden" name="user_id" value="<?= e($u['id']) ?>"><button class="bd text-xs"><?= icon('trash','w-3 h-3') ?></button></form>
      </div></td>
    </tr>
    <?php endforeach; ?>
    <?php if (empty($users)): ?><tr><td colspan="6"><div class="empty-state"><?= icon('users','w-10 h-10 mx-auto mb-2') ?><p>No users found.</p></div></td></tr><?php endif; ?>
    </tbody></table>
    <?php if ($tp > 1): ?>
    <div class="px-4 py-3 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between text-sm">
      <span class="text-slate-500">Page <?= $up ?>/<?= $tp ?> (<?= $tot ?> total)</span>
      <div class="flex gap-2"><?php if ($up > 1): ?><a href="?page=users&up=<?= $up-1 . $uqs ?>" class="bs">← Prev</a><?php endif; ?><?php if ($up < $tp): ?><a href="?page=users&up=<?= $up+1 . $uqs ?>" class="bs">Next →</a><?php endif; ?></div>
    </div><?php endif; ?>
    </div>

    <!-- Create/Edit User Modal -->
    <dialog id="userModal" class="modal-backdrop">
      <div class="modal-box">
        <div class="flex items-center justify-between mb-6">
          <h3 class="text-lg font-bold" id="userModalTitle">Add POS User</h3>
          <button type="button" onclick="document.getElementById('userModal').close()" class="text-slate-400 hover:text-slate-600 text-xl cursor-pointer">✕</button>
        </div>
        <form method="post" id="userForm">
          <input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
          <input type="hidden" name="action" id="userAction" value="create_user">
          <input type="hidden" name="user_id" id="userId" value="">
          <div class="space-y-4">
            <div><label class="fl">Full Name</label><input type="text" name="full_name" id="userFullName" class="fi" placeholder="John Doe"></div>
            <div><label class="fl">Username *</label><input type="text" name="username" id="userUsername" class="fi" required placeholder="johndoe"></div>
            <div id="passwordField"><label class="fl">Password *</label><input type="password" name="password" id="userPassword" class="fi" placeholder="Min 8 characters" autocomplete="new-password" minlength="8" required></div>
            <div><label class="fl">Role *</label><select name="role" id="userRole" class="fi" required>
              <option value="CASHIER">CASHIER</option><option value="MANAGER">MANAGER</option><option value="ADMIN">ADMIN</option>
            </select></div>
            <div><label class="fl">Business</label><select name="business_id" id="userBusiness" class="fi">
              <option value="">— No business (system admin) —</option>
              <?php foreach ($businesses as $bz): ?><option value="<?= e($bz['id']) ?>"><?= e($bz['name']) ?></option><?php endforeach; ?>
            </select></div>
            <div><label class="flex items-center gap-2 text-sm cursor-pointer"><input type="checkbox" name="active" id="userActive" checked class="accent-blue-600"> Active</label></div>
          </div>
          <button type="submit" class="bp w-full justify-center py-3 mt-6">Save User</button>
        </form>
      </div>
    </dialog>

    <!-- Reset Password Modal -->
    <dialog id="pwdModal" class="modal-backdrop">
      <div class="modal-box">
        <div class="flex items-center justify-between mb-6">
          <h3 class="text-lg font-bold">Reset Password</h3>
          <button type="button" onclick="document.getElementById('pwdModal').close()" class="text-slate-400 hover:text-slate-600 text-xl cursor-pointer">✕</button>
        </div>
        <form method="post"><input type="hidden" name="_csrf" value="<?= e($csrf) ?>"><input type="hidden" name="action" value="reset_password"><input type="hidden" name="user_id" id="pwdUserId" value="">
          <p class="text-sm text-slate-500 mb-4">Resetting password for <strong id="pwdUsername"></strong></p>
          <div class="space-y-4"><div><label class="fl">New Password *</label><input type="password" name="new_password" class="fi" required minlength="8" placeholder="Min 8 characters" autocomplete="new-password"></div></div>
          <button type="submit" class="bp w-full justify-center py-3 mt-6">Reset Password</button>
        </form>
      </div>
    </dialog>

    <script>
    function openUserModal() {
      document.getElementById('userModalTitle').textContent = 'Add POS User';
      document.getElementById('userAction').value = 'create_user';
      document.getElementById('userId').value = '';
      document.getElementById('userUsername').value = '';
      document.getElementById('userUsername').readOnly = false;
      document.getElementById('userFullName').value = '';
      document.getElementById('userRole').value = 'CASHIER';
      document.getElementById('userBusiness').value = '';
      document.getElementById('userActive').checked = true;
      document.getElementById('passwordField').style.display = '';
      document.getElementById('userPassword').required = true;
      document.getElementById('userPassword').value = '';
      document.getElementById('userModal').showModal();
    }
    function editUser(u) {
      document.getElementById('userModalTitle').textContent = 'Edit User';
      document.getElementById('userAction').value = 'update_user';
      document.getElementById('userId').value = u.id;
      document.getElementById('userUsername').value = u.username;
      document.getElementById('userUsername').readOnly = true;   // username isn't updated server-side
      document.getElementById('userFullName').value = u.full_name || '';
      document.getElementById('userRole').value = u.role;
      document.getElementById('userBusiness').value = u.business_id || '';
      document.getElementById('userActive').checked = !!u.active;
      document.getElementById('passwordField').style.display = 'none';
      document.getElementById('userPassword').required = false;
      document.getElementById('userPassword').value = '';
      document.getElementById('userModal').showModal();
    }
    function resetPwd(u) {
      document.getElementById('pwdUserId').value = u.id;
      document.getElementById('pwdUsername').textContent = u.username;
      document.getElementById('pwdModal').showModal();
    }
    </script>

<?php
/* ═══ eTIMS / KRA ═════════════════════════════════════════════════════════════ */
elseif ($page === 'etims'):
    /* Safe counts — tables may not exist on a fresh install */
    try { $etimsS = (int)qv("SELECT COUNT(*) FROM etims_invoices WHERE etims_status='SUBMITTED'"); } catch(Exception $e){ $etimsS=0; }
    try { $etimsP = (int)qv("SELECT COUNT(*) FROM etims_invoices WHERE etims_status='PENDING'");   } catch(Exception $e){ $etimsP=0; }
    try { $etimsF = (int)qv("SELECT COUNT(*) FROM etims_invoices WHERE etims_status='FAILED'");    } catch(Exception $e){ $etimsF=0; }
    try { $bizInit = (int)qv("SELECT COUNT(*) FROM etims_credentials WHERE initialized=1");        } catch(Exception $e){ $bizInit=0; }
    try { $bizCfg  = (int)qv("SELECT COUNT(*) FROM etims_credentials");                            } catch(Exception $e){ $bizCfg=0; }

    /* Businesses with their eTIMS status and submission counts */
    try {
        $bizList = q(
            "SELECT b.id, b.name,
                    ec.tin_no, ec.bhf_id, ec.initialized, ec.environment, ec.osdc_dvc_srl_no,
                    (SELECT COUNT(*) FROM etims_invoices ei WHERE ei.business_id=b.id AND ei.etims_status='SUBMITTED') AS sc,
                    (SELECT COUNT(*) FROM etims_invoices ei WHERE ei.business_id=b.id AND ei.etims_status='FAILED')    AS fc,
                    (SELECT COUNT(*) FROM etims_invoices ei WHERE ei.business_id=b.id AND ei.etims_status='PENDING')   AS pc,
                    (SELECT COUNT(*) FROM licenses l WHERE l.business_id=b.id AND l.status='ACTIVE' AND l.expires_at > UTC_TIMESTAMP()) AS active_lic
             FROM businesses b
             LEFT JOIN etims_credentials ec ON ec.business_id = b.id
             WHERE b.status = 'ACTIVE'
             ORDER BY ec.initialized DESC, b.name ASC"
        );
    } catch(Exception $e){ $bizList=[]; }

    /* Recent invoice submissions — with retry button */
    try {
        $invList = q(
            "SELECT ei.id, ei.business_id, b.name AS bn,
                    ei.sale_id, ei.receipt_number, ei.etims_rcpt_no,
                    ei.etims_status, ei.error_message, ei.retry_count, ei.submitted_at
             FROM etims_invoices ei
             LEFT JOIN businesses b ON b.id = ei.business_id
             ORDER BY ei.created_at DESC
             LIMIT 100"
        );
    } catch(Exception $e){ $invList=[]; }

    /* Sales-level fallback: grab any sales with etims_status FAILED or PENDING
       that have no matching etims_invoices row yet — shows them in the queue */
    try {
        $salesQueue = q(
            "SELECT s.id, s.receipt_number, s.etims_status, s.business_id, b.name AS bn
             FROM sales s
             LEFT JOIN businesses b ON b.id = s.business_id
             LEFT JOIN etims_invoices ei ON ei.sale_id = s.id
             WHERE s.status = 'COMPLETED'
               AND s.etims_status IN ('PENDING','FAILED')
               AND ei.id IS NULL
             ORDER BY s.created_at DESC
             LIMIT 50"
        );
    } catch(Exception $e){ $salesQueue=[]; }
?>
    <!-- KPI bar -->
    <div class="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-6">
      <?= statCard('etims', 'Submitted', $etimsS, 'emerald') ?>
      <?= statCard('clock', 'Pending', $etimsP, 'amber') ?>
      <?= statCard('x-circle', 'Failed', $etimsF, 'red') ?>
      <?= statCard('shield', 'Initialized', $bizInit, 'blue', $bizCfg . ' configured') ?>
    </div>

    <!-- Business credentials table -->
    <div class="flex items-center justify-between mb-3">
      <h3 class="font-bold text-slate-700 dark:text-slate-200 text-sm">Business Credentials</h3>
      <button type="button" class="bp" onclick="openAddEtims()">
        <?= icon('plus','w-4 h-4') ?> Add eTIMS Credentials
      </button>
    </div>
    <div class="table-wrap mb-8">
      <table>
        <thead><tr><th>Business</th><th>KRA PIN</th><th>Branch ID</th><th>Environment</th><th>Device Serial</th><th>Status</th><th title="✓ submitted / ⏳ pending / ✗ failed">Invoices S/P/F</th><th>Actions</th></tr></thead>
        <tbody>
        <?php foreach ($bizList as $bz):
            $initialized = (bool)$bz['initialized'];
            $hasCreds    = (bool)$bz['tin_no'];
            if ($initialized)   { $sb = "<span class='badge badge-green'>✓ Initialized</span>"; }
            elseif ($hasCreds)  { $sb = "<span class='badge badge-amber'>⏳ Saved — click Init</span>"; }
            else                { $sb = "<span class='badge badge-slate'>Not configured</span>"; }
            $env = $bz['environment'] ?? 'sandbox';
            $noLic = !$bz['active_lic'];
        ?>
        <tr>
          <td>
            <div class="font-medium"><?= e($bz['name']) ?></div>
            <?php if ($noLic): ?><div class="text-xs text-amber-500 dark:text-amber-400">No active license</div><?php endif; ?>
          </td>
          <td>
            <?php if ($bz['tin_no']): ?>
              <code class="text-xs font-mono bg-slate-100 dark:bg-slate-800 px-1.5 py-0.5 rounded"><?= e($bz['tin_no']) ?></code>
            <?php else: ?>
              <span class="text-slate-400 text-xs italic">Not set</span>
            <?php endif; ?>
          </td>
          <td class="text-sm"><?= e($bz['bhf_id'] ?? '—') ?></td>
          <td>
            <?php if (!$bz['tin_no']): ?>—
            <?php elseif ($env === 'production'): ?><span class="badge badge-red">🔴 Production</span>
            <?php else: ?><span class="badge badge-blue">🧪 Sandbox</span><?php endif; ?>
          </td>
          <td class="text-xs font-mono text-slate-400"><?= e($bz['osdc_dvc_srl_no'] ?? '—') ?></td>
          <td><?= $sb ?></td>
          <td class="text-sm font-mono">
            <span class="text-emerald-600 dark:text-emerald-400"><?= (int)$bz['sc'] ?></span>
            <span class="text-slate-400 mx-0.5">/</span>
            <span class="text-amber-500"><?= (int)$bz['pc'] ?></span>
            <span class="text-slate-400 mx-0.5">/</span>
            <span class="text-red-500"><?= (int)$bz['fc'] ?></span>
          </td>
          <td>
            <div class="flex gap-1 flex-wrap">
              <button type="button" class="bs text-xs" title="Enter or update KRA credentials"
                onclick="editEtims(<?= jattr(['id'=>$bz['id'],'name'=>$bz['name'],'tin'=>$bz['tin_no']??'','bhf'=>$bz['bhf_id']??'00','env'=>$env,'srl'=>$bz['osdc_dvc_srl_no']??'']) ?>)">
                <?= icon('edit','w-3 h-3') ?> Creds
              </button>
              <?php if ($initialized): ?>
              <form method="post" class="inline" title="Sync KRA classification codes">
                <input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
                <input type="hidden" name="action" value="sync_etims_codes">
                <input type="hidden" name="business_id" value="<?= e($bz['id']) ?>">
                <button class="bs text-xs"><?= icon('refresh','w-3 h-3') ?> Codes</button>
              </form>
              <?php if ((int)$bz['fc'] > 0 || (int)$bz['pc'] > 0): ?>
              <form method="post" class="inline" title="Retry failed / pending invoices">
                <input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
                <input type="hidden" name="action" value="retry_etims">
                <input type="hidden" name="business_id" value="<?= e($bz['id']) ?>">
                <button class="bg2 text-xs"><?= icon('refresh','w-3 h-3') ?> Retry (<?= (int)$bz['fc']+(int)$bz['pc'] ?>)</button>
              </form>
              <?php endif; ?>
              <?php elseif ($hasCreds): ?>
              <form method="post" class="inline" title="Register this device with KRA">
                <input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
                <input type="hidden" name="action" value="init_etims_device">
                <input type="hidden" name="business_id" value="<?= e($bz['id']) ?>">
                <button class="bp text-xs"><?= icon('shield','w-3 h-3') ?> Init Device</button>
              </form>
              <?php endif; ?>
            </div>
          </td>
        </tr>
        <?php endforeach; ?>
        <?php if (empty($bizList)): ?>
        <tr><td colspan="8"><div class="empty-state"><?= icon('shield','w-10 h-10 mx-auto mb-2') ?><p>No businesses yet. Issue a license first to create a business.</p></div></td></tr>
        <?php endif; ?>
        </tbody>
      </table>
    </div>

    <!-- Sales queue (pending/failed with no etims_invoices row yet) -->
    <?php if (!empty($salesQueue)): ?>
    <div class="card card-amber mb-6 p-4">
      <div class="flex items-start gap-3">
        <?= icon('warning','w-5 h-5 text-amber-500 flex-shrink-0 mt-0.5') ?>
        <div>
          <div class="font-semibold text-sm text-amber-800 dark:text-amber-300 mb-1">
            <?= count($salesQueue) ?> sale<?= count($salesQueue)>1?'s':'' ?> waiting for eTIMS submission
          </div>
          <div class="text-xs text-amber-700 dark:text-amber-400">
            These completed sales have not yet been submitted to KRA. They will submit automatically on the next sync, or you can use the Retry button above for the relevant business.
          </div>
          <div class="mt-2 flex flex-wrap gap-2">
            <?php foreach(array_slice($salesQueue,0,8) as $sq): ?>
            <code class="text-xs bg-amber-100 dark:bg-amber-900/30 text-amber-800 dark:text-amber-300 px-1.5 py-0.5 rounded"><?= e($sq['receipt_number']) ?></code>
            <?php endforeach; ?>
            <?php if(count($salesQueue)>8): ?><span class="text-xs text-amber-500">+<?= count($salesQueue)-8 ?> more</span><?php endif; ?>
          </div>
        </div>
      </div>
    </div>
    <?php endif; ?>

    <!-- Invoice submission log -->
    <div class="flex items-center justify-between mb-3">
      <h3 class="font-bold text-slate-700 dark:text-slate-200 text-sm">Invoice Submission Log</h3>
      <span class="text-xs text-slate-400">Last 100 invoice submissions</span>
    </div>
    <div class="table-wrap">
      <table>
        <thead><tr><th>Receipt #</th><th>Business</th><th>KRA Invoice #</th><th>Status</th><th>Retries</th><th>Error</th><th>Submitted At</th><th></th></tr></thead>
        <tbody>
        <?php foreach ($invList as $inv): ?>
        <tr>
          <td><code class="text-xs font-mono"><?= e($inv['receipt_number']) ?></code></td>
          <td class="text-sm"><?= e($inv['bn'] ?? '—') ?></td>
          <td>
            <?php if ($inv['etims_rcpt_no']): ?>
            <code class="text-xs font-mono text-emerald-600 dark:text-emerald-400"><?= e($inv['etims_rcpt_no']) ?></code>
            <?php else: ?>
            <span class="text-slate-400 text-xs italic">—</span>
            <?php endif; ?>
          </td>
          <td><?= badge((string)($inv['etims_status'] ?? 'PENDING')) ?></td>
          <td class="text-xs text-slate-400 text-center"><?= (int)$inv['retry_count'] ?></td>
          <td class="text-xs text-red-400 max-w-[200px]">
            <?php if ($inv['error_message']): ?>
            <span title="<?= e($inv['error_message']) ?>" class="cursor-help"><?= e(mb_substr((string)$inv['error_message'],0,60)) ?><?= mb_strlen((string)$inv['error_message'])>60?'…':'' ?></span>
            <?php else: ?>—<?php endif; ?>
          </td>
          <td class="text-xs text-slate-400 whitespace-nowrap"><?= e($inv['submitted_at'] ?? '—') ?></td>
          <td>
            <?php if (in_array($inv['etims_status'],['FAILED','PENDING'],true) && (int)$inv['retry_count'] < 5 && $inv['business_id']): ?>
            <form method="post" class="inline">
              <input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
              <input type="hidden" name="action" value="retry_etims">
              <input type="hidden" name="business_id" value="<?= e($inv['business_id']) ?>">
              <button class="bg2 text-xs" title="Retry this business's pending invoices"><?= icon('refresh','w-3 h-3') ?></button>
            </form>
            <?php endif; ?>
          </td>
        </tr>
        <?php endforeach; ?>
        <?php if (empty($invList)): ?>
        <tr><td colspan="8"><div class="empty-state"><?= icon('etims','w-10 h-10 mx-auto mb-2') ?><p>No invoices submitted yet.</p><p class="text-xs mt-1">Invoices appear here after a sale syncs and eTIMS is initialized for the business.</p></div></td></tr>
        <?php endif; ?>
        </tbody>
      </table>
    </div>

    <!-- eTIMS Credentials Modal -->
    <dialog id="etimsModal" class="modal-backdrop">
      <div class="modal-box" style="max-width:500px">
        <div class="flex items-center justify-between mb-2">
          <div>
            <h3 class="text-lg font-bold" id="etimsModalTitle">eTIMS Credentials</h3>
            <p id="etimsBizName" class="text-sm text-slate-500 dark:text-slate-400 mt-0.5"></p>
          </div>
          <button type="button" onclick="document.getElementById('etimsModal').close()" class="text-slate-400 hover:text-slate-600 text-xl cursor-pointer">✕</button>
        </div>
        <div class="bg-blue-50 dark:bg-blue-900/20 border border-blue-200 dark:border-blue-800 rounded-lg p-3 mb-5 text-xs text-blue-800 dark:text-blue-300">
          <?= icon('shield','w-3.5 h-3.5 inline mr-1') ?>
          Enter this business's KRA credentials and click <strong>Save</strong>. Then click <strong>Init Device</strong> in the table to register with KRA.
        </div>
        <form method="post">
          <input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
          <input type="hidden" name="action" value="save_etims_creds">
          <input type="hidden" name="business_id" id="etimsBizId" value="">
          <div class="space-y-4">

            <!-- Business selector — shown when adding new, hidden when editing -->
            <div id="etimsBizRow">
              <label class="fl">Business *</label>
              <?php
                try { $allBizForEtims = q("SELECT id,name FROM businesses WHERE status='ACTIVE' ORDER BY name ASC"); }
                catch(Exception $e){ $allBizForEtims=[]; }
              ?>
              <select id="etimsBizSelect" class="fi"
                onchange="document.getElementById('etimsBizId').value=this.value;
                          document.getElementById('etimsBizName').textContent=this.options[this.selectedIndex].text">
                <option value="">— Select a business —</option>
                <?php foreach ($allBizForEtims as $bz): ?>
                <option value="<?= e($bz['id']) ?>"><?= e($bz['name']) ?></option>
                <?php endforeach; ?>
              </select>
              <?php if (empty($allBizForEtims)): ?>
              <p class="text-xs text-amber-500 mt-1">⚠ No businesses found. Issue a license first — a business is created automatically when you issue a license.</p>
              <?php else: ?>
              <p class="text-xs text-slate-400 mt-1"><?= count($allBizForEtims) ?> business<?= count($allBizForEtims)>1?'es':'' ?> available.</p>
              <?php endif; ?>
            </div>

            <div>
              <label class="fl">KRA PIN (TIN) *</label>
              <input type="text" name="tin_no" id="etimsTin" class="fi" placeholder="P051234567X" required
                oninput="this.value=this.value.toUpperCase()">
              <p class="text-xs text-slate-400 mt-1">The business's KRA PIN, e.g. P051234567X</p>
            </div>
            <div class="grid grid-cols-2 gap-4">
              <div>
                <label class="fl">Branch ID</label>
                <input type="text" name="bhf_id" id="etimsBhf" class="fi" placeholder="00" value="00" maxlength="10">
                <p class="text-xs text-slate-400 mt-1">Use <code>00</code> for main branch</p>
              </div>
              <div>
                <label class="fl">Environment</label>
                <select name="environment" id="etimsEnv" class="fi">
                  <option value="sandbox">🧪 Sandbox (testing)</option>
                  <option value="production">🔴 Production (live)</option>
                </select>
              </div>
            </div>
            <div>
              <label class="fl">Device Serial <span class="font-normal text-slate-400">(optional)</span></label>
              <input type="text" name="osdc_dvc_srl_no" id="etimsSrl" class="fi" placeholder="Auto-generated if left blank">
              <p class="text-xs text-slate-400 mt-1">Leave blank — a unique serial is generated automatically.</p>
            </div>
          </div>
          <button type="submit" class="bp w-full justify-center py-3 mt-6">
            <?= icon('shield','w-4 h-4') ?> Save Credentials
          </button>
        </form>
      </div>
    </dialog>

    <script>
    // Open modal in "add new" mode — business dropdown visible and blank
    function openAddEtims() {
      document.getElementById('etimsModalTitle').textContent = 'Add eTIMS Credentials';
      document.getElementById('etimsBizId').value  = '';
      document.getElementById('etimsBizName').textContent = '';
      document.getElementById('etimsTin').value    = '';
      document.getElementById('etimsBhf').value    = '00';
      document.getElementById('etimsEnv').value    = 'sandbox';
      document.getElementById('etimsSrl').value    = '';
      var bizRow = document.getElementById('etimsBizRow');
      var bizSel = document.getElementById('etimsBizSelect');
      if (bizRow) bizRow.style.display = '';
      if (bizSel) bizSel.value = '';
      document.getElementById('etimsModal').showModal();
    }
    // Open modal in "edit" mode — business pre-selected, dropdown hidden
    function editEtims(d) {
      document.getElementById('etimsModalTitle').textContent = 'Edit Credentials';
      document.getElementById('etimsBizId').value  = d.id;
      document.getElementById('etimsBizName').textContent = d.name;
      document.getElementById('etimsTin').value    = d.tin  || '';
      document.getElementById('etimsBhf').value    = d.bhf  || '00';
      document.getElementById('etimsEnv').value    = d.env  || 'sandbox';
      document.getElementById('etimsSrl').value    = d.srl  || '';
      var bizRow = document.getElementById('etimsBizRow');
      if (bizRow) bizRow.style.display = 'none';
      document.getElementById('etimsModal').showModal();
    }
    </script>
<?php endif; // end page routing ?>
    </div>
  </main>
</div>
<?php endif; // end auth layout ?>
<script>
// ── Toast system ───────────────────────────────────────────────────────────
// duration 0 = sticky (close button); [data-copy] elements get a Copy button
function showToast(message, type, duration) {
  type = type || 'info';
  duration = (duration === undefined) ? 5000 : duration;
  const container = document.getElementById('toast-container');
  if (!container) return;
  const toast = document.createElement('div');
  toast.className = 'toast toast-' + type;
  const icons = { success: '✓', warning: '⚠', error: '✕', info: 'ℹ' };
  toast.innerHTML = '<span style="font-weight:700;font-size:1rem">' + (icons[type] || 'ℹ') + '</span><span>' + message + '</span>';
  const copyEl = toast.querySelector('[data-copy]');
  if (copyEl) {
    const b = document.createElement('button');
    b.type = 'button'; b.className = 'bs'; b.textContent = 'Copy';
    b.onclick = () => navigator.clipboard.writeText(copyEl.textContent.trim()).then(() => { b.textContent = 'Copied'; });
    toast.appendChild(b);
  }
  if (!duration) {
    const x = document.createElement('button');
    x.type = 'button'; x.textContent = '✕'; x.style.cssText = 'margin-left:.25rem;font-weight:700;cursor:pointer';
    x.onclick = () => toast.remove();
    toast.appendChild(x);
  } else {
    setTimeout(() => { toast.classList.add('fade-out'); setTimeout(() => toast.remove(), 300); }, duration);
  }
  container.appendChild(toast);
}

// Auto-fire flash message from PHP
if (window.__flash) {
  const tMap = { s: 'success', w: 'warning', e: 'error' };
  showToast(window.__flash.m, tMap[window.__flash.t] || 'info', window.__flash.sticky ? 0 : 6000);
}

// ── Confirm dialogs (replaces native confirm()) ────────────────────────────
document.addEventListener('submit', function(e) {
  const form = e.target;
  if (form.tagName !== 'FORM' || !form.dataset.confirm) return;
  e.preventDefault();
  const msg = form.dataset.confirm;
  const container = document.getElementById('toast-container');
  if (!container) { form.removeAttribute('data-confirm'); form.submit(); return; }
  const toast = document.createElement('div');
  toast.className = 'toast toast-warning';
  const wrap = document.createElement('div');
  const txt = document.createElement('div');
  txt.style.marginBottom = '.5rem'; txt.textContent = msg;
  const row = document.createElement('div');
  row.style.cssText = 'display:flex;gap:.5rem';
  const yes = document.createElement('button');
  yes.type = 'button'; yes.className = 'bp'; yes.style.cssText = 'font-size:.75rem;padding:.3rem .8rem'; yes.textContent = 'Yes, proceed';
  const no = document.createElement('button');
  no.type = 'button'; no.className = 'bs'; no.style.cssText = 'font-size:.75rem;padding:.3rem .8rem'; no.textContent = 'Cancel';
  row.append(yes, no); wrap.append(txt, row); toast.appendChild(wrap);
  toast.style.maxWidth = '360px';
  container.appendChild(toast);
  yes.onclick = () => { toast.remove(); form.removeAttribute('data-confirm'); form.submit(); };
  no.onclick  = () => toast.remove();
});

// ── Custom duration on Issue License page ──────────────────────────────────
const cdays = document.getElementById('cdays');
if (cdays) cdays.addEventListener('input', () => {
  const custom = cdays.value !== '';
  document.querySelectorAll('[name=duration_days][type=radio]').forEach(r => { if (custom) r.checked = false; });
  if (!custom) { const d = document.querySelector('[name=duration_days][value="365"]'); if (d) d.checked = true; }
});

// ── Close <dialog> on backdrop click ───────────────────────────────────────
document.querySelectorAll('dialog.modal-backdrop').forEach(d =>
  d.addEventListener('click', ev => { if (ev.target === d) d.close(); }));

// ── Dark mode toggle ────────────────────────────────────────────────────────
(function() {
  const root = document.documentElement;
  const btn = document.getElementById('themeToggle');
  const sun = document.getElementById('iconSun');
  const moon = document.getElementById('iconMoon');
  function sync() {
    const dark = root.classList.contains('dark');
    if (sun) sun.classList.toggle('hidden', dark);
    if (moon) moon.classList.toggle('hidden', !dark);
  }
  sync();
  if (btn) btn.addEventListener('click', () => {
    root.classList.toggle('dark');
    localStorage.setItem('bf_theme', root.classList.contains('dark') ? 'dark' : 'light');
    sync();
  });
})();

// ── Dashboard auto-refresh (safe now: actions use Post/Redirect/Get) ───────
<?php if ($page === 'dashboard'): ?>
setTimeout(() => location.reload(), 60000);
<?php endif; ?>
</script>
</body>
</html>