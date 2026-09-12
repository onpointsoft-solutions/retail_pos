<?php
declare(strict_types=1);
/**
 * BizFlow POS — Super-Admin Dashboard
 * ======================================
 * Self-contained single-file admin panel.
 * Provides: Overview KPIs, License management (issue/renew/revoke/search),
 * Plan overview, Device activations, Trial accounts, System health.
 *
 * Does NOT modify any existing controller or route — all DB writes mirror
 * exactly what LicenseController already does.
 *
 * Access:      /public/admin/
 * Credentials: SA_USERNAME / SA_PASSWORD env vars (defaults below).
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

session_name('bizflow_sa');
session_set_cookie_params(['lifetime' => SA_SESSION_H * 3600, 'path' => '/', 'httponly' => true, 'samesite' => 'Lax']);
session_start();
if (empty($_SESSION['csrf'])) {
    $_SESSION['csrf'] = bin2hex(random_bytes(24));
}
$csrf = $_SESSION['csrf'];

/* ── Core helpers ─────────────────────────────────────────────────────────── */
function csrf_ok(): bool { return isset($_POST['_csrf']) && hash_equals($_SESSION['csrf'], $_POST['_csrf']); }
function logged_in(): bool { return !empty($_SESSION['sa_ok']) && ($_SESSION['sa_exp'] ?? 0) > time(); }
function require_auth(): void { if (!logged_in()) { header('Location: ?page=login'); exit; } }

function db(): PDO { return Database::getConnection(); }
function q(string $sql, array $p = []): array { $s = db()->prepare($sql); $s->execute($p); return $s->fetchAll(PDO::FETCH_ASSOC); }
function q1(string $sql, array $p = []): ?array { $r = q($sql, $p); return $r[0] ?? null; }
function qv(string $sql, array $p = []): mixed { $s = db()->prepare($sql); $s->execute($p); return $s->fetchColumn(); }

function gen_key(): string {
    $alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
    $parts = [];
    for ($g = 0; $g < 4; $g++) {
        $part = '';
        for ($i = 0; $i < 5; $i++) {
            $part .= $alphabet[random_int(0, strlen($alphabet) - 1)];
        }
        $parts[] = $part;
    }
    return 'BIZF-' . implode('-', $parts);
}

function flash(string $type, string $msg): void { $_SESSION['flash'] = ['t' => $type, 'm' => $msg]; }
function pop_flash(): ?array { $f = $_SESSION['flash'] ?? null; unset($_SESSION['flash']); return $f; }

/* ── POST handlers ────────────────────────────────────────────────────────── */
$act = $_POST['action'] ?? '';

if ($act === 'login' && !logged_in()) {
    if (trim($_POST['username'] ?? '') === SA_USERNAME && ($_POST['password'] ?? '') === SA_PASSWORD) {
        session_regenerate_id(true);
        $_SESSION['sa_ok'] = true;
        $_SESSION['sa_exp'] = time() + SA_SESSION_H * 3600;
        flash('s', 'Signed in successfully.');
        header('Location: ?page=dashboard'); exit;
    }
    flash('e', 'Invalid credentials.');
}

if ($act === 'logout') { session_destroy(); header('Location: ?page=login'); exit; }

if (logged_in() && csrf_ok()) {
    if ($act === 'issue_license') {
        $cn   = trim($_POST['customer_name'] ?? '');
        $ce   = trim($_POST['customer_email'] ?? '');
        $cp   = trim($_POST['customer_phone'] ?? '');
        $pc   = strtoupper(trim($_POST['plan_code'] ?? ''));
        $days = max(1, (int)($_POST['duration_days'] ?? 365));

        if ($cn && $pc) {
            $plan = q1('SELECT * FROM license_plans WHERE code=? AND active=1', [$pc]);
            if ($plan) {
                $raw  = gen_key();
                $hash = hash('sha256', $raw);
                $pfx  = substr($raw, 0, 9);
                $id   = bin2hex(random_bytes(18));
                $now  = gmdate('Y-m-d H:i:s');
                $exp  = gmdate('Y-m-d H:i:s', time() + $days * 86400);
                try {
                    db()->prepare(
                        'INSERT INTO licenses
                         (id, license_key_hash, key_prefix, plan_code, customer_name, customer_email,
                          customer_phone, status, max_devices, issued_at, expires_at, created_by)
                         VALUES (?,?,?,?,?,?,?,\'ACTIVE\',?,?,?,\'superadmin\')'
                    )->execute([$id, $hash, $pfx, $pc, $cn, $ce ?: null, $cp ?: null, $plan['max_devices'], $now, $exp]);
                    flash('s', "License issued. Key: <strong>{$raw}</strong> — copy this now, it won't be shown again.");
                } catch (Exception $e) {
                    flash('e', 'DB error: ' . $e->getMessage());
                }
            } else {
                flash('e', 'Plan not found.');
            }
        } else {
            flash('e', 'Customer name and plan are required.');
        }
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
        $d  = max(1, (int)($_POST['extend_days'] ?? 365));
        if ($id) {
            db()->prepare(
                "UPDATE licenses
                 SET expires_at = DATE_ADD(GREATEST(expires_at, UTC_TIMESTAMP()), INTERVAL ? DAY), status='ACTIVE'
                 WHERE id=?"
            )->execute([$d, $id]);
            flash('s', "Renewed by {$d} days.");
        }
    }

    if ($act === 'revoke_device') {
        $id = trim($_POST['activation_id'] ?? '');
        if ($id) { db()->prepare("UPDATE license_activations SET revoked_at=UTC_TIMESTAMP() WHERE id=?")->execute([$id]); flash('w', 'Device revoked.'); }
    }
}

/* ── Routing ──────────────────────────────────────────────────────────────── */
$page = $_GET['page'] ?? 'dashboard';
if (!logged_in() && $page !== 'login') $page = 'login';

/* ── Presentation helpers ────────────────────────────────────────────────── */

/** Inline stroke-icon set — replaces emoji for a cleaner, consistent look. */
function icon(string $name, string $class = 'w-5 h-5'): string {
    $paths = [
        'dashboard'  => 'M3 12l2-2m0 0l7-7 7 7M5 10v10a1 1 0 001 1h3m10-11l2 2m-2-2v10a1 1 0 01-1 1h-3m-6 0a1 1 0 001-1v-4a1 1 0 011-1h2a1 1 0 011 1v4a1 1 0 001 1m-6 0h6',
        'license'    => 'M15 7a2 2 0 012 2m4 0a6 6 0 01-7.743 5.743L11 17H9v2H7v2H4a1 1 0 01-1-1v-2.586a1 1 0 01.293-.707l5.964-5.964A6 6 0 1121 9z',
        'plus'       => 'M12 9v3m0 0v3m0-3h3m-3 0H9m12 0a9 9 0 11-18 0 9 9 0 0118 0z',
        'plans'      => 'M9 5H7a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2V7a2 2 0 00-2-2h-2M9 5a2 2 0 002 2h2a2 2 0 002-2M9 5a2 2 0 012-2h2a2 2 0 012 2',
        'devices'    => 'M9.75 17L9 20l-1 1h8l-1-1-.75-3M3 13h18M5 17h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z',
        'trials'     => 'M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z',
        'health'     => 'M9 19v-6a2 2 0 00-2-2H5a2 2 0 00-2 2v6a2 2 0 002 2h2a2 2 0 002-2zm0 0V9a2 2 0 012-2h2a2 2 0 012 2v10m-6 0a2 2 0 002 2h2a2 2 0 002-2m0 0V5a2 2 0 012-2h2a2 2 0 012 2v14a2 2 0 01-2 2h-2a2 2 0 01-2-2z',
        'key'        => 'M15 7a2 2 0 012 2m4 0a6 6 0 01-7.743 5.743L11 17H9v2H7v2H4a1 1 0 01-1-1v-2.586a1 1 0 01.293-.707l5.964-5.964A6 6 0 1121 9z',
        'check'      => 'M9 12l2 2 4-4m6 2a9 9 0 11-18 0 9 9 0 0118 0z',
        'monitor'    => 'M9.75 17L9 20l-1 1h8l-1-1-.75-3M3 13h18M5 17h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z',
        'clock'      => 'M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z',
        'warning'    => 'M12 9v3.75m-9.303 3.376c-.866 1.5.217 3.374 1.948 3.374h14.71c1.73 0 2.813-1.874 1.948-3.374L13.949 4.75c-.866-1.5-3.032-1.5-3.898 0L2.697 16.126zM12 15.75h.007v.008H12v-.008z',
        'x-circle'   => 'M9.75 9.75l4.5 4.5m0-4.5l-4.5 4.5M12 21a9 9 0 100-18 9 9 0 000 18z',
        'ban'        => 'M18.364 18.364A9 9 0 105.636 5.636a9 9 0 0012.728 12.728zM5.636 5.636l12.728 12.728',
        'flask'      => 'M9.75 3.104v5.714a2.25 2.25 0 01-.659 1.591L5.106 14.4c-1.298 1.298-.378 3.5 1.453 3.5h10.882c1.831 0 2.751-2.202 1.453-3.5l-3.985-3.985a2.25 2.25 0 01-.659-1.591V3.104M9.75 3.104h4.5M9.75 3.104h4.5',
        'heart'      => 'M21 8.25c0-2.485-2.099-4.5-4.688-4.5-1.935 0-3.597 1.126-4.312 2.733-.715-1.607-2.377-2.733-4.313-2.733C5.1 3.75 3 5.765 3 8.25c0 7.22 9 12 9 12s9-4.78 9-12z',
        'sun'        => 'M12 3v2.25m6.364.386-1.591 1.591M21 12h-2.25m-.386 6.364-1.591-1.591M12 18.75V21m-6.364-.386 1.591-1.591M3 12h2.25m.386-6.364 1.591 1.591M15 12a3 3 0 11-6 0 3 3 0 016 0z',
        'moon'       => 'M21.752 15.002A9.72 9.72 0 0118 15.75c-5.385 0-9.75-4.365-9.75-9.75 0-1.33.266-2.597.748-3.752A9.753 9.753 0 003 11.25C3 16.635 7.365 21 12.75 21a9.753 9.753 0 009.002-5.998z',
        'logout'     => 'M15.75 9V5.25A2.25 2.25 0 0013.5 3h-6a2.25 2.25 0 00-2.25 2.25v13.5A2.25 2.25 0 007.5 21h6a2.25 2.25 0 002.25-2.25V15m3 0-3-3m0 0-3 3m3-3H9',
        'chevron-r'  => 'M8.25 4.5l7.5 7.5-7.5 7.5',
        'search'     => 'M21 21l-5.197-5.197m0 0A7.5 7.5 0 105.196 5.196a7.5 7.5 0 0010.607 10.607z',
        'shield'     => 'M9 12.75L11.25 15 15 9.75m-3-7.036A11.959 11.959 0 013.598 6 11.99 11.99 0 003 9.749c0 5.592 3.824 10.29 9 11.623 5.176-1.332 9-6.03 9-11.622 0-1.31-.21-2.571-.598-3.751h-.152c-3.196 0-6.1-1.248-8.25-3.285z',
    ];
    $d = $paths[$name] ?? $paths['dashboard'];
    return "<svg class=\"{$class}\" fill=\"none\" stroke=\"currentColor\" viewBox=\"0 0 24 24\"><path stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"1.75\" d=\"{$d}\"/></svg>";
}

function badge(string $s): string {
    $map = [
        'ACTIVE'  => 'bg-emerald-50 text-emerald-700 dark:bg-emerald-500/10 dark:text-emerald-400 ring-1 ring-emerald-600/10 dark:ring-emerald-400/20',
        'REVOKED' => 'bg-red-50 text-red-700 dark:bg-red-500/10 dark:text-red-400 ring-1 ring-red-600/10 dark:ring-red-400/20',
        'EXPIRED' => 'bg-amber-50 text-amber-700 dark:bg-amber-500/10 dark:text-amber-400 ring-1 ring-amber-600/10 dark:ring-amber-400/20',
        'TRIAL'   => 'bg-blue-50 text-blue-700 dark:bg-blue-500/10 dark:text-blue-400 ring-1 ring-blue-600/10 dark:ring-blue-400/20',
    ];
    $c = $map[$s] ?? 'bg-slate-100 text-slate-500 dark:bg-slate-700 dark:text-slate-300';
    return "<span class='inline-flex px-2 py-0.5 rounded-full text-[11px] font-semibold {$c}'>{$s}</span>";
}

function pbadge(string $c): string {
    $map = [
        'STARTER'    => 'bg-slate-100 text-slate-600 dark:bg-slate-700 dark:text-slate-300 ring-1 ring-slate-500/10',
        'BUSINESS'   => 'bg-blue-50 text-blue-700 dark:bg-blue-500/10 dark:text-blue-400 ring-1 ring-blue-600/10',
        'ENTERPRISE' => 'bg-violet-50 text-violet-700 dark:bg-violet-500/10 dark:text-violet-400 ring-1 ring-violet-600/10',
    ];
    $cls = $map[$c] ?? 'bg-gray-100 text-gray-600 dark:bg-slate-700 dark:text-slate-300';
    return "<span class='inline-flex px-2 py-0.5 rounded-full text-[11px] font-semibold {$cls}'>{$c}</span>";
}

function daysLeft(string $exp): string {
    $d = (int)ceil((strtotime($exp . ' UTC') - time()) / 86400);
    if ($d < 0)  return "<span class='text-red-600 dark:text-red-400 font-semibold text-xs'>Expired {$d}d</span>";
    if ($d <= 7)  return "<span class='text-amber-600 dark:text-amber-400 font-semibold text-xs'>{$d}d left</span>";
    if ($d <= 30) return "<span class='text-yellow-600 dark:text-yellow-400 text-xs'>{$d}d left</span>";
    return "<span class='text-emerald-600 dark:text-emerald-400 text-xs'>{$d}d left</span>";
}

/** Small KPI stat card used on the dashboard. */
function statCard(string $iconName, string $label, string|int $value, string $tint = 'blue'): string {
    $tints = [
        'blue'    => 'bg-blue-50 text-blue-600 dark:bg-blue-500/10 dark:text-blue-400',
        'emerald' => 'bg-emerald-50 text-emerald-600 dark:bg-emerald-500/10 dark:text-emerald-400',
        'violet'  => 'bg-violet-50 text-violet-600 dark:bg-violet-500/10 dark:text-violet-400',
        'amber'   => 'bg-amber-50 text-amber-600 dark:bg-amber-500/10 dark:text-amber-400',
        'red'     => 'bg-red-50 text-red-600 dark:bg-red-500/10 dark:text-red-400',
        'slate'   => 'bg-slate-100 text-slate-600 dark:bg-slate-700 dark:text-slate-300',
    ];
    $t = $tints[$tint] ?? $tints['blue'];
    $val = is_numeric($value) ? number_format((float)$value) : htmlspecialchars((string)$value);
    return "
    <div class='card flex items-center gap-4'>
        <div class='w-11 h-11 {$t} rounded-xl flex items-center justify-center flex-shrink-0'>" . icon($iconName, 'w-5 h-5') . "</div>
        <div><div class='text-2xl font-bold text-slate-800 dark:text-slate-100 tabular-nums'>{$val}</div><div class='text-xs text-slate-500 dark:text-slate-400'>{$label}</div></div>
    </div>";
}

$flash = pop_flash();
?>
<!DOCTYPE html>
<html lang="en" class="h-full">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>BizFlow · Super Admin</title>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link href="https://fonts.googleapis.com/css2?family=Inter:wght@400;500;600;700;800&family=JetBrains+Mono:wght@400;500&display=swap" rel="stylesheet">
<script src="https://cdn.tailwindcss.com"></script>
<script>
  tailwind.config = {
    darkMode: 'class',
    theme: {
      extend: {
        fontFamily: { sans: ['Inter', 'system-ui', 'sans-serif'], mono: ['JetBrains Mono', 'monospace'] },
        colors: { navy: { 900: '#0b1120', 800: '#111827', 700: '#1f2937' } },
      },
    },
  };
</script>
<script>
  // Apply saved theme before paint to avoid flash-of-wrong-theme.
  if (localStorage.getItem('bf_theme') === 'dark' ||
      (!localStorage.getItem('bf_theme') && matchMedia('(prefers-color-scheme: dark)').matches)) {
    document.documentElement.classList.add('dark');
  }
</script>
<style>
  body { font-family: 'Inter', system-ui, sans-serif; }
  .sl { display:flex; align-items:center; gap:.7rem; padding:.6rem .9rem; border-radius:.65rem; font-size:.84rem; font-weight:500;
        color:#94a3b8; transition:all .15s ease; }
  .sl:hover { background:rgba(255,255,255,.06); color:#fff; }
  .sl.on { background:#2563eb; color:#fff; box-shadow:0 1px 2px rgba(0,0,0,.2); }
  .fi { width:100%; border:1px solid #e2e8f0; border-radius:.6rem; padding:.55rem .8rem; font-size:.85rem; background:#fff; color:#0f172a; }
  .fi:focus { outline:none; box-shadow:0 0 0 3px rgba(37,99,235,.18); border-color:#2563eb; }
  .dark .fi { background:#1e293b; border-color:#334155; color:#e2e8f0; }
  .fl { display:block; font-size:.72rem; font-weight:600; color:#64748b; margin-bottom:.3rem; text-transform:uppercase; letter-spacing:.03em; }
  .dark .fl { color:#94a3b8; }
  .bp { background:#2563eb; color:#fff; padding:.55rem 1.1rem; border-radius:.6rem; font-size:.83rem; font-weight:600;
        display:inline-flex; align-items:center; gap:.4rem; transition:background .15s ease; }
  .bp:hover { background:#1d4ed8; }
  .bs { background:#f1f5f9; color:#334155; padding:.4rem .8rem; border-radius:.55rem; font-size:.76rem; font-weight:500; transition:background .15s ease; }
  .bs:hover { background:#e2e8f0; }
  .dark .bs { background:#1e293b; color:#cbd5e1; }
  .dark .bs:hover { background:#334155; }
  .bd { background:#fef2f2; color:#b91c1c; padding:.35rem .7rem; border-radius:.55rem; font-size:.74rem; font-weight:600; transition:background .15s ease; }
  .bd:hover { background:#fee2e2; }
  .dark .bd { background:rgba(239,68,68,.1); color:#f87171; }
  .bg { background:#ecfdf5; color:#047857; padding:.35rem .7rem; border-radius:.55rem; font-size:.74rem; font-weight:600; transition:background .15s ease; }
  .bg:hover { background:#d1fae5; }
  .dark .bg { background:rgba(16,185,129,.1); color:#34d399; }
  table thead th { padding:.7rem 1rem; font-size:.68rem; font-weight:700; color:#94a3b8; text-transform:uppercase; letter-spacing:.04em;
                   text-align:left; background:#f8fafc; }
  .dark table thead th { background:#0f172a; color:#64748b; }
  table tbody td { padding:.7rem 1rem; font-size:.84rem; color:#334155; border-top:1px solid #f1f5f9; }
  .dark table tbody td { color:#cbd5e1; border-color:#1e293b; }
  table tbody tr:hover td { background:rgba(148,163,184,.06); }
  .card { background:#fff; border-radius:1rem; border:1px solid #e2e8f0; box-shadow:0 1px 2px rgba(15,23,42,.04); padding:1.25rem; }
  .dark .card { background:#111827; border-color:#1f2937; }
  ::selection { background:#bfdbfe; }
</style>
</head>
<body class="h-full bg-slate-50 dark:bg-navy-900 transition-colors">

<?php if ($page === 'login'): ?>
<div class="min-h-screen flex items-center justify-center bg-gradient-to-br from-slate-900 via-slate-900 to-blue-950 px-4">
  <div class="bg-white dark:bg-navy-800 rounded-2xl shadow-2xl w-full max-w-md p-8 border border-white/5">
    <div class="text-center mb-8">
      <div class="inline-flex items-center justify-center w-14 h-14 bg-blue-600 rounded-2xl mb-4 shadow-lg shadow-blue-600/30">
        <?= icon('shield', 'w-7 h-7 text-white') ?>
      </div>
      <h1 class="text-2xl font-extrabold text-slate-800 dark:text-white tracking-tight">BizFlow POS</h1>
      <p class="text-slate-500 dark:text-slate-400 text-sm mt-1">Super Administrator Portal</p>
    </div>
    <?php if ($flash): ?>
    <div class="mb-4 px-4 py-3 rounded-xl <?= $flash['t'] === 's' ? 'bg-emerald-50 text-emerald-700 border-emerald-200' : 'bg-red-50 text-red-700 border-red-200' ?> text-sm border">
      <?= $flash['m'] ?>
    </div>
    <?php endif; ?>
    <form method="post" class="space-y-4">
      <input type="hidden" name="_csrf" value="<?= htmlspecialchars($csrf) ?>">
      <input type="hidden" name="action" value="login">
      <div>
        <label class="fl">Username</label>
        <input name="username" type="text" class="fi" placeholder="superadmin" autocomplete="username" required autofocus>
      </div>
      <div>
        <label class="fl">Password</label>
        <input name="password" type="password" class="fi" placeholder="••••••••" autocomplete="current-password" required>
      </div>
      <button type="submit" class="bp w-full justify-center py-3 text-base">Sign In <?= icon('chevron-r', 'w-4 h-4') ?></button>
    </form>
    <p class="text-center text-xs text-slate-400 dark:text-slate-600 mt-6">BizFlow POS Admin · <?= APP_VERSION ?></p>
  </div>
</div>

<?php else:
require_auth();

$nav = [
    ['dashboard', 'Dashboard',      'dashboard'],
    ['licenses',  'Licenses',       'license'],
    ['issue',     'Issue License',  'plus'],
    ['plans',     'Plans & Pricing','plans'],
    ['devices',   'Active Devices', 'devices'],
    ['trials',    'Trial Accounts', 'trials'],
    ['health',    'System Health',  'health'],
];

$titles = [
    'dashboard' => 'Dashboard', 'licenses' => 'Licenses', 'issue' => 'Issue License',
    'plans' => 'Plans & Pricing', 'devices' => 'Active Devices', 'trials' => 'Trial Accounts',
    'health' => 'System Health',
];
?>
<div class="flex h-screen overflow-hidden">
  <!-- Sidebar -->
  <aside class="w-60 bg-slate-900 dark:bg-navy-900 flex flex-col flex-shrink-0 border-r border-white/5">
    <div class="px-5 py-5 border-b border-white/5">
      <div class="flex items-center gap-3">
        <div class="w-9 h-9 bg-blue-600 rounded-xl flex items-center justify-center shadow-lg shadow-blue-600/20">
          <?= icon('shield', 'w-5 h-5 text-white') ?>
        </div>
        <div>
          <div class="text-white font-bold text-sm leading-none">BizFlow POS</div>
          <div class="text-slate-400 text-xs mt-1">Super Admin</div>
        </div>
      </div>
    </div>
    <nav class="flex-1 px-3 py-4 space-y-0.5 overflow-y-auto">
      <?php foreach ($nav as [$pg, $lbl, $ic]): ?>
      <a href="?page=<?= $pg ?>" class="sl <?= $page === $pg ? 'on' : '' ?>">
        <?= icon($ic, 'w-4 h-4 flex-shrink-0') ?>
        <?= $lbl ?>
      </a>
      <?php endforeach; ?>
    </nav>
    <div class="px-4 py-3 border-t border-white/5">
      <div class="text-xs text-slate-400 mb-2">Signed in as <strong class="text-slate-200"><?= SA_USERNAME ?></strong></div>
      <form method="post">
        <input type="hidden" name="action" value="logout">
        <input type="hidden" name="_csrf" value="<?= htmlspecialchars($csrf) ?>">
        <button class="flex items-center gap-1.5 text-xs text-slate-400 hover:text-red-400 transition-colors">
          <?= icon('logout', 'w-3.5 h-3.5') ?> Sign out
        </button>
      </form>
    </div>
  </aside>

  <!-- Main -->
  <main class="flex-1 overflow-y-auto">
    <header class="bg-white/80 dark:bg-navy-800/80 backdrop-blur border-b border-slate-200 dark:border-slate-800 px-8 py-4 flex items-center justify-between sticky top-0 z-10">
      <h2 class="font-bold text-slate-800 dark:text-slate-100 text-lg"><?= $titles[$page] ?? 'Admin' ?></h2>
      <div class="flex items-center gap-4">
        <span class="text-xs text-slate-400 dark:text-slate-500 flex items-center gap-2">
          <span class="w-2 h-2 bg-emerald-400 rounded-full animate-pulse"></span>
          <?= date('D d M Y H:i') ?> UTC
        </span>
        <button id="themeToggle" type="button" class="w-8 h-8 rounded-lg flex items-center justify-center text-slate-400 hover:text-slate-700 dark:hover:text-slate-200 hover:bg-slate-100 dark:hover:bg-slate-800 transition-colors" aria-label="Toggle dark mode">
          <span id="iconSun"><?= icon('sun', 'w-4 h-4') ?></span>
          <span id="iconMoon" class="hidden"><?= icon('moon', 'w-4 h-4') ?></span>
        </button>
      </div>
    </header>

    <?php if ($flash): ?>
    <div class="mx-8 mt-4 px-4 py-3 rounded-xl text-sm flex items-start gap-2 border
      <?= $flash['t'] === 's' ? 'bg-emerald-50 text-emerald-800 border-emerald-200 dark:bg-emerald-500/10 dark:text-emerald-300 dark:border-emerald-500/20'
        : ($flash['t'] === 'w' ? 'bg-amber-50 text-amber-800 border-amber-200 dark:bg-amber-500/10 dark:text-amber-300 dark:border-amber-500/20'
        : 'bg-red-50 text-red-800 border-red-200 dark:bg-red-500/10 dark:text-red-300 dark:border-red-500/20') ?>">
      <?= icon($flash['t'] === 's' ? 'check' : ($flash['t'] === 'w' ? 'warning' : 'x-circle'), 'w-4 h-4 flex-shrink-0 mt-0.5') ?>
      <span><?= $flash['m'] ?></span>
    </div>
    <?php endif; ?>

    <div class="px-8 py-6">

    <?php
    /* ════════════════════════════════════════════════════════════
       DASHBOARD
    ════════════════════════════════════════════════════════════ */
    if ($page === 'dashboard'):
        $s = [
            'total'      => (int)qv("SELECT COUNT(*) FROM licenses"),
            'active'     => (int)qv("SELECT COUNT(*) FROM licenses WHERE status='ACTIVE'"),
            'expiring'   => (int)qv("SELECT COUNT(*) FROM licenses WHERE status='ACTIVE' AND expires_at BETWEEN UTC_TIMESTAMP() AND DATE_ADD(UTC_TIMESTAMP(), INTERVAL 30 DAY)"),
            'expired'    => (int)qv("SELECT COUNT(*) FROM licenses WHERE status='ACTIVE' AND expires_at < UTC_TIMESTAMP()"),
            'revoked'    => (int)qv("SELECT COUNT(*) FROM licenses WHERE status='REVOKED'"),
            'devices'    => (int)qv("SELECT COUNT(*) FROM license_activations WHERE revoked_at IS NULL"),
            'trials_all' => (int)qv("SELECT COUNT(*) FROM license_trials"),
            'trials_act' => (int)qv("SELECT COUNT(*) FROM license_trials WHERE expires_at > UTC_TIMESTAMP()"),
        ];
    ?>
    <div class="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-5">
        <?= statCard('key', 'Total Licenses', $s['total'], 'blue') ?>
        <?= statCard('check', 'Active', $s['active'], 'emerald') ?>
        <?= statCard('monitor', 'Active Devices', $s['devices'], 'violet') ?>
        <?= statCard('flask', 'Active Trials', $s['trials_act'], 'amber') ?>
    </div>
    <div class="grid grid-cols-2 lg:grid-cols-4 gap-4 mb-8">
        <?= statCard('warning', 'Expiring (30d)', $s['expiring'], 'amber') ?>
        <?= statCard('x-circle', 'Overdue', $s['expired'], 'red') ?>
        <?= statCard('ban', 'Revoked', $s['revoked'], 'red') ?>
        <?= statCard('flask', 'Total Trials', $s['trials_all'], 'slate') ?>
    </div>

    <div class="grid grid-cols-1 lg:grid-cols-3 gap-6">
      <div class="card">
        <h3 class="font-bold text-slate-700 dark:text-slate-200 mb-4 text-sm">License Plans</h3>
        <?php $plans = q("SELECT * FROM license_plans WHERE active=1 ORDER BY display_order"); $mrr = 0;
        foreach ($plans as $pl):
            $cnt = (int)qv("SELECT COUNT(*) FROM licenses WHERE plan_code=? AND status='ACTIVE'", [$pl['code']]);
            $mrr += $cnt * $pl['monthly_price'];
        ?>
        <div class="flex items-center justify-between mb-3">
          <div>
            <?= pbadge($pl['code']) ?>
            <div class="text-xs text-slate-400 dark:text-slate-500 mt-0.5">KES <?= number_format($pl['monthly_price']) ?>/mo · <?= $pl['max_devices'] ?> device<?= $pl['max_devices'] > 1 ? 's' : '' ?></div>
          </div>
          <span class="text-lg font-bold text-slate-700 dark:text-slate-200"><?= $cnt ?></span>
        </div>
        <?php endforeach; ?>
        <div class="mt-3 pt-3 border-t border-slate-100 dark:border-slate-800">
          <div class="text-xs text-slate-400 dark:text-slate-500">Est. MRR</div>
          <div class="text-xl font-bold text-emerald-600 dark:text-emerald-400">KES <?= number_format($mrr) ?></div>
        </div>
      </div>

      <div class="lg:col-span-2 card">
        <div class="flex items-center justify-between mb-4">
          <h3 class="font-bold text-slate-700 dark:text-slate-200 text-sm">Recent Licenses</h3>
          <a href="?page=licenses" class="text-xs text-blue-600 dark:text-blue-400 hover:underline">View all →</a>
        </div>
        <div class="overflow-x-auto -mx-5">
          <table class="w-full">
            <thead><tr><th>Customer</th><th>Plan</th><th>Status</th><th>Expires</th></tr></thead>
            <tbody>
            <?php foreach (q("SELECT l.*, p.name AS pn FROM licenses l JOIN license_plans p ON p.code=l.plan_code ORDER BY l.created_at DESC LIMIT 8") as $lic): ?>
            <tr>
              <td>
                <div class="font-medium text-slate-800 dark:text-slate-100"><?= htmlspecialchars($lic['customer_name']) ?></div>
                <div class="text-xs text-slate-400"><?= htmlspecialchars($lic['customer_email'] ?? '') ?></div>
              </td>
              <td><?= pbadge($lic['plan_code']) ?></td>
              <td><?= badge($lic['status']) ?></td>
              <td><?= daysLeft($lic['expires_at']) ?><div class="text-xs text-slate-400"><?= substr($lic['expires_at'], 0, 10) ?></div></td>
            </tr>
            <?php endforeach; ?>
            </tbody>
          </table>
        </div>
      </div>
    </div>

    <?php
    /* ════════════════════════════════════════════════════════════
       LICENSES
    ════════════════════════════════════════════════════════════ */
    elseif ($page === 'licenses'):
        $sq = trim($_GET['q'] ?? ''); $ss = $_GET['status'] ?? '';
        $lp = max(1, (int)($_GET['lp'] ?? 1)); $lpp = 20;
        $wh = []; $bn = [];
        if ($sq) { $wh[] = '(l.customer_name LIKE ? OR l.customer_email LIKE ? OR l.key_prefix LIKE ?)'; $like = "%{$sq}%"; $bn = array_merge($bn, [$like, $like, $like]); }
        if ($ss) { $wh[] = 'l.status=?'; $bn[] = $ss; }
        $ws  = $wh ? 'WHERE ' . implode(' AND ', $wh) : '';
        $tot = (int)qv("SELECT COUNT(*) FROM licenses l {$ws}", $bn);
        $off = ($lp - 1) * $lpp;
        $lics = q("SELECT l.*, p.name AS pn FROM licenses l JOIN license_plans p ON p.code=l.plan_code {$ws} ORDER BY l.created_at DESC LIMIT {$lpp} OFFSET {$off}", $bn);
        $tp  = (int)ceil($tot / $lpp);
    ?>
    <form method="get" class="flex flex-wrap gap-3 mb-6 items-center">
      <input type="hidden" name="page" value="licenses">
      <div class="relative">
        <?= icon('search', 'w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-slate-400') ?>
        <input type="text" name="q" value="<?= htmlspecialchars($sq) ?>" placeholder="Search name, email, key prefix…" class="fi max-w-xs pl-9">
      </div>
      <select name="status" class="fi w-auto">
        <option value="">All statuses</option>
        <?php foreach (['ACTIVE', 'REVOKED', 'EXPIRED'] as $sv): ?>
        <option value="<?= $sv ?>" <?= $ss === $sv ? 'selected' : '' ?>><?= $sv ?></option>
        <?php endforeach; ?>
      </select>
      <button type="submit" class="bp">Search</button>
      <?php if ($sq || $ss): ?><a href="?page=licenses" class="bs">Clear</a><?php endif; ?>
      <a href="?page=issue" class="bp ml-auto"><?= icon('plus', 'w-4 h-4') ?> Issue New</a>
    </form>

    <div class="bg-white dark:bg-navy-800 rounded-xl border border-slate-200 dark:border-slate-800 shadow-sm overflow-hidden">
      <table class="w-full">
        <thead><tr><th>Key</th><th>Customer</th><th>Plan</th><th>Status</th><th>Devices</th><th>Expires</th><th>Actions</th></tr></thead>
        <tbody>
        <?php foreach ($lics as $lic):
            $dc = (int)qv("SELECT COUNT(*) FROM license_activations WHERE license_id=? AND revoked_at IS NULL", [$lic['id']]);
        ?>
        <tr>
          <td><code class="bg-slate-100 dark:bg-slate-800 px-1.5 py-0.5 rounded text-xs font-mono"><?= htmlspecialchars($lic['key_prefix']) ?>…</code></td>
          <td>
            <div class="font-medium text-slate-800 dark:text-slate-100"><?= htmlspecialchars($lic['customer_name']) ?></div>
            <div class="text-xs text-slate-400"><?= htmlspecialchars($lic['customer_email'] ?? '') ?></div>
            <?php if ($lic['customer_phone']): ?><div class="text-xs text-slate-400"><?= htmlspecialchars($lic['customer_phone']) ?></div><?php endif; ?>
          </td>
          <td><?= pbadge($lic['plan_code']) ?></td>
          <td><?= badge($lic['status']) ?></td>
          <td>
            <span class="text-sm"><?= $dc ?>/<?= $lic['max_devices'] ?></span>
            <div class="w-16 bg-slate-200 dark:bg-slate-700 rounded-full h-1 mt-1">
              <div class="bg-blue-500 h-1 rounded-full" style="width:<?= min(100, $lic['max_devices'] > 0 ? round($dc / $lic['max_devices'] * 100) : 0) ?>%"></div>
            </div>
          </td>
          <td><?= daysLeft($lic['expires_at']) ?><div class="text-xs text-slate-400"><?= substr($lic['expires_at'], 0, 10) ?></div></td>
          <td>
            <div class="flex gap-1 flex-wrap">
              <form method="post" class="inline" onsubmit="return confirm('Renew 1 year?')">
                <input type="hidden" name="_csrf" value="<?= htmlspecialchars($csrf) ?>">
                <input type="hidden" name="action" value="renew_license">
                <input type="hidden" name="license_id" value="<?= $lic['id'] ?>">
                <input type="hidden" name="extend_days" value="365">
                <button class="bg">+1yr</button>
              </form>
              <?php if ($lic['status'] === 'ACTIVE'): ?>
              <form method="post" class="inline" onsubmit="return confirm('Revoke this license?')">
                <input type="hidden" name="_csrf" value="<?= htmlspecialchars($csrf) ?>">
                <input type="hidden" name="action" value="revoke_license">
                <input type="hidden" name="license_id" value="<?= $lic['id'] ?>">
                <button class="bd">Revoke</button>
              </form>
              <?php else: ?>
              <form method="post" class="inline">
                <input type="hidden" name="_csrf" value="<?= htmlspecialchars($csrf) ?>">
                <input type="hidden" name="action" value="activate_license">
                <input type="hidden" name="license_id" value="<?= $lic['id'] ?>">
                <button class="bg">Restore</button>
              </form>
              <?php endif; ?>
              <a href="?page=licenses&detail=<?= urlencode($lic['id']) ?>&lp=<?= $lp ?>&q=<?= urlencode($sq) ?>&status=<?= $ss ?>" class="bs text-xs">Details</a>
            </div>
          </td>
        </tr>
        <?php endforeach; ?>
        <?php if (empty($lics)): ?>
        <tr><td colspan="7" class="text-center py-14 text-slate-400">
          <?= icon('license', 'w-8 h-8 mx-auto mb-2 opacity-40') ?>
          No licenses found.
        </td></tr>
        <?php endif; ?>
        </tbody>
      </table>
      <?php if ($tp > 1): ?>
      <div class="px-4 py-3 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between text-sm">
        <span class="text-slate-500 dark:text-slate-400">Page <?= $lp ?> / <?= $tp ?> (<?= $tot ?> total)</span>
        <div class="flex gap-2">
          <?php if ($lp > 1): ?><a href="?page=licenses&lp=<?= $lp - 1 ?>&q=<?= urlencode($sq) ?>&status=<?= $ss ?>" class="bs">← Prev</a><?php endif; ?>
          <?php if ($lp < $tp): ?><a href="?page=licenses&lp=<?= $lp + 1 ?>&q=<?= urlencode($sq) ?>&status=<?= $ss ?>" class="bs">Next →</a><?php endif; ?>
        </div>
      </div>
      <?php endif; ?>
    </div>

    <?php
    $did = $_GET['detail'] ?? null;
    if ($did):
        $det = q1("SELECT l.*, p.name AS pn, p.monthly_price, p.annual_price FROM licenses l JOIN license_plans p ON p.code=l.plan_code WHERE l.id=?", [$did]);
        if ($det):
            $acts = q("SELECT * FROM license_activations WHERE license_id=? ORDER BY activated_at DESC", [$det['id']]);
    ?>
    <div class="mt-6 card">
      <div class="flex items-start justify-between mb-6">
        <div>
          <h3 class="text-lg font-bold text-slate-800 dark:text-slate-100"><?= htmlspecialchars($det['customer_name']) ?></h3>
          <div class="text-sm text-slate-500 dark:text-slate-400"><?= htmlspecialchars($det['customer_email'] ?? '') ?> · <?= htmlspecialchars($det['customer_phone'] ?? '') ?></div>
        </div>
        <div class="text-right">
          <?= badge($det['status']) ?>
          <div class="text-xs text-slate-400 mt-1">Issued: <?= substr($det['issued_at'], 0, 10) ?></div>
        </div>
      </div>
      <div class="grid grid-cols-2 md:grid-cols-4 gap-4 mb-5">
        <?php foreach ([['Plan', $det['pn']], ['Key prefix', $det['key_prefix'] . '…'], ['Max devices', $det['max_devices']], ['Expires', substr($det['expires_at'], 0, 10)]] as [$l, $v]): ?>
        <div class="bg-slate-50 dark:bg-slate-800/60 rounded-lg p-3">
          <div class="text-xs text-slate-400">eu<?= $l ?></div>
          <div class="font-semibold text-slate-800 dark:text-slate-100"><?= htmlspecialchars((string)$v) ?></div>
        </div>
        <?php endforeach; ?>
      </div>
      <details class="mb-4">
        <summary class="cursor-pointer text-sm text-blue-600 dark:text-blue-400 font-medium">Custom renewal</summary>
        <form method="post" class="flex gap-3 mt-2">
          <input type="hidden" name="_csrf" value="<?= htmlspecialchars($csrf) ?>">
          <input type="hidden" name="action" value="renew_license">
          <input type="hidden" name="license_id" value="<?= $det['id'] ?>">
          <input type="number" name="extend_days" value="365" min="1" max="3650" class="fi w-32">
          <span class="text-sm self-center text-slate-600 dark:text-slate-400">days</span>
          <button type="submit" class="bp">Renew</button>
        </form>
      </details>
      <h4 class="font-semibold text-slate-700 dark:text-slate-200 text-sm mb-3">Devices (<?= count($acts) ?>)</h4>
      <?php if ($acts): ?>
      <table class="w-full mb-2">
        <thead><tr><th>Machine ID</th><th>Store</th><th>Version</th><th>Last Seen</th><th>Status</th><th></th></tr></thead>
        <tbody>
        <?php foreach ($acts as $a): ?>
        <tr>
          <td><code class="text-xs font-mono"><?= substr($a['machine_id'], 0, 14) ?>…</code></td>
          <td><?= htmlspecialchars($a['store_name'] ?? '—') ?></td>
          <td class="text-xs"><?= htmlspecialchars($a['app_version'] ?? '—') ?></td>
          <td class="text-xs"><?= $a['last_seen_at'] ?></td>
          <td><?= $a['revoked_at'] ? "<span class='text-red-500 dark:text-red-400 text-xs'>Revoked</span>" : "<span class='text-emerald-600 dark:text-emerald-400 text-xs font-bold'>Active</span>" ?></td>
          <td>
            <?php if (!$a['revoked_at']): ?>
            <form method="post" class="inline" onsubmit="return confirm('Revoke device?')">
              <input type="hidden" name="_csrf" value="<?= htmlspecialchars($csrf) ?>">
              <input type="hidden" name="action" value="revoke_device">
              <input type="hidden" name="activation_id" value="<?= $a['id'] ?>">
              <button class="bd">Revoke</button>
            </form>
            <?php endif; ?>
          </td>
        </tr>
        <?php endforeach; ?>
        </tbody>
      </table>
      <?php else: ?>
      <p class="text-sm text-slate-400">No devices yet.</p>
      <?php endif; ?>
    </div>
    <?php endif; endif; ?>

    <?php
    /* ════════════════════════════════════════════════════════════
       ISSUE LICENSE
    ════════════════════════════════════════════════════════════ */
    elseif ($page === 'issue'):
        $plans = q("SELECT * FROM license_plans WHERE active=1 ORDER BY display_order");
    ?>
    <div class="max-w-2xl">
      <p class="text-slate-500 dark:text-slate-400 text-sm mb-6">Generate a new license key. The raw key is shown <strong>only once</strong> — copy it immediately.</p>
      <div class="card">
        <form method="post">
          <input type="hidden" name="_csrf" value="<?= htmlspecialchars($csrf) ?>">
          <input type="hidden" name="action" value="issue_license">
          <div class="grid grid-cols-1 md:grid-cols-2 gap-5 mb-5">
            <div><label class="fl">Customer Name *</label><input type="text" name="customer_name" class="fi" required placeholder="e.g. Nairobi General Store"></div>
            <div><label class="fl">Customer Email</label><input type="email" name="customer_email" class="fi" placeholder="owner@store.co.ke"></div>
            <div><label class="fl">Customer Phone</label><input type="text" name="customer_phone" class="fi" placeholder="0712…"></div>
            <div>
              <label class="fl">License Plan *</label>
              <select name="plan_code" class="fi" required>
                <?php foreach ($plans as $pl): ?>
                <option value="<?= $pl['code'] ?>"><?= htmlspecialchars($pl['name']) ?> — KES <?= number_format($pl['monthly_price']) ?>/mo (<?= $pl['max_devices'] ?> dev<?= $pl['max_devices'] > 1 ? 's' : '' ?>)</option>
                <?php endforeach; ?>
              </select>
            </div>
            <div class="md:col-span-2">
              <label class="fl">Duration</label>
              <div class="flex flex-wrap gap-4 mt-1">
                <?php foreach ([30 => '30 days', 90 => '90 days', 180 => '6 months', 365 => '1 year', 730 => '2 years'] as $d => $lbl): ?>
                <label class="flex items-center gap-1.5 cursor-pointer text-sm text-slate-700 dark:text-slate-300">
                  <input type="radio" name="duration_days" value="<?= $d ?>" <?= $d === 365 ? 'checked' : '' ?> class="accent-blue-600"> <?= $lbl ?>
                </label>
                <?php endforeach; ?>
              </div>
              <div class="mt-2 flex items-center gap-2">
                <input type="number" name="duration_days" id="cdays" placeholder="Custom days" min="1" max="3650" class="fi w-36">
                <span class="text-xs text-slate-400">or enter custom</span>
              </div>
            </div>
          </div>
          <div class="bg-amber-50 dark:bg-amber-500/10 border border-amber-200 dark:border-amber-500/20 rounded-lg p-4 mb-5 text-sm text-amber-800 dark:text-amber-300 flex gap-2">
            <?= icon('warning', 'w-4 h-4 flex-shrink-0 mt-0.5') ?>
            <span>The raw key is shown <strong>only once</strong>. Copy it from the success message before navigating away.</span>
          </div>
          <button type="submit" class="bp w-full justify-center py-3 text-base"><?= icon('plus', 'w-4 h-4') ?> Generate &amp; Issue License</button>
        </form>
      </div>
    </div>

    <?php
    /* ════════════════════════════════════════════════════════════
       PLANS
    ════════════════════════════════════════════════════════════ */
    elseif ($page === 'plans'):
        $allPlans = q("SELECT p.*, (SELECT COUNT(*) FROM licenses l WHERE l.plan_code=p.code AND l.status='ACTIVE') AS ac, (SELECT COUNT(*) FROM licenses l WHERE l.plan_code=p.code) AS tc FROM license_plans p ORDER BY display_order");
    ?>
    <div class="grid grid-cols-1 md:grid-cols-3 gap-6 mb-8">
      <?php foreach ($allPlans as $pl):
          $feats = json_decode((string)$pl['features'], true) ?? [];
          $pop = $pl['code'] === 'BUSINESS';
      ?>
      <div class="bg-white dark:bg-navy-800 rounded-2xl border <?= $pop ? 'border-blue-400 dark:border-blue-500 shadow-blue-100 dark:shadow-none' : 'border-slate-200 dark:border-slate-800' ?> shadow-sm p-6 relative">
        <?php if ($pop): ?><div class="absolute -top-3 left-1/2 -translate-x-1/2 bg-blue-600 text-white text-xs font-bold px-4 py-1 rounded-full">POPULAR</div><?php endif; ?>
        <div class="mb-4">
          <?= pbadge($pl['code']) ?>
          <h3 class="text-xl font-bold text-slate-800 dark:text-slate-100 mt-2"><?= htmlspecialchars($pl['name']) ?></h3>
          <p class="text-sm text-slate-500 dark:text-slate-400"><?= htmlspecialchars($pl['description'] ?? '') ?></p>
        </div>
        <div class="mb-4">
          <div class="text-3xl font-bold text-slate-800 dark:text-slate-100">KES <?= number_format($pl['monthly_price']) ?><span class="text-sm font-normal text-slate-400">/mo</span></div>
          <div class="text-sm text-slate-500 dark:text-slate-400">KES <?= number_format($pl['annual_price']) ?>/yr (save <?= $pl['monthly_price'] > 0 ? round((1 - $pl['annual_price'] / ($pl['monthly_price'] * 12)) * 100) : 0 ?>%)</div>
        </div>
        <div class="mb-4 pb-4 border-b border-slate-100 dark:border-slate-800">
          <div class="text-sm text-slate-700 dark:text-slate-300">Max <?= $pl['max_devices'] ?> device<?= $pl['max_devices'] > 1 ? 's' : '' ?></div>
        </div>
        <ul class="space-y-1.5 mb-5">
          <?php foreach ($feats as $f): ?>
          <li class="flex items-start gap-2 text-sm text-slate-600 dark:text-slate-300">
            <?= icon('check', 'w-4 h-4 text-emerald-500 flex-shrink-0 mt-0.5') ?><?= htmlspecialchars($f) ?>
          </li>
          <?php endforeach; ?>
        </ul>
        <div class="flex items-center justify-between text-sm">
          <span><strong class="text-slate-700 dark:text-slate-200"><?= $pl['ac'] ?></strong> <span class="text-slate-400">active</span></span>
          <span><strong class="text-slate-700 dark:text-slate-200"><?= $pl['tc'] ?></strong> <span class="text-slate-400">total</span></span>
          <a href="?page=issue" class="bp text-xs py-1.5">Issue</a>
        </div>
      </div>
      <?php endforeach; ?>
    </div>
    <div class="card overflow-hidden p-0">
      <div class="px-5 py-4 border-b border-slate-100 dark:border-slate-800 font-bold text-slate-700 dark:text-slate-200">Revenue Snapshot</div>
      <table class="w-full">
        <thead><tr><th>Plan</th><th>Active</th><th>MRR (est.)</th><th>ARR (est.)</th></tr></thead>
        <tbody>
        <?php $tm = 0; $ta = 0; foreach ($allPlans as $pl): $m = $pl['ac'] * $pl['monthly_price']; $a = $pl['ac'] * $pl['annual_price']; $tm += $m; $ta += $a; ?>
        <tr><td><?= pbadge($pl['code']) ?> <?= htmlspecialchars($pl['name']) ?></td><td><?= number_format($pl['ac']) ?></td><td>KES <?= number_format($m) ?></td><td>KES <?= number_format($a) ?></td></tr>
        <?php endforeach; ?>
        <tr class="bg-slate-50 dark:bg-slate-800/60 font-semibold">
          <td>TOTAL</td>
          <td><?= number_format(array_sum(array_column($allPlans, 'ac'))) ?></td>
          <td class="text-emerald-700 dark:text-emerald-400">KES <?= number_format($tm) ?></td>
          <td class="text-emerald-700 dark:text-emerald-400">KES <?= number_format($ta) ?></td>
        </tr>
        </tbody>
      </table>
    </div>

    <?php
    /* ════════════════════════════════════════════════════════════
       DEVICES
    ════════════════════════════════════════════════════════════ */
    elseif ($page === 'devices'):
        $dp = max(1, (int)($_GET['dp'] ?? 1)); $dpp = 25;
        $dt = (int)qv("SELECT COUNT(*) FROM license_activations"); $do = ($dp - 1) * $dpp; $dtp = (int)ceil($dt / $dpp);
        $devs = q("SELECT a.*, l.customer_name, l.plan_code, l.status AS ls FROM license_activations a JOIN licenses l ON l.id=a.license_id ORDER BY a.last_seen_at DESC LIMIT {$dpp} OFFSET {$do}");
    ?>
    <div class="flex items-center gap-3 mb-4 text-sm flex-wrap">
      <span class="bg-emerald-50 dark:bg-emerald-500/10 text-emerald-700 dark:text-emerald-400 px-3 py-1.5 rounded-full font-medium"><?= (int)qv("SELECT COUNT(*) FROM license_activations WHERE revoked_at IS NULL") ?> active</span>
      <span class="bg-red-50 dark:bg-red-500/10 text-red-600 dark:text-red-400 px-3 py-1.5 rounded-full font-medium"><?= (int)qv("SELECT COUNT(*) FROM license_activations WHERE revoked_at IS NOT NULL") ?> revoked</span>
      <span class="bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 px-3 py-1.5 rounded-full font-medium"><?= number_format($dt) ?> total</span>
    </div>
    <div class="bg-white dark:bg-navy-800 rounded-xl border border-slate-200 dark:border-slate-800 shadow-sm overflow-hidden">
      <table class="w-full">
        <thead><tr><th>Machine ID</th><th>Customer</th><th>Plan</th><th>Store</th><th>Ver</th><th>Last Seen</th><th>Status</th><th></th></tr></thead>
        <tbody>
        <?php foreach ($devs as $d): ?>
        <tr>
          <td><code class="text-xs font-mono bg-slate-100 dark:bg-slate-800 px-1 rounded"><?= substr($d['machine_id'], 0, 12) ?>…</code></td>
          <td class="font-medium text-slate-800 dark:text-slate-100"><?= htmlspecialchars($d['customer_name']) ?></td>
          <td><?= pbadge($d['plan_code']) ?></td>
          <td class="text-xs"><?= htmlspecialchars($d['store_name'] ?? '—') ?></td>
          <td class="text-xs text-slate-400"><?= htmlspecialchars($d['app_version'] ?? '—') ?></td>
          <td class="text-xs text-slate-400"><?= $d['last_seen_at'] ?></td>
          <td><?= $d['revoked_at'] ? "<span class='text-xs text-red-500 dark:text-red-400 font-medium'>Revoked</span>" : badge($d['ls']) ?></td>
          <td>
            <?php if (!$d['revoked_at']): ?>
            <form method="post" class="inline" onsubmit="return confirm('Revoke device?')">
              <input type="hidden" name="_csrf" value="<?= htmlspecialchars($csrf) ?>">
              <input type="hidden" name="action" value="revoke_device">
              <input type="hidden" name="activation_id" value="<?= $d['id'] ?>">
              <button class="bd">Revoke</button>
            </form>
            <?php endif; ?>
          </td>
        </tr>
        <?php endforeach; ?>
        <?php if (empty($devs)): ?>
        <tr><td colspan="8" class="text-center py-14 text-slate-400">
          <?= icon('monitor', 'w-8 h-8 mx-auto mb-2 opacity-40') ?>
          No activations yet.
        </td></tr>
        <?php endif; ?>
        </tbody>
      </table>
      <?php if ($dtp > 1): ?>
      <div class="px-4 py-3 border-t border-slate-100 dark:border-slate-800 flex items-center justify-between text-sm">
        <span class="text-slate-500 dark:text-slate-400">Page <?= $dp ?>/<?= $dtp ?></span>
        <div class="flex gap-2">
          <?php if ($dp > 1): ?><a href="?page=devices&dp=<?= $dp - 1 ?>" class="bs">← Prev</a><?php endif; ?>
          <?php if ($dp < $dtp): ?><a href="?page=devices&dp=<?= $dp + 1 ?>" class="bs">Next →</a><?php endif; ?>
        </div>
      </div>
      <?php endif; ?>
    </div>

    <?php
    /* ════════════════════════════════════════════════════════════
       TRIALS
    ════════════════════════════════════════════════════════════ */
    elseif ($page === 'trials'):
        $trials = q("SELECT *, DATEDIFF(expires_at, UTC_TIMESTAMP()) AS dl FROM license_trials ORDER BY last_seen_at DESC LIMIT 300");
    ?>
    <div class="flex gap-3 mb-5 text-sm flex-wrap">
      <span class="bg-blue-50 dark:bg-blue-500/10 text-blue-700 dark:text-blue-400 px-3 py-1.5 rounded-full font-medium"><?= (int)qv("SELECT COUNT(*) FROM license_trials WHERE expires_at > UTC_TIMESTAMP()") ?> active</span>
      <span class="bg-amber-50 dark:bg-amber-500/10 text-amber-700 dark:text-amber-400 px-3 py-1.5 rounded-full font-medium"><?= (int)qv("SELECT COUNT(*) FROM license_trials WHERE expires_at <= UTC_TIMESTAMP()") ?> expired</span>
      <span class="bg-slate-100 dark:bg-slate-800 text-slate-600 dark:text-slate-300 px-3 py-1.5 rounded-full font-medium"><?= (int)qv("SELECT COUNT(*) FROM license_trials") ?> total</span>
    </div>
    <div class="bg-white dark:bg-navy-800 rounded-xl border border-slate-200 dark:border-slate-800 shadow-sm overflow-hidden">
      <table class="w-full">
        <thead><tr><th>Machine ID</th><th>Started</th><th>Expires</th><th>Days Left</th><th>Last Seen</th></tr></thead>
        <tbody>
        <?php foreach ($trials as $t): $dl = (int)$t['dl']; ?>
        <tr>
          <td><code class="text-xs font-mono bg-slate-100 dark:bg-slate-800 px-1 rounded"><?= substr($t['machine_id'], 0, 16) ?>…</code></td>
          <td class="text-xs text-slate-500 dark:text-slate-400"><?= substr($t['started_at'], 0, 10) ?></td>
          <td class="text-xs text-slate-500 dark:text-slate-400"><?= substr($t['expires_at'], 0, 10) ?></td>
          <td><?= $dl > 0 ? "<span class='text-emerald-600 dark:text-emerald-400 font-semibold text-sm'>{$dl}d</span>" : "<span class='text-red-500 dark:text-red-400 text-sm font-medium'>Expired</span>" ?></td>
          <td class="text-xs text-slate-400"><?= $t['last_seen_at'] ?></td>
        </tr>
        <?php endforeach; ?>
        <?php if (empty($trials)): ?>
        <tr><td colspan="5" class="text-center py-14 text-slate-400">
          <?= icon('flask', 'w-8 h-8 mx-auto mb-2 opacity-40') ?>
          No trial registrations yet.
        </td></tr>
        <?php endif; ?>
        </tbody>
      </table>
    </div>

    <?php
    /* ════════════════════════════════════════════════════════════
       SYSTEM HEALTH
    ════════════════════════════════════════════════════════════ */
    elseif ($page === 'health'):
        $dbOk = false; $dbVer = '—'; $dbTables = 0;
        try {
            $dbVer = qv("SELECT VERSION()");
            $dbTables = (int)qv("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()");
            $dbOk = true;
        } catch (Exception $e) { /* surfaced via dbOk flag */ }
        $df = disk_free_space('/'); $dtot = disk_total_space('/');
        $dpct = $dtot > 0 ? round(($dtot - $df) / $dtot * 100) : 0;
    ?>
    <div class="grid grid-cols-1 md:grid-cols-3 gap-5 mb-6">
      <div class="card">
        <div class="flex items-center justify-between mb-3">
          <span class="text-sm font-semibold text-slate-600 dark:text-slate-300">PHP Runtime</span>
          <span class="w-2.5 h-2.5 bg-emerald-400 rounded-full"></span>
        </div>
        <div class="text-2xl font-bold text-slate-800 dark:text-slate-100 mb-1"><?= PHP_VERSION ?></div>
        <div class="text-xs text-slate-400">Peak mem: <?= round(memory_get_peak_usage(true) / 1024 / 1024, 1) ?> MB</div>
        <div class="mt-2 space-y-0.5 text-xs text-slate-500 dark:text-slate-400">
          <?php foreach (['pdo_mysql', 'json', 'mbstring', 'openssl'] as $ext): ?>
          <div class="flex items-center gap-1.5">
            <span class="<?= extension_loaded($ext) ? 'text-emerald-500' : 'text-red-500' ?>"><?= extension_loaded($ext) ? '✓' : '✗' ?></span><?= $ext ?>
          </div>
          <?php endforeach; ?>
        </div>
      </div>
      <div class="card">
        <div class="flex items-center justify-between mb-3">
          <span class="text-sm font-semibold text-slate-600 dark:text-slate-300">Database</span>
          <span class="w-2.5 h-2.5 <?= $dbOk ? 'bg-emerald-400' : 'bg-red-400' ?> rounded-full"></span>
        </div>
        <div class="text-2xl font-bold text-slate-800 dark:text-slate-100 mb-1"><?= $dbOk ? 'Connected' : 'Error' ?></div>
        <div class="text-xs text-slate-400">MySQL <?= $dbVer ?></div>
        <div class="text-xs text-slate-400"><?= $dbTables ?> tables</div>
        <?php
        $tsizes = [];
        try { $tsizes = q("SELECT table_name, ROUND((data_length + index_length) / 1024 / 1024, 2) AS mb FROM information_schema.tables WHERE table_schema=DATABASE() ORDER BY (data_length + index_length) DESC LIMIT 5"); }
        catch (Exception $e) { /* skip size breakdown on failure */ }
        foreach ($tsizes as $ts): ?>
        <div class="flex justify-between text-xs text-slate-500 dark:text-slate-400 mt-1"><span><?= $ts['table_name'] ?></span><span><?= $ts['mb'] ?> MB</span></div>
        <?php endforeach; ?>
      </div>
      <div class="card">
        <div class="flex items-center justify-between mb-3">
          <span class="text-sm font-semibold text-slate-600 dark:text-slate-300">Disk</span>
          <span class="w-2.5 h-2.5 <?= $dpct > 85 ? 'bg-red-400' : ($dpct > 60 ? 'bg-amber-400' : 'bg-emerald-400') ?> rounded-full"></span>
        </div>
        <div class="text-2xl font-bold text-slate-800 dark:text-slate-100 mb-1"><?= $dpct ?>%</div>
        <div class="text-xs text-slate-400"><?= round($df / 1024 / 1024 / 1024, 1) ?> GB free of <?= round($dtot / 1024 / 1024 / 1024, 1) ?> GB</div>
        <div class="mt-2 w-full bg-slate-200 dark:bg-slate-700 rounded-full h-2">
          <div class="<?= $dpct > 85 ? 'bg-red-500' : ($dpct > 60 ? 'bg-amber-500' : 'bg-emerald-500') ?> h-2 rounded-full" style="width:<?= $dpct ?>%"></div>
        </div>
      </div>
    </div>
    <div class="grid grid-cols-1 md:grid-cols-2 gap-5">
      <div class="card">
        <div class="text-sm font-semibold text-slate-600 dark:text-slate-300 mb-3">License Tables</div>
        <?php foreach (['license_plans', 'licenses', 'license_activations', 'license_trials', 'businesses'] as $tbl):
            try { $cnt = (int)qv("SELECT COUNT(*) FROM {$tbl}"); $ok = true; }
            catch (Exception $e) { $cnt = 0; $ok = false; }
        ?>
        <div class="flex items-center justify-between mb-1 text-sm">
          <div class="flex items-center gap-2">
            <span class="<?= $ok ? 'text-emerald-500' : 'text-red-500' ?>"><?= $ok ? '✓' : '✗' ?></span>
            <code class="text-xs"><?= $tbl ?></code>
          </div>
          <span class="text-xs text-slate-400"><?= $ok ? number_format($cnt) . ' rows' : 'missing' ?></span>
        </div>
        <?php endforeach; ?>
      </div>
      <div class="card">
        <div class="text-sm font-semibold text-slate-600 dark:text-slate-300 mb-3">Application</div>
        <?php foreach ([['API Version', APP_VERSION], ['App Name', APP_NAME], ['Auth Required', REQUIRE_AUTH ? 'Yes' : 'No'], ['JWT Expiry', (JWT_EXPIRY / 3600) . 'h'], ['Server Time', date('Y-m-d H:i:s T')]] as [$l, $v]): ?>
        <div class="flex justify-between text-sm mb-1.5">
          <span class="text-slate-500 dark:text-slate-400"><?= $l ?></span>
          <span class="font-medium text-slate-700 dark:text-slate-200"><?= htmlspecialchars((string)$v) ?></span>
        </div>
        <?php endforeach; ?>
      </div>
    </div>
    <div class="card mt-5">
      <h3 class="font-bold text-slate-700 dark:text-slate-200 text-sm mb-4">Last 24h Activity</h3>
      <?php
      $ev24 = q(
          "SELECT 'Activation' AS tp, activated_at AS ts, machine_id, l.customer_name
             FROM license_activations a JOIN licenses l ON l.id = a.license_id
            WHERE a.activated_at >= DATE_SUB(UTC_TIMESTAMP(), INTERVAL 24 HOUR)
           UNION ALL
           SELECT 'Trial', started_at, machine_id, 'Trial user'
             FROM license_trials
            WHERE started_at >= DATE_SUB(UTC_TIMESTAMP(), INTERVAL 24 HOUR)
           ORDER BY ts DESC LIMIT 20"
      );
      ?>
      <?php if ($ev24): ?>
        <?php foreach ($ev24 as $ev): ?>
        <div class="flex items-center gap-3 text-sm py-1.5 border-b border-slate-50 dark:border-slate-800 last:border-0">
          <span class="<?= $ev['tp'] === 'Activation' ? 'bg-blue-50 dark:bg-blue-500/10 text-blue-700 dark:text-blue-400' : 'bg-amber-50 dark:bg-amber-500/10 text-amber-700 dark:text-amber-400' ?> px-2 py-0.5 rounded text-xs font-medium min-w-max"><?= $ev['tp'] ?></span>
          <span class="font-medium text-slate-700 dark:text-slate-200"><?= htmlspecialchars($ev['customer_name']) ?></span>
          <code class="text-xs text-slate-400"><?= substr($ev['machine_id'], 0, 10) ?>…</code>
          <span class="ml-auto text-xs text-slate-400"><?= $ev['ts'] ?></span>
        </div>
        <?php endforeach; ?>
      <?php else: ?>
        <p class="text-sm text-slate-400">No activity in the last 24 hours.</p>
      <?php endif; ?>
    </div>

    <?php endif; // end page routing ?>
    </div>
  </main>
</div>

<?php endif; // end auth layout ?>

<script>
<?php if ($page === 'dashboard'): ?>
setTimeout(() => location.reload(), 60000);
<?php endif; ?>

document.getElementById('cdays')?.addEventListener('input', () => {
  document.querySelectorAll('[name=duration_days][type=radio]').forEach(r => r.checked = false);
});

// Dark mode toggle
(function () {
  const root = document.documentElement;
  const btn = document.getElementById('themeToggle');
  const sun = document.getElementById('iconSun');
  const moon = document.getElementById('iconMoon');
  function sync() {
    const dark = root.classList.contains('dark');
    sun?.classList.toggle('hidden', dark);
    moon?.classList.toggle('hidden', !dark);
  }
  sync();
  btn?.addEventListener('click', () => {
    root.classList.toggle('dark');
    localStorage.setItem('bf_theme', root.classList.contains('dark') ? 'dark' : 'light');
    sync();
  });
})();
</script>
</body>
</html>