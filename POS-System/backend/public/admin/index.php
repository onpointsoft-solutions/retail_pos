<?php
declare(strict_types=1);
/**
 * BizFlow POS — Super-Admin Dashboard
 * ======================================
 * Self-contained single-file admin panel.
 * Provides: Overview + attention queue, License management (issue/renew/revoke/search),
 * Plans, Device activations, Trial accounts, System health.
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

define('SA_DEFAULT_PW', 'BizFlow@SuperAdmin2026');
define('SA_USERNAME', getenv('SA_USERNAME') ?: 'superadmin');
define('SA_PASSWORD', getenv('SA_PASSWORD') ?: SA_DEFAULT_PW);
define('SA_SESSION_H', 8);

session_name('bizflow_sa');
session_set_cookie_params([
    'lifetime' => SA_SESSION_H * 3600,
    'path'     => '/',
    'httponly' => true,
    'secure'   => !empty($_SERVER['HTTPS']),
    'samesite' => 'Lax',
]);
session_start();
if (empty($_SESSION['csrf'])) {
    $_SESSION['csrf'] = bin2hex(random_bytes(24));
}
$csrf = $_SESSION['csrf'];

/* ── Core helpers ─────────────────────────────────────────────────────────── */
function e(mixed $v): string { return htmlspecialchars((string)$v, ENT_QUOTES | ENT_SUBSTITUTE, 'UTF-8'); }
function cfg(string $name, mixed $default = '—'): mixed { return defined($name) ? constant($name) : $default; }
function csrf_ok(): bool { return isset($_POST['_csrf']) && hash_equals($_SESSION['csrf'], (string)$_POST['_csrf']); }
function logged_in(): bool { return !empty($_SESSION['sa_ok']) && ($_SESSION['sa_exp'] ?? 0) > time(); }
function redirect(string $to): void { header('Location: ' . $to); exit; }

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
function pop_new_key(): ?array { $k = $_SESSION['new_key'] ?? null; unset($_SESSION['new_key']); return $k; }

/** Validated return-URL so actions land back where they started (keeps drawer + filters open). */
function safe_back(string $default): string {
    $b = (string)($_POST['back'] ?? '');
    return preg_match('/^\?page=[a-z]+(&[\w\-]+=[\w%.\-+~]*)*$/i', $b) ? $b : $default;
}
function current_back(): string { return '?' . ($_SERVER['QUERY_STRING'] ?? ''); }
function url(array $p): string {
    return '?' . http_build_query(array_filter($p, fn($v) => $v !== '' && $v !== null && $v !== false));
}

/* ── POST handlers ────────────────────────────────────────────────────────── */
$act = (string)($_POST['action'] ?? '');

if ($act === 'login' && !logged_in()) {
    if (($_SESSION['lock_until'] ?? 0) > time()) {
        flash('e', 'Too many failed attempts. Wait a minute and try again.');
    } else {
        $okU = hash_equals(SA_USERNAME, trim((string)($_POST['username'] ?? '')));
        $okP = hash_equals(SA_PASSWORD, (string)($_POST['password'] ?? ''));
        if ($okU && $okP) {
            session_regenerate_id(true);
            $_SESSION['sa_ok']  = true;
            $_SESSION['sa_exp'] = time() + SA_SESSION_H * 3600;
            $_SESSION['fails']  = 0;
            redirect('?page=dashboard');
        }
        $_SESSION['fails'] = ($_SESSION['fails'] ?? 0) + 1;
        if ($_SESSION['fails'] >= 5) { $_SESSION['lock_until'] = time() + 60; $_SESSION['fails'] = 0; }
        usleep(300000);
        flash('e', 'Wrong username or password.');
    }
    redirect('?page=login');
}

if (logged_in() && $act !== '' && $act !== 'login') {
    $back = safe_back('?page=licenses');

    if (!csrf_ok()) {
        flash('e', 'Your session token expired. Reload the page and try again.');
        redirect($back);
    }

    if ($act === 'logout') { session_destroy(); redirect('?page=login'); }

    if ($act === 'issue_license') {
        $cn     = trim((string)($_POST['customer_name'] ?? ''));
        $ce     = trim((string)($_POST['customer_email'] ?? ''));
        $cp     = trim((string)($_POST['customer_phone'] ?? ''));
        $pc     = strtoupper(trim((string)($_POST['plan_code'] ?? '')));
        $custom = (int)($_POST['custom_days'] ?? 0);
        $days   = $custom > 0 ? $custom : (int)($_POST['duration_days'] ?? 365);
        $days   = max(1, min(3650, $days));

        if ($cn === '' || $pc === '') {
            flash('e', 'Customer name and plan are required.');
        } else {
            $plan = q1('SELECT * FROM license_plans WHERE code=? AND active=1', [$pc]);
            if (!$plan) {
                flash('e', 'That plan no longer exists or is inactive.');
            } else {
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
                    $_SESSION['new_key'] = [
                        'key' => $raw, 'customer' => $cn, 'plan' => $plan['name'],
                        'exp' => substr($exp, 0, 10), 'id' => $id,
                    ];
                } catch (Exception $ex) {
                    error_log('issue_license failed: ' . $ex->getMessage());
                    flash('e', 'Could not save the license. Check the server log for the database error.');
                }
            }
        }
        redirect('?page=issue');
    }

    if ($act === 'revoke_license') {
        $id = trim((string)($_POST['license_id'] ?? ''));
        if ($id !== '') { db()->prepare("UPDATE licenses SET status='REVOKED' WHERE id=?")->execute([$id]); flash('w', 'License revoked.'); }
    }

    if ($act === 'activate_license') {
        $id = trim((string)($_POST['license_id'] ?? ''));
        if ($id !== '') { db()->prepare("UPDATE licenses SET status='ACTIVE' WHERE id=?")->execute([$id]); flash('s', 'License restored.'); }
    }

    if ($act === 'renew_license') {
        $id = trim((string)($_POST['license_id'] ?? ''));
        $d  = max(1, min(3650, (int)($_POST['extend_days'] ?? 365)));
        if ($id !== '') {
            db()->prepare(
                "UPDATE licenses
                 SET expires_at = DATE_ADD(GREATEST(expires_at, UTC_TIMESTAMP()), INTERVAL ? DAY), status='ACTIVE'
                 WHERE id=?"
            )->execute([$d, $id]);
            flash('s', "License extended by {$d} days.");
        }
    }

    if ($act === 'revoke_device') {
        $id = trim((string)($_POST['activation_id'] ?? ''));
        if ($id !== '') { db()->prepare("UPDATE license_activations SET revoked_at=UTC_TIMESTAMP() WHERE id=?")->execute([$id]); flash('w', 'Device revoked.'); }
    }

    redirect($back);
}

/* ── Routing ──────────────────────────────────────────────────────────────── */
$page = (string)($_GET['page'] ?? 'dashboard');
if (!logged_in()) $page = 'login';
elseif ($page === 'login') redirect('?page=dashboard');

/* ── Presentation helpers ────────────────────────────────────────────────── */
function icon(string $name, string $class = 'w-4 h-4'): string {
    $paths = [
        'dashboard' => 'M3.75 6A2.25 2.25 0 016 3.75h2.25A2.25 2.25 0 0110.5 6v2.25a2.25 2.25 0 01-2.25 2.25H6a2.25 2.25 0 01-2.25-2.25V6zM3.75 15.75A2.25 2.25 0 016 13.5h2.25a2.25 2.25 0 012.25 2.25V18a2.25 2.25 0 01-2.25 2.25H6A2.25 2.25 0 013.75 18v-2.25zM13.5 6a2.25 2.25 0 012.25-2.25H18A2.25 2.25 0 0120.25 6v2.25A2.25 2.25 0 0118 10.5h-2.25a2.25 2.25 0 01-2.25-2.25V6zM13.5 15.75a2.25 2.25 0 012.25-2.25H18a2.25 2.25 0 012.25 2.25V18A2.25 2.25 0 0118 20.25h-2.25A2.25 2.25 0 0113.5 18v-2.25z',
        'license'   => 'M15 7a2 2 0 012 2m4 0a6 6 0 01-7.743 5.743L11 17H9v2H7v2H4a1 1 0 01-1-1v-2.586a1 1 0 01.293-.707l5.964-5.964A6 6 0 1121 9z',
        'plus'      => 'M12 4.5v15m7.5-7.5h-15',
        'plans'     => 'M9 5H7a2 2 0 00-2 2v12a2 2 0 002 2h10a2 2 0 002-2V7a2 2 0 00-2-2h-2M9 5a2 2 0 002 2h2a2 2 0 002-2M9 5a2 2 0 012-2h2a2 2 0 012 2',
        'devices'   => 'M9.75 17L9 20l-1 1h8l-1-1-.75-3M3 13h18M5 17h14a2 2 0 002-2V5a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z',
        'trials'    => 'M12 8v4l3 3m6-3a9 9 0 11-18 0 9 9 0 0118 0z',
        'health'    => 'M3.75 13.5l10.5-11.25L12 10.5h8.25L9.75 21.75 12 13.5H3.75z',
        'check'     => 'M4.5 12.75l6 6 9-13.5',
        'warning'   => 'M12 9v3.75m-9.303 3.376c-.866 1.5.217 3.374 1.948 3.374h14.71c1.73 0 2.813-1.874 1.948-3.374L13.949 4.75c-.866-1.5-3.032-1.5-3.898 0L2.697 16.126zM12 15.75h.007v.008H12v-.008z',
        'x'         => 'M6 18L18 6M6 6l12 12',
        'sun'       => 'M12 3v2.25m6.364.386-1.591 1.591M21 12h-2.25m-.386 6.364-1.591-1.591M12 18.75V21m-6.364-.386 1.591-1.591M3 12h2.25m.386-6.364 1.591 1.591M15 12a3 3 0 11-6 0 3 3 0 016 0z',
        'moon'      => 'M21.752 15.002A9.72 9.72 0 0118 15.75c-5.385 0-9.75-4.365-9.75-9.75 0-1.33.266-2.597.748-3.752A9.753 9.753 0 003 11.25C3 16.635 7.365 21 12.75 21a9.753 9.753 0 009.002-5.998z',
        'logout'    => 'M15.75 9V5.25A2.25 2.25 0 0013.5 3h-6a2.25 2.25 0 00-2.25 2.25v13.5A2.25 2.25 0 007.5 21h6a2.25 2.25 0 002.25-2.25V15m3 0l3-3m0 0l-3-3m3 3H9',
        'search'    => 'M21 21l-5.197-5.197m0 0A7.5 7.5 0 105.196 5.196a7.5 7.5 0 0010.607 10.607z',
        'shield'    => 'M9 12.75L11.25 15 15 9.75m-3-7.036A11.959 11.959 0 013.598 6 11.99 11.99 0 003 9.749c0 5.592 3.824 10.29 9 11.623 5.176-1.332 9-6.03 9-11.622 0-1.31-.21-2.571-.598-3.751h-.152c-3.196 0-6.1-1.248-8.25-3.285z',
        'copy'      => 'M15.666 3.888A2.25 2.25 0 0013.5 2.25h-3c-1.03 0-1.9.693-2.166 1.638m7.332 0c.055.194.084.4.084.612v0a.75.75 0 01-.75.75H9a.75.75 0 01-.75-.75v0c0-.212.03-.418.084-.612m7.332 0c.646.049 1.288.11 1.927.184 1.1.128 1.907 1.077 1.907 2.185V19.5a2.25 2.25 0 01-2.25 2.25H6.75A2.25 2.25 0 014.5 19.5V6.257c0-1.108.806-2.057 1.907-2.185a48.208 48.208 0 011.927-.184',
        'menu'      => 'M3.75 6.75h16.5M3.75 12h16.5M3.75 17.25h16.5',
        'dots'      => 'M6.75 12a.75.75 0 11-1.5 0 .75.75 0 011.5 0zM12.75 12a.75.75 0 11-1.5 0 .75.75 0 011.5 0zM18.75 12a.75.75 0 11-1.5 0 .75.75 0 011.5 0z',
        'refresh'   => 'M16.023 9.348h4.992v-.001M2.985 19.644v-4.992m0 0h4.992m-4.993 0l3.181 3.183a8.25 8.25 0 0013.803-3.7M4.031 9.865a8.25 8.25 0 0113.803-3.7l3.181 3.182m0-4.991v4.99',
        'ban'       => 'M18.364 18.364A9 9 0 105.636 5.636a9 9 0 0012.728 12.728zM5.636 5.636l12.728 12.728',
    ];
    $d = $paths[$name] ?? $paths['dashboard'];
    return "<svg class=\"{$class}\" fill=\"none\" stroke=\"currentColor\" viewBox=\"0 0 24 24\" aria-hidden=\"true\"><path stroke-linecap=\"round\" stroke-linejoin=\"round\" stroke-width=\"1.75\" d=\"{$d}\"/></svg>";
}

/** A license's real state: a stored ACTIVE license past its expiry is EXPIRED. */
function eff_status(array $l): string {
    if ($l['status'] === 'REVOKED') return 'REVOKED';
    if (strtotime($l['expires_at'] . ' UTC') < time()) return 'EXPIRED';
    return (string)$l['status'];
}

function pill(string $label, string $tone = 'mute', bool $dot = true): string {
    return '<span class="pill pill-' . e($tone) . '">' . ($dot ? '<i class="dot"></i>' : '') . e($label) . '</span>';
}

function status_pill(string $s): string {
    $tone = ['ACTIVE' => 'ok', 'EXPIRED' => 'warn', 'REVOKED' => 'bad', 'TRIAL' => 'info'][$s] ?? 'mute';
    return pill(ucfirst(strtolower($s)), $tone);
}

function plan_pill(string $code): string {
    $tone = ['STARTER' => 'mute', 'BUSINESS' => 'info', 'ENTERPRISE' => 'vio'][$code] ?? 'mute';
    return pill(ucfirst(strtolower($code)), $tone, false);
}

function plan_color(string $code): string {
    return ['STARTER' => 'var(--ink-3)', 'BUSINESS' => 'var(--info)', 'ENTERPRISE' => 'var(--vio)'][$code] ?? 'var(--accent)';
}

function days_left(string $exp): string {
    $d = (int)ceil((strtotime($exp . ' UTC') - time()) / 86400);
    if ($d < 0)   return '<span class="t-bad">Expired ' . abs($d) . 'd ago</span>';
    if ($d === 0) return '<span class="t-bad">Expires today</span>';
    if ($d <= 7)  return "<span class=\"t-bad\">{$d}d left</span>";
    if ($d <= 30) return "<span class=\"t-warn\">{$d}d left</span>";
    return "<span class=\"t-mute\">{$d}d left</span>";
}

function fmt_date(?string $ts): string {
    if (!$ts) return '—';
    $t = strtotime($ts . ' UTC');
    return $t ? date('j M Y', $t) : '—';
}

function kes(float|int|string $n): string { return 'KES ' . number_format((float)$n); }

/** Small POST form with CSRF, action, return URL and optional confirm prompt. */
function act_form(string $action, array $fields, string $inner, string $confirm = '', string $class = 'inline'): string {
    global $csrf;
    $h = '<input type="hidden" name="_csrf" value="' . e($csrf) . '">'
       . '<input type="hidden" name="action" value="' . e($action) . '">'
       . '<input type="hidden" name="back" value="' . e(current_back()) . '">';
    foreach ($fields as $k => $v) $h .= '<input type="hidden" name="' . e($k) . '" value="' . e($v) . '">';
    $c = $confirm !== '' ? ' data-confirm="' . e($confirm) . '"' : '';
    return '<form method="post" class="' . e($class) . '"' . $c . '>' . $h . $inner . '</form>';
}

function pager(int $page, int $pages, array $keep, string $param): string {
    if ($pages <= 1) return '';
    $out = '<div class="pager"><span>Page ' . $page . ' of ' . $pages . '</span><div class="flex gap-2">';
    if ($page > 1)      $out .= '<a class="btn btn-sm" href="' . e(url($keep + [$param => $page - 1])) . '">Previous</a>';
    if ($page < $pages) $out .= '<a class="btn btn-sm" href="' . e(url($keep + [$param => $page + 1])) . '">Next</a>';
    return $out . '</div></div>';
}

function empty_state(string $iconName, string $title, string $hint): string {
    return '<div class="empty">' . icon($iconName, 'w-6 h-6') . '<strong>' . e($title) . '</strong><span>' . e($hint) . '</span></div>';
}

$flash  = pop_flash();
$newKey = ($page === 'issue') ? pop_new_key() : null;
?>
<!DOCTYPE html>
<html lang="en" class="h-full">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>BizFlow · Super admin</title>
<link rel="preconnect" href="https://fonts.googleapis.com">
<link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
<link href="https://fonts.googleapis.com/css2?family=Geist:wght@400;500;600;700&family=Geist+Mono:wght@400;500&display=swap" rel="stylesheet">
<script src="https://cdn.tailwindcss.com"></script>
<script>
  tailwind.config = { darkMode: 'class', corePlugins: { preflight: true } };
  if (localStorage.getItem('bf_theme') === 'dark' ||
      (!localStorage.getItem('bf_theme') && matchMedia('(prefers-color-scheme: dark)').matches)) {
    document.documentElement.classList.add('dark');
  }
</script>
<style>
  :root{
    --bg:#F3F4F2; --surface:#FFFFFF; --surface-2:#F8F9F7; --line:#E4E6E2; --line-2:#EDEFEB;
    --ink:#171A1F; --ink-2:#4A5058; --ink-3:#7A818A;
    --accent:#2B50F5; --accent-ink:#FFFFFF; --accent-soft:#E9EEFF;
    --ok:#0E7A52; --ok-soft:#E1F4EA; --warn:#9A5A00; --warn-soft:#FFEFD3;
    --bad:#B3261E; --bad-soft:#FCE7E5; --info:#1B5CB8; --info-soft:#E3EEFB; --vio:#6A47D9; --vio-soft:#EEE9FC;
    --shadow:0 1px 2px rgba(18,22,28,.05), 0 10px 28px -14px rgba(18,22,28,.16);
    --mono:'Geist Mono',ui-monospace,SFMono-Regular,Menlo,monospace;
  }
  .dark{
    --bg:#0E1115; --surface:#161A20; --surface-2:#1B2027; --line:#262C35; --line-2:#1F252D;
    --ink:#E9EBEE; --ink-2:#A9B0B9; --ink-3:#79818C;
    --accent:#7390FF; --accent-ink:#0A1028; --accent-soft:#1C2548;
    --ok:#4FD39C; --ok-soft:#102820; --warn:#F2B14E; --warn-soft:#2B2110;
    --bad:#FF8F88; --bad-soft:#2E1816; --info:#7DB3F7; --info-soft:#13233A; --vio:#B7A2FF; --vio-soft:#241C42;
    --shadow:0 1px 2px rgba(0,0,0,.4), 0 10px 28px -14px rgba(0,0,0,.6);
  }
  html,body{height:100%}
  body{font-family:'Geist',system-ui,-apple-system,'Segoe UI',sans-serif;background:var(--bg);color:var(--ink);font-size:14px;line-height:1.5;-webkit-font-smoothing:antialiased}
  ::selection{background:var(--accent-soft)}
  :focus-visible{outline:2px solid var(--accent);outline-offset:2px;border-radius:6px}
  .mono{font-family:var(--mono)}
  .tnum{font-variant-numeric:tabular-nums}

  /* shell */
  .rail{position:fixed;inset:0 auto 0 0;width:244px;background:var(--surface);border-right:1px solid var(--line);display:flex;flex-direction:column;z-index:50;transform:translateX(-100%);transition:transform .2s ease}
  .rail.open{transform:none}
  .rail-scrim{position:fixed;inset:0;background:rgba(10,12,16,.45);z-index:45;display:none}
  .rail-scrim.open{display:block}
  .main{min-height:100%}
  @media(min-width:1024px){.rail{transform:none}.main{margin-left:244px}.rail-scrim{display:none!important}.only-mobile{display:none!important}}
  .nav-group{font-size:12px;color:var(--ink-3);padding:.9rem .75rem .35rem;font-weight:500}
  .nav{display:flex;align-items:center;gap:.65rem;padding:.5rem .75rem;border-radius:.6rem;color:var(--ink-2);font-weight:500;transition:background .12s,color .12s}
  .nav:hover{background:var(--surface-2);color:var(--ink)}
  .nav.on{background:var(--accent-soft);color:var(--accent)}
  .nav .count{margin-left:auto;font-size:11px;font-weight:600;background:var(--warn-soft);color:var(--warn);padding:0 .45rem;border-radius:999px;line-height:1.4rem}
  .topbar{position:sticky;top:0;z-index:30;background:color-mix(in srgb,var(--bg) 82%,transparent);backdrop-filter:blur(10px);border-bottom:1px solid var(--line)}
  .wrap{max-width:1180px;margin:0 auto;padding:0 1.25rem}
  @media(min-width:1024px){.wrap{padding:0 2rem}}

  /* surfaces */
  .card{background:var(--surface);border:1px solid var(--line);border-radius:14px;box-shadow:var(--shadow)}
  .card-pad{padding:1.25rem}
  .card-h{display:flex;align-items:center;justify-content:space-between;gap:1rem;padding:1rem 1.25rem;border-bottom:1px solid var(--line-2)}
  .card-h h3{font-weight:600;font-size:14px}
  .muted{color:var(--ink-3)} .soft{color:var(--ink-2)}
  .hint{font-size:12px;color:var(--ink-3)}

  /* controls */
  .btn{display:inline-flex;align-items:center;justify-content:center;gap:.4rem;padding:.5rem .9rem;border-radius:.6rem;border:1px solid var(--line);background:var(--surface);color:var(--ink);font-weight:500;font-size:13px;cursor:pointer;transition:background .12s,border-color .12s}
  .btn:hover{background:var(--surface-2);border-color:var(--ink-3)}
  .btn-primary{background:var(--accent);border-color:var(--accent);color:var(--accent-ink)}
  .btn-primary:hover{background:var(--accent);filter:brightness(1.08);border-color:var(--accent)}
  .btn-danger{color:var(--bad)} .btn-danger:hover{background:var(--bad-soft);border-color:var(--bad)}
  .btn-ok{color:var(--ok)} .btn-ok:hover{background:var(--ok-soft);border-color:var(--ok)}
  .btn-sm{padding:.3rem .65rem;font-size:12px;border-radius:.5rem}
  .btn-icon{padding:.4rem;border-radius:.5rem}
  .input{width:100%;border:1px solid var(--line);background:var(--surface);color:var(--ink);border-radius:.6rem;padding:.55rem .75rem;font-size:14px;transition:border-color .12s,box-shadow .12s}
  .input::placeholder{color:var(--ink-3)}
  .input:focus{outline:none;border-color:var(--accent);box-shadow:0 0 0 3px color-mix(in srgb,var(--accent) 22%,transparent)}
  .label{display:block;font-size:13px;font-weight:500;color:var(--ink-2);margin-bottom:.35rem}
  .kbd{font-family:var(--mono);font-size:11px;border:1px solid var(--line);border-radius:5px;padding:0 .35rem;color:var(--ink-3);background:var(--surface-2)}

  .chips{display:flex;gap:.4rem;flex-wrap:wrap}
  .chip{display:inline-flex;align-items:center;gap:.45rem;padding:.35rem .8rem;border-radius:999px;border:1px solid var(--line);background:var(--surface);color:var(--ink-2);font-weight:500;font-size:13px}
  .chip:hover{border-color:var(--ink-3);color:var(--ink)}
  .chip.on{background:var(--ink);border-color:var(--ink);color:var(--bg)}
  .chip b{font-weight:600;font-variant-numeric:tabular-nums;opacity:.7}

  /* pills + status */
  .pill{display:inline-flex;align-items:center;gap:.4rem;padding:.1rem .6rem;border-radius:999px;font-size:12px;font-weight:600;line-height:1.3rem;white-space:nowrap}
  .pill .dot{width:6px;height:6px;border-radius:50%;background:currentColor}
  .pill-ok{background:var(--ok-soft);color:var(--ok)} .pill-warn{background:var(--warn-soft);color:var(--warn)}
  .pill-bad{background:var(--bad-soft);color:var(--bad)} .pill-info{background:var(--info-soft);color:var(--info)}
  .pill-vio{background:var(--vio-soft);color:var(--vio)} .pill-mute{background:var(--surface-2);color:var(--ink-2);box-shadow:inset 0 0 0 1px var(--line)}
  .t-bad{color:var(--bad);font-weight:600;font-size:12px} .t-warn{color:var(--warn);font-weight:600;font-size:12px} .t-mute{color:var(--ink-3);font-size:12px}

  /* tables */
  .tbl-wrap{overflow-x:auto}
  table.tbl{width:100%;border-collapse:collapse}
  .tbl th{padding:.65rem 1rem;font-size:12px;font-weight:500;color:var(--ink-3);text-align:left;background:var(--surface-2);border-bottom:1px solid var(--line);white-space:nowrap}
  .tbl td{padding:.8rem 1rem;border-bottom:1px solid var(--line-2);vertical-align:middle}
  .tbl tbody tr:last-child td{border-bottom:0}
  .tbl tbody tr:hover td{background:color-mix(in srgb,var(--surface-2) 70%,transparent)}
  .key{font-family:var(--mono);font-size:12px;background:var(--surface-2);border:1px solid var(--line);border-radius:6px;padding:.1rem .4rem}
  .bar{height:4px;border-radius:99px;background:var(--line);overflow:hidden}
  .bar>i{display:block;height:100%;border-radius:99px;background:var(--accent)}
  .a-link{font-weight:600;color:var(--ink)} .a-link:hover{color:var(--accent)}
  .pager{display:flex;align-items:center;justify-content:space-between;padding:.75rem 1rem;border-top:1px solid var(--line-2);font-size:13px;color:var(--ink-3)}
  .empty{display:flex;flex-direction:column;align-items:center;gap:.3rem;padding:3rem 1rem;color:var(--ink-3);text-align:center}
  .empty strong{color:var(--ink);font-weight:600}

  /* KPI strip */
  .kpis{display:grid;grid-template-columns:repeat(2,1fr)}
  @media(min-width:900px){.kpis{grid-template-columns:repeat(4,1fr)}}
  .kpi{padding:1.15rem 1.25rem;border-right:1px solid var(--line-2);border-bottom:1px solid var(--line-2)}
  .kpi .v{font-size:28px;font-weight:600;letter-spacing:-.02em;line-height:1.15}
  @media(min-width:900px){.kpi{border-bottom:0}.kpi:last-child{border-right:0}}
  @media(max-width:899px){.kpi:nth-child(2n){border-right:0}.kpi:nth-last-child(-n+2){border-bottom:0}}

  /* row menu */
  details.menu{position:relative}
  details.menu>summary{list-style:none;cursor:pointer}
  details.menu>summary::-webkit-details-marker{display:none}
  .menu-pop{position:absolute;right:0;top:calc(100% + 4px);min-width:170px;background:var(--surface);border:1px solid var(--line);border-radius:10px;box-shadow:var(--shadow);padding:.3rem;z-index:20}
  .menu-pop a,.menu-pop button{display:flex;width:100%;align-items:center;gap:.5rem;padding:.45rem .6rem;border-radius:7px;font-size:13px;text-align:left;color:var(--ink);background:none;border:0;cursor:pointer}
  .menu-pop a:hover,.menu-pop button:hover{background:var(--surface-2)}
  .menu-pop .danger{color:var(--bad)}

  /* drawer */
  .drawer-wrap{position:fixed;inset:0;z-index:60}
  .scrim{position:absolute;inset:0;background:rgba(10,12,16,.45)}
  .drawer{position:absolute;right:0;top:0;bottom:0;width:min(500px,100%);background:var(--surface);border-left:1px solid var(--line);overflow-y:auto;animation:slide .18s ease-out}
  @keyframes slide{from{transform:translateX(24px);opacity:0}to{transform:none;opacity:1}}
  .drawer section{padding:1.25rem 1.5rem;border-bottom:1px solid var(--line-2)}
  .meta{display:grid;grid-template-columns:1fr 1fr;gap:.9rem 1rem}
  .meta dt{font-size:12px;color:var(--ink-3)} .meta dd{font-weight:500}
  .dev{border:1px solid var(--line);border-radius:10px;padding:.7rem .85rem;display:flex;gap:.75rem;align-items:center;justify-content:space-between}

  /* issue form */
  .opt{display:block;cursor:pointer}
  .opt input{position:absolute;opacity:0;pointer-events:none}
  .plan-opt{border:1px solid var(--line);border-radius:12px;padding:.85rem 1rem;background:var(--surface);transition:border-color .12s,background .12s}
  .opt:has(input:checked) .plan-opt{border-color:var(--accent);background:var(--accent-soft);box-shadow:0 0 0 1px var(--accent)}
  .opt:has(input:focus-visible) .plan-opt,.opt:has(input:focus-visible) .chip{outline:2px solid var(--accent);outline-offset:2px}
  .opt:has(input:checked) .chip{background:var(--ink);border-color:var(--ink);color:var(--bg)}
  .ticket{border:1px dashed var(--ink-3);border-radius:14px;padding:1.25rem;background:var(--surface)}
  .ticket dl{display:grid;gap:.75rem}
  .ticket dt{font-size:12px;color:var(--ink-3)} .ticket dd{font-weight:600}

  /* key reveal — the one loud moment */
  .keybox{border:1px solid var(--accent);background:var(--accent-soft);border-radius:16px;padding:1.5rem}
  .keyline{display:flex;flex-wrap:wrap;gap:.75rem;align-items:center;margin:1rem 0 .75rem}
  .keyline code{font-family:var(--mono);font-size:clamp(18px,3.4vw,28px);font-weight:500;letter-spacing:.04em;background:var(--surface);border:1px solid var(--line);border-radius:12px;padding:.7rem 1rem;user-select:all;word-break:break-all}

  /* flash + toast */
  .flash{display:flex;gap:.6rem;align-items:flex-start;padding:.75rem 1rem;border-radius:12px;border:1px solid;font-size:14px}
  .flash-s{background:var(--ok-soft);color:var(--ok);border-color:color-mix(in srgb,var(--ok) 30%,transparent)}
  .flash-w{background:var(--warn-soft);color:var(--warn);border-color:color-mix(in srgb,var(--warn) 30%,transparent)}
  .flash-e{background:var(--bad-soft);color:var(--bad);border-color:color-mix(in srgb,var(--bad) 30%,transparent)}
  #toast{position:fixed;left:50%;bottom:1.5rem;transform:translate(-50%,20px);background:var(--ink);color:var(--bg);padding:.55rem 1rem;border-radius:999px;font-weight:500;opacity:0;pointer-events:none;transition:opacity .15s,transform .15s;z-index:100}
  #toast.show{opacity:1;transform:translate(-50%,0)}
  @media(prefers-reduced-motion:reduce){*{animation:none!important;transition:none!important}}
</style>
</head>
<body>

<?php if ($page === 'login'): ?>
<main class="min-h-screen flex items-center justify-center px-4">
  <div class="card card-pad w-full" style="max-width:400px;padding:2rem">
    <div class="flex items-center gap-3 mb-6">
      <div class="w-10 h-10 rounded-xl flex items-center justify-center" style="background:var(--accent);color:var(--accent-ink)"><?= icon('shield', 'w-5 h-5') ?></div>
      <div>
        <h1 class="font-semibold text-lg leading-tight">BizFlow POS</h1>
        <p class="hint">Super admin sign in</p>
      </div>
    </div>
    <?php if ($flash): ?><div class="flash flash-e mb-4"><?= icon('warning', 'w-4 h-4 mt-0.5 flex-shrink-0') ?><span><?= e($flash['m']) ?></span></div><?php endif; ?>
    <form method="post" class="grid gap-4">
      <input type="hidden" name="action" value="login">
      <div><label class="label" for="u">Username</label><input id="u" name="username" type="text" class="input" autocomplete="username" required autofocus></div>
      <div><label class="label" for="p">Password</label><input id="p" name="password" type="password" class="input" autocomplete="current-password" required></div>
      <button type="submit" class="btn btn-primary" style="padding:.7rem">Sign in</button>
    </form>
    <p class="hint mt-6">Version <?= e(cfg('APP_VERSION')) ?></p>
  </div>
</main>

<?php else:
$nav = [
    'Overview'  => [['dashboard', 'Dashboard', 'dashboard']],
    'Licensing' => [['licenses', 'Licenses', 'license'], ['issue', 'Issue license', 'plus'], ['plans', 'Plans & revenue', 'plans']],
    'Machines'  => [['devices', 'Devices', 'devices'], ['trials', 'Trials', 'trials']],
    'System'    => [['health', 'System health', 'health']],
];
$titles = ['dashboard' => 'Dashboard', 'licenses' => 'Licenses', 'issue' => 'Issue license', 'plans' => 'Plans & revenue',
           'devices' => 'Devices', 'trials' => 'Trials', 'health' => 'System health'];
if (!isset($titles[$page])) $page = 'dashboard';

try {
    $attnCount = (int)qv("SELECT COUNT(*) FROM licenses WHERE status='ACTIVE' AND expires_at < DATE_ADD(UTC_TIMESTAMP(), INTERVAL 30 DAY)");
} catch (Exception $ex) { $attnCount = 0; }
?>
<div class="rail-scrim" id="railScrim"></div>
<aside class="rail" id="rail">
  <div class="flex items-center gap-3 px-5 py-5">
    <div class="w-9 h-9 rounded-xl flex items-center justify-center" style="background:var(--accent);color:var(--accent-ink)"><?= icon('shield', 'w-5 h-5') ?></div>
    <div><div class="font-semibold leading-none">BizFlow POS</div><div class="hint mt-1">Super admin</div></div>
  </div>
  <nav class="flex-1 px-3 overflow-y-auto" aria-label="Main">
    <?php foreach ($nav as $group => $items): ?>
      <div class="nav-group"><?= e($group) ?></div>
      <?php foreach ($items as [$pg, $lbl, $ic]): ?>
      <a href="?page=<?= $pg ?>" class="nav <?= $page === $pg ? 'on' : '' ?>" <?= $page === $pg ? 'aria-current="page"' : '' ?>>
        <?= icon($ic, 'w-4 h-4 flex-shrink-0') ?><?= e($lbl) ?>
        <?php if ($pg === 'licenses' && $attnCount > 0): ?><span class="count" title="Expiring within 30 days or overdue"><?= $attnCount ?></span><?php endif; ?>
      </a>
      <?php endforeach; ?>
    <?php endforeach; ?>
  </nav>
  <div class="px-4 py-4" style="border-top:1px solid var(--line)">
    <div class="hint mb-2">Signed in as <strong style="color:var(--ink)"><?= e(SA_USERNAME) ?></strong></div>
    <?= act_form('logout', [], '<button class="btn btn-sm">' . icon('logout', 'w-3.5 h-3.5') . ' Sign out</button>') ?>
  </div>
</aside>

<div class="main">
  <header class="topbar">
    <div class="wrap flex items-center gap-3" style="height:64px">
      <button type="button" id="railToggle" class="btn btn-icon only-mobile" aria-label="Open menu"><?= icon('menu', 'w-5 h-5') ?></button>
      <h1 class="font-semibold text-lg mr-auto"><?= e($titles[$page]) ?></h1>
      <form method="get" class="relative hidden md:block" role="search">
        <input type="hidden" name="page" value="licenses">
        <span class="absolute left-3 top-1/2 -translate-y-1/2 muted"><?= icon('search', 'w-4 h-4') ?></span>
        <input id="globalSearch" name="q" type="search" class="input" style="padding-left:2.2rem;width:260px" placeholder="Find a license" aria-label="Find a license">
        <span class="kbd absolute right-2.5 top-1/2 -translate-y-1/2">/</span>
      </form>
      <button id="themeToggle" type="button" class="btn btn-icon" aria-label="Toggle dark mode">
        <span id="iconSun"><?= icon('sun', 'w-4 h-4') ?></span><span id="iconMoon" class="hidden"><?= icon('moon', 'w-4 h-4') ?></span>
      </button>
      <?php if ($page !== 'issue'): ?><a href="?page=issue" class="btn btn-primary"><?= icon('plus', 'w-4 h-4') ?><span class="hidden sm:inline">New license</span></a><?php endif; ?>
    </div>
  </header>

  <div class="wrap" style="padding-top:1.5rem;padding-bottom:4rem">

    <?php if ($flash): $ft = in_array($flash['t'], ['s', 'w', 'e'], true) ? $flash['t'] : 'e'; ?>
    <div class="flash flash-<?= $ft ?> mb-5" role="status">
      <?= icon($ft === 's' ? 'check' : 'warning', 'w-4 h-4 mt-0.5 flex-shrink-0') ?><span><?= e($flash['m']) ?></span>
    </div>
    <?php endif; ?>

<?php
/* ════════════════════════════════════════════════════════════
   DASHBOARD
════════════════════════════════════════════════════════════ */
if ($page === 'dashboard'):
    $k = q1("SELECT COUNT(*) AS total,
                    SUM(status='ACTIVE' AND expires_at >= UTC_TIMESTAMP()) AS active,
                    SUM(status='ACTIVE' AND expires_at < UTC_TIMESTAMP()) AS overdue,
                    SUM(status='REVOKED') AS revoked
             FROM licenses") ?? [];
    $devices    = (int)qv("SELECT COUNT(*) FROM license_activations WHERE revoked_at IS NULL");
    $trialsAct  = (int)qv("SELECT COUNT(*) FROM license_trials WHERE expires_at > UTC_TIMESTAMP()");
    $trialsAll  = (int)qv("SELECT COUNT(*) FROM license_trials");
    $planMix    = q("SELECT p.code, p.name, p.monthly_price, p.max_devices, COUNT(l.id) AS ac
                     FROM license_plans p
                     LEFT JOIN licenses l ON l.plan_code = p.code AND l.status='ACTIVE' AND l.expires_at >= UTC_TIMESTAMP()
                     WHERE p.active=1
                     GROUP BY p.code, p.name, p.monthly_price, p.max_devices, p.display_order
                     ORDER BY p.display_order");
    $mrr = 0; $mixTotal = 0;
    foreach ($planMix as $pm) { $mrr += (int)$pm['ac'] * (float)$pm['monthly_price']; $mixTotal += (int)$pm['ac']; }
    $attn = q("SELECT l.id, l.customer_name, l.plan_code, l.expires_at, l.status
               FROM licenses l
               WHERE l.status='ACTIVE' AND l.expires_at < DATE_ADD(UTC_TIMESTAMP(), INTERVAL 30 DAY)
               ORDER BY l.expires_at ASC LIMIT 8");
    $recent = q("SELECT * FROM licenses ORDER BY created_at DESC LIMIT 6");
?>
    <?php if (SA_PASSWORD === SA_DEFAULT_PW): ?>
    <div class="flash flash-w mb-5"><?= icon('warning', 'w-4 h-4 mt-0.5 flex-shrink-0') ?>
      <span>This panel is still using the default password. Set the <code class="mono">SA_PASSWORD</code> environment variable.</span></div>
    <?php endif; ?>

    <section class="card kpis mb-5" aria-label="Key numbers">
      <div class="kpi"><div class="hint">Active licenses</div><div class="v tnum"><?= number_format((int)($k['active'] ?? 0)) ?></div><div class="hint"><?= number_format((int)($k['total'] ?? 0)) ?> issued in total</div></div>
      <div class="kpi"><div class="hint">Devices in use</div><div class="v tnum"><?= number_format($devices) ?></div><div class="hint">Across all licenses</div></div>
      <div class="kpi"><div class="hint">Monthly revenue (est.)</div><div class="v tnum"><?= kes($mrr) ?></div><div class="hint">From active plans</div></div>
      <div class="kpi"><div class="hint">Active trials</div><div class="v tnum"><?= number_format($trialsAct) ?></div><div class="hint"><?= number_format($trialsAll) ?> started to date</div></div>
    </section>

    <div class="grid gap-5 lg:grid-cols-5 mb-5">
      <section class="card lg:col-span-3">
        <div class="card-h">
          <h3>Needs attention <?php if ($attn): ?><span class="pill pill-warn" style="margin-left:.4rem"><?= count($attn) ?></span><?php endif; ?></h3>
          <a href="<?= e(url(['page' => 'licenses', 'f' => 'expiring'])) ?>" class="hint a-link">See all expiring</a>
        </div>
        <?php if ($attn): foreach ($attn as $a): ?>
        <div class="flex items-center gap-3 px-5 py-3" style="border-bottom:1px solid var(--line-2)">
          <div class="min-w-0 flex-1">
            <a class="a-link block truncate" href="<?= e(url(['page' => 'licenses', 'detail' => $a['id']])) ?>"><?= e($a['customer_name']) ?></a>
            <div class="flex items-center gap-2 mt-0.5"><?= plan_pill($a['plan_code']) ?><?= days_left($a['expires_at']) ?></div>
          </div>
          <?= act_form('renew_license', ['license_id' => $a['id'], 'extend_days' => 365], '<button class="btn btn-sm">' . icon('refresh', 'w-3.5 h-3.5') . ' Renew 1 year</button>', 'Extend ' . $a['customer_name'] . ' by 1 year?') ?>
        </div>
        <?php endforeach; else: ?>
        <?= empty_state('check', 'Nothing needs attention', 'Licenses that expire within 30 days will show up here.') ?>
        <?php endif; ?>
      </section>

      <section class="card card-pad lg:col-span-2">
        <h3 class="font-semibold mb-4">Active licenses by plan</h3>
        <?php if ($mixTotal > 0): ?>
        <div class="flex h-2.5 rounded-full overflow-hidden mb-5" style="background:var(--line)">
          <?php foreach ($planMix as $pm): if ((int)$pm['ac'] < 1) continue; ?>
          <i style="width:<?= round($pm['ac'] / $mixTotal * 100, 1) ?>%;background:<?= plan_color($pm['code']) ?>"></i>
          <?php endforeach; ?>
        </div>
        <?php endif; ?>
        <?php foreach ($planMix as $pm): ?>
        <div class="flex items-center gap-3 py-2">
          <i style="width:10px;height:10px;border-radius:3px;background:<?= plan_color($pm['code']) ?>"></i>
          <div class="flex-1"><div class="font-medium"><?= e($pm['name']) ?></div>
            <div class="hint"><?= kes($pm['monthly_price']) ?>/mo · <?= (int)$pm['max_devices'] ?> device<?= (int)$pm['max_devices'] > 1 ? 's' : '' ?></div></div>
          <div class="font-semibold tnum"><?= (int)$pm['ac'] ?></div>
        </div>
        <?php endforeach; ?>
        <div class="hint mt-3 pt-3" style="border-top:1px solid var(--line-2)">
          <?= (int)($k['overdue'] ?? 0) ?> overdue · <?= (int)($k['revoked'] ?? 0) ?> revoked
        </div>
      </section>
    </div>

    <section class="card">
      <div class="card-h"><h3>Recently issued</h3><a href="?page=licenses" class="hint a-link">All licenses</a></div>
      <div class="tbl-wrap"><table class="tbl">
        <thead><tr><th>Customer</th><th>Plan</th><th>Status</th><th>Expires</th></tr></thead>
        <tbody>
        <?php foreach ($recent as $r): ?>
        <tr>
          <td><a class="a-link" href="<?= e(url(['page' => 'licenses', 'detail' => $r['id']])) ?>"><?= e($r['customer_name']) ?></a><div class="hint"><?= e($r['customer_email'] ?? '') ?></div></td>
          <td><?= plan_pill($r['plan_code']) ?></td>
          <td><?= status_pill(eff_status($r)) ?></td>
          <td><?= e(fmt_date($r['expires_at'])) ?><div><?= days_left($r['expires_at']) ?></div></td>
        </tr>
        <?php endforeach; ?>
        <?php if (!$recent): ?><tr><td colspan="4"><?= empty_state('license', 'No licenses yet', 'Issue your first license to see it here.') ?></td></tr><?php endif; ?>
        </tbody>
      </table></div>
    </section>

<?php
/* ════════════════════════════════════════════════════════════
   LICENSES
════════════════════════════════════════════════════════════ */
elseif ($page === 'licenses'):
    $sq = trim((string)($_GET['q'] ?? ''));
    $sf = (string)($_GET['f'] ?? 'all');
    $lp = max(1, (int)($_GET['lp'] ?? 1)); $lpp = 20;
    $conds = [
        'active'   => "l.status='ACTIVE' AND l.expires_at >= UTC_TIMESTAMP()",
        'expiring' => "l.status='ACTIVE' AND l.expires_at BETWEEN UTC_TIMESTAMP() AND DATE_ADD(UTC_TIMESTAMP(), INTERVAL 30 DAY)",
        'expired'  => "(l.status='EXPIRED' OR (l.status='ACTIVE' AND l.expires_at < UTC_TIMESTAMP()))",
        'revoked'  => "l.status='REVOKED'",
    ];
    if (!isset($conds[$sf])) $sf = 'all';

    $cnt = q1("SELECT COUNT(*) AS 'all',
                      SUM(" . $conds['active'] . ") AS active,
                      SUM(" . $conds['expiring'] . ") AS expiring,
                      SUM(" . $conds['expired'] . ") AS expired,
                      SUM(" . $conds['revoked'] . ") AS revoked
               FROM licenses l") ?? [];

    $wh = []; $bn = [];
    if ($sq !== '') { $wh[] = '(l.customer_name LIKE ? OR l.customer_email LIKE ? OR l.customer_phone LIKE ? OR l.key_prefix LIKE ?)'; $like = "%{$sq}%"; array_push($bn, $like, $like, $like, $like); }
    if ($sf !== 'all') $wh[] = $conds[$sf];
    $ws  = $wh ? 'WHERE ' . implode(' AND ', $wh) : '';
    $tot = (int)qv("SELECT COUNT(*) FROM licenses l {$ws}", $bn);
    $tp  = max(1, (int)ceil($tot / $lpp));
    $lp  = min($lp, $tp);
    $off = ($lp - 1) * $lpp;
    $lics = q("SELECT l.*, COALESCE(d.c, 0) AS dev_count
               FROM licenses l
               LEFT JOIN (SELECT license_id, COUNT(*) AS c FROM license_activations WHERE revoked_at IS NULL GROUP BY license_id) d ON d.license_id = l.id
               {$ws} ORDER BY l.created_at DESC LIMIT {$lpp} OFFSET {$off}", $bn);

    $keep    = ['page' => 'licenses', 'q' => $sq, 'f' => $sf === 'all' ? '' : $sf];
    $listUrl = url($keep + ['lp' => $lp > 1 ? $lp : '']);
    $chips   = ['all' => 'All', 'active' => 'Active', 'expiring' => 'Expiring soon', 'expired' => 'Expired', 'revoked' => 'Revoked'];
?>
    <div class="flex flex-wrap items-center gap-3 mb-4">
      <div class="chips">
        <?php foreach ($chips as $ck => $cl): ?>
        <a class="chip <?= $sf === $ck ? 'on' : '' ?>" href="<?= e(url(['page' => 'licenses', 'q' => $sq, 'f' => $ck === 'all' ? '' : $ck])) ?>"><?= e($cl) ?> <b><?= (int)($cnt[$ck] ?? 0) ?></b></a>
        <?php endforeach; ?>
      </div>
      <form method="get" class="relative ml-auto w-full sm:w-auto" role="search">
        <input type="hidden" name="page" value="licenses"><?php if ($sf !== 'all'): ?><input type="hidden" name="f" value="<?= e($sf) ?>"><?php endif; ?>
        <span class="absolute left-3 top-1/2 -translate-y-1/2 muted"><?= icon('search', 'w-4 h-4') ?></span>
        <input type="search" name="q" value="<?= e($sq) ?>" placeholder="Name, email, phone or key prefix" class="input sm:w-72" style="padding-left:2.2rem" aria-label="Search licenses">
      </form>
    </div>

    <section class="card">
      <div class="tbl-wrap"><table class="tbl">
        <thead><tr><th>Customer</th><th>Plan</th><th>Status</th><th>Devices</th><th>Expires</th><th>Key</th><th></th></tr></thead>
        <tbody>
        <?php foreach ($lics as $lic): $es = eff_status($lic); $dc = (int)$lic['dev_count']; $md = (int)$lic['max_devices']; ?>
        <tr>
          <td>
            <a class="a-link" href="<?= e(url($keep + ['lp' => $lp > 1 ? $lp : '', 'detail' => $lic['id']])) ?>"><?= e($lic['customer_name']) ?></a>
            <div class="hint"><?= e($lic['customer_email'] ?? '') ?><?= $lic['customer_phone'] ? ' · ' . e($lic['customer_phone']) : '' ?></div>
          </td>
          <td><?= plan_pill($lic['plan_code']) ?></td>
          <td><?= status_pill($es) ?></td>
          <td style="min-width:90px"><span class="tnum"><?= $dc ?>/<?= $md ?></span>
            <div class="bar mt-1" style="width:56px"><i style="width:<?= $md > 0 ? min(100, (int)round($dc / $md * 100)) : 0 ?>%"></i></div></td>
          <td><?= e(fmt_date($lic['expires_at'])) ?><div><?= days_left($lic['expires_at']) ?></div></td>
          <td><span class="key"><?= e($lic['key_prefix']) ?>…</span></td>
          <td style="text-align:right;white-space:nowrap">
            <?= act_form('renew_license', ['license_id' => $lic['id'], 'extend_days' => 365], '<button class="btn btn-sm">+1 year</button>', 'Extend ' . $lic['customer_name'] . ' by 1 year?') ?>
            <details class="menu inline-block align-middle">
              <summary class="btn btn-sm btn-icon" aria-label="More actions"><?= icon('dots', 'w-4 h-4') ?></summary>
              <div class="menu-pop">
                <a href="<?= e(url($keep + ['lp' => $lp > 1 ? $lp : '', 'detail' => $lic['id']])) ?>">View details</a>
                <?php if ($lic['status'] === 'REVOKED'): ?>
                  <?= act_form('activate_license', ['license_id' => $lic['id']], '<button>Restore license</button>', '', 'block') ?>
                <?php else: ?>
                  <?= act_form('revoke_license', ['license_id' => $lic['id']], '<button class="danger">Revoke license</button>', 'Revoke the license for ' . $lic['customer_name'] . '? Their apps stop validating.', 'block') ?>
                <?php endif; ?>
              </div>
            </details>
          </td>
        </tr>
        <?php endforeach; ?>
        <?php if (!$lics): ?><tr><td colspan="7"><?= empty_state('license', 'No licenses match', $sq !== '' || $sf !== 'all' ? 'Try a different search or clear the filter.' : 'Issue a license to get started.') ?></td></tr><?php endif; ?>
        </tbody>
      </table></div>
      <?= pager($lp, $tp, $keep, 'lp') ?>
    </section>

<?php
    $did = (string)($_GET['detail'] ?? '');
    if ($did !== ''):
        $det = q1("SELECT l.*, p.name AS pn, p.monthly_price FROM licenses l JOIN license_plans p ON p.code=l.plan_code WHERE l.id=?", [$did]);
        if ($det):
            $acts = q("SELECT * FROM license_activations WHERE license_id=? ORDER BY activated_at DESC", [$det['id']]);
            $dEs  = eff_status($det);
            $activeDevs = count(array_filter($acts, fn($a) => !$a['revoked_at']));
?>
    <div class="drawer-wrap">
      <a href="<?= e($listUrl) ?>" class="scrim" data-close aria-label="Close details"></a>
      <aside class="drawer" role="dialog" aria-label="License details">
        <section>
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <h2 class="font-semibold text-lg truncate"><?= e($det['customer_name']) ?></h2>
              <div class="soft"><?= e($det['customer_email'] ?? 'No email') ?><?= $det['customer_phone'] ? ' · ' . e($det['customer_phone']) : '' ?></div>
            </div>
            <a href="<?= e($listUrl) ?>" class="btn btn-icon" aria-label="Close"><?= icon('x', 'w-4 h-4') ?></a>
          </div>
          <div class="mt-3 flex items-center gap-2"><?= status_pill($dEs) ?><?= plan_pill($det['plan_code']) ?></div>
        </section>

        <section>
          <dl class="meta">
            <div><dt>Plan</dt><dd><?= e($det['pn']) ?></dd></div>
            <div><dt>Devices</dt><dd class="tnum"><?= $activeDevs ?> of <?= (int)$det['max_devices'] ?></dd></div>
            <div><dt>Issued</dt><dd><?= e(fmt_date($det['issued_at'])) ?></dd></div>
            <div><dt>Expires</dt><dd><?= e(fmt_date($det['expires_at'])) ?> <span class="ml-1"><?= days_left($det['expires_at']) ?></span></dd></div>
            <div class="col-span-2"><dt>Key</dt><dd><span class="key"><?= e($det['key_prefix']) ?>…</span> <span class="hint ml-1">The full key is stored hashed and can’t be shown again.</span></dd></div>
          </dl>
        </section>

        <section>
          <h3 class="font-semibold mb-3">Extend license</h3>
          <?php
            $presets = [30 => '30 days', 90 => '90 days', 180 => '6 months', 365 => '1 year', 730 => '2 years'];
            $btns = '';
            foreach ($presets as $d => $lbl) $btns .= '<button name="extend_days" value="' . $d . '" class="btn btn-sm' . ($d === 365 ? ' btn-primary' : '') . '">+ ' . e($lbl) . '</button> ';
            echo act_form('renew_license', ['license_id' => $det['id']], '<div class="flex flex-wrap gap-2">' . $btns . '</div>', '', 'block');
          ?>
          <div class="hint mt-2">Time is added to the current expiry, or to today if it already lapsed.</div>
          <?= act_form('renew_license', ['license_id' => $det['id']],
              '<input type="number" name="extend_days" min="1" max="3650" placeholder="Custom days" class="input" style="width:140px" required><button class="btn btn-sm">Extend</button>', '', 'flex gap-2 mt-3') ?>
        </section>

        <section>
          <h3 class="font-semibold mb-3">Devices <span class="muted font-normal">(<?= count($acts) ?>)</span></h3>
          <?php if ($acts): ?><div class="grid gap-2">
            <?php foreach ($acts as $a): ?>
            <div class="dev">
              <div class="min-w-0">
                <div class="key truncate" title="<?= e($a['machine_id']) ?>" style="display:inline-block;max-width:100%"><?= e(substr($a['machine_id'], 0, 18)) ?>…</div>
                <div class="hint mt-1"><?= e($a['store_name'] ?? 'No store name') ?> · v<?= e($a['app_version'] ?? '?') ?> · seen <?= e(fmt_date($a['last_seen_at'])) ?></div>
              </div>
              <?php if ($a['revoked_at']): ?><?= pill('Revoked', 'bad') ?>
              <?php else: ?><?= act_form('revoke_device', ['activation_id' => $a['id']], '<button class="btn btn-sm btn-danger">Revoke</button>', 'Revoke this device? It will need to activate again.') ?><?php endif; ?>
            </div>
            <?php endforeach; ?>
          </div><?php else: ?><p class="hint">No device has activated this license yet.</p><?php endif; ?>
        </section>

        <section style="border-bottom:0">
          <?php if ($det['status'] === 'REVOKED'): ?>
            <?= act_form('activate_license', ['license_id' => $det['id']], '<button class="btn btn-ok">Restore license</button>', '', 'block') ?>
          <?php else: ?>
            <?= act_form('revoke_license', ['license_id' => $det['id']], '<button class="btn btn-danger">' . icon('ban', 'w-4 h-4') . ' Revoke license</button>', 'Revoke the license for ' . $det['customer_name'] . '? Their apps stop validating.', 'block') ?>
          <?php endif; ?>
        </section>
      </aside>
    </div>
<?php endif; endif; ?>

<?php
/* ════════════════════════════════════════════════════════════
   ISSUE LICENSE
════════════════════════════════════════════════════════════ */
elseif ($page === 'issue'):
    $plans = q("SELECT * FROM license_plans WHERE active=1 ORDER BY display_order");
?>
    <?php if ($newKey): ?>
    <section class="keybox mb-6" role="status">
      <div class="flex items-center gap-2 font-semibold"><?= icon('check', 'w-5 h-5') ?> License issued for <?= e($newKey['customer']) ?></div>
      <div class="soft"><?= e($newKey['plan']) ?> plan · valid until <?= e(fmt_date($newKey['exp'])) ?></div>
      <div class="keyline">
        <code><?= e($newKey['key']) ?></code>
        <button type="button" class="btn btn-primary" data-copy="<?= e($newKey['key']) ?>" data-toast="Key copied"><?= icon('copy', 'w-4 h-4') ?> Copy key</button>
        <button type="button" class="btn" data-copy="<?= e('Your BizFlow POS license key: ' . $newKey['key'] . ' (valid until ' . fmt_date($newKey['exp']) . ')') ?>" data-toast="Message copied">Copy as message</button>
      </div>
      <p class="hint" style="color:var(--ink-2)">This is the only time the full key is shown. Copy it before leaving this page.</p>
    </section>
    <?php endif; ?>

    <form method="post" id="issueForm" class="grid gap-6 lg:grid-cols-3 items-start">
      <input type="hidden" name="_csrf" value="<?= e($csrf) ?>">
      <input type="hidden" name="action" value="issue_license">

      <div class="lg:col-span-2 grid gap-6">
        <section class="card card-pad">
          <h2 class="font-semibold mb-4">Customer</h2>
          <div class="grid gap-4 md:grid-cols-2">
            <div class="md:col-span-2"><label class="label" for="cn">Business name</label><input id="cn" type="text" name="customer_name" class="input" required placeholder="Nairobi General Store"></div>
            <div><label class="label" for="ce">Email <span class="muted font-normal">(optional)</span></label><input id="ce" type="email" name="customer_email" class="input" placeholder="owner@store.co.ke"></div>
            <div><label class="label" for="cp">Phone <span class="muted font-normal">(optional)</span></label><input id="cp" type="text" name="customer_phone" class="input" placeholder="0712 345 678"></div>
          </div>
        </section>

        <section class="card card-pad">
          <h2 class="font-semibold mb-4">Plan</h2>
          <div class="grid gap-3 md:grid-cols-3">
            <?php foreach ($plans as $i => $pl): ?>
            <label class="opt">
              <input type="radio" name="plan_code" value="<?= e($pl['code']) ?>" <?= $i === 0 ? 'checked' : '' ?> required
                     data-name="<?= e($pl['name']) ?>" data-devices="<?= (int)$pl['max_devices'] ?>" data-price="<?= e(number_format((float)$pl['monthly_price'])) ?>">
              <div class="plan-opt">
                <div class="font-semibold"><?= e($pl['name']) ?></div>
                <div class="soft"><?= kes($pl['monthly_price']) ?><span class="muted"> / month</span></div>
                <div class="hint mt-1"><?= (int)$pl['max_devices'] ?> device<?= (int)$pl['max_devices'] > 1 ? 's' : '' ?></div>
              </div>
            </label>
            <?php endforeach; ?>
          </div>
        </section>

        <section class="card card-pad">
          <h2 class="font-semibold mb-4">Duration</h2>
          <div class="chips mb-3">
            <?php foreach ([30 => '30 days', 90 => '90 days', 180 => '6 months', 365 => '1 year', 730 => '2 years'] as $d => $lbl): ?>
            <label class="opt"><input type="radio" name="duration_days" value="<?= $d ?>" <?= $d === 365 ? 'checked' : '' ?>><span class="chip"><?= e($lbl) ?></span></label>
            <?php endforeach; ?>
          </div>
          <div class="flex items-center gap-2">
            <input type="number" name="custom_days" min="1" max="3650" placeholder="Custom" class="input" style="width:120px" aria-label="Custom duration in days">
            <span class="hint">days (up to 3650). Overrides the choice above.</span>
          </div>
        </section>
      </div>

      <aside class="lg:sticky" style="top:88px">
        <div class="ticket">
          <div class="font-semibold mb-3">License summary</div>
          <dl>
            <div><dt>Customer</dt><dd id="pvName" class="muted">Not entered yet</dd></div>
            <div><dt>Plan</dt><dd id="pvPlan">—</dd></div>
            <div><dt>Devices allowed</dt><dd id="pvDev">—</dd></div>
            <div><dt>Valid until</dt><dd id="pvExp">—</dd></div>
          </dl>
        </div>
        <button type="submit" class="btn btn-primary w-full mt-4" style="padding:.75rem"><?= icon('license', 'w-4 h-4') ?> Issue license</button>
        <p class="hint mt-3">You’ll see the full key once, right after issuing.</p>
      </aside>
    </form>

<?php
/* ════════════════════════════════════════════════════════════
   PLANS
════════════════════════════════════════════════════════════ */
elseif ($page === 'plans'):
    $allPlans = q("SELECT p.*,
                          (SELECT COUNT(*) FROM licenses l WHERE l.plan_code=p.code AND l.status='ACTIVE' AND l.expires_at >= UTC_TIMESTAMP()) AS ac,
                          (SELECT COUNT(*) FROM licenses l WHERE l.plan_code=p.code) AS tc
                   FROM license_plans p ORDER BY display_order");
    $topCode = ''; $topAc = 0;
    foreach ($allPlans as $pl) if ((int)$pl['ac'] > $topAc) { $topAc = (int)$pl['ac']; $topCode = $pl['code']; }
?>
    <div class="grid gap-5 md:grid-cols-3 mb-6">
      <?php foreach ($allPlans as $pl):
          $feats = json_decode((string)$pl['features'], true) ?? [];
          $mo = (float)$pl['monthly_price']; $yr = (float)$pl['annual_price'];
          $save = $mo > 0 ? (int)round((1 - $yr / ($mo * 12)) * 100) : 0;
      ?>
      <section class="card card-pad flex flex-col" style="<?= $pl['code'] === $topCode ? 'border-color:var(--accent);box-shadow:0 0 0 1px var(--accent),var(--shadow)' : '' ?>">
        <div class="flex items-center justify-between mb-1">
          <h2 class="font-semibold text-lg"><?= e($pl['name']) ?></h2>
          <?= $pl['code'] === $topCode ? pill('Most used', 'info', false) : '' ?>
        </div>
        <p class="soft mb-4"><?= e($pl['description'] ?? '') ?></p>
        <div class="text-3xl font-semibold tracking-tight tnum"><?= kes($mo) ?><span class="text-sm muted font-normal"> / month</span></div>
        <div class="hint mb-4"><?= kes($yr) ?> per year<?= $save > 0 ? " · saves {$save}%" : '' ?></div>
        <div class="font-medium mb-3 pb-3" style="border-bottom:1px solid var(--line-2)">Up to <?= (int)$pl['max_devices'] ?> device<?= (int)$pl['max_devices'] > 1 ? 's' : '' ?></div>
        <ul class="grid gap-1.5 mb-5 flex-1">
          <?php foreach ($feats as $f): ?><li class="flex gap-2 soft"><span style="color:var(--ok)"><?= icon('check', 'w-4 h-4 mt-0.5') ?></span><?= e($f) ?></li><?php endforeach; ?>
        </ul>
        <div class="flex items-center justify-between">
          <span class="soft"><strong class="tnum" style="color:var(--ink)"><?= (int)$pl['ac'] ?></strong> active · <span class="tnum"><?= (int)$pl['tc'] ?></span> issued</span>
          <a href="?page=issue" class="btn btn-sm">Issue</a>
        </div>
      </section>
      <?php endforeach; ?>
    </div>

    <section class="card">
      <div class="card-h"><h3>Revenue estimate</h3><span class="hint">Based on active, unexpired licenses</span></div>
      <div class="tbl-wrap"><table class="tbl">
        <thead><tr><th>Plan</th><th>Active</th><th>Monthly</th><th>Yearly</th></tr></thead>
        <tbody>
        <?php $tm = 0; $ta = 0; $tc = 0; foreach ($allPlans as $pl): $m = $pl['ac'] * $pl['monthly_price']; $a = $pl['ac'] * $pl['annual_price']; $tm += $m; $ta += $a; $tc += (int)$pl['ac']; ?>
        <tr><td><?= plan_pill($pl['code']) ?> <span class="ml-1"><?= e($pl['name']) ?></span></td><td class="tnum"><?= number_format((int)$pl['ac']) ?></td><td class="tnum"><?= kes($m) ?></td><td class="tnum"><?= kes($a) ?></td></tr>
        <?php endforeach; ?>
        <tr style="font-weight:600"><td>Total</td><td class="tnum"><?= number_format($tc) ?></td><td class="tnum" style="color:var(--ok)"><?= kes($tm) ?></td><td class="tnum" style="color:var(--ok)"><?= kes($ta) ?></td></tr>
        </tbody>
      </table></div>
    </section>

<?php
/* ════════════════════════════════════════════════════════════
   DEVICES
════════════════════════════════════════════════════════════ */
elseif ($page === 'devices'):
    $dp = max(1, (int)($_GET['dp'] ?? 1)); $dpp = 25;
    $ds = trim((string)($_GET['q'] ?? '')); $df = (string)($_GET['f'] ?? '');
    $wh = []; $bn = [];
    if ($ds !== '') { $wh[] = '(a.machine_id LIKE ? OR l.customer_name LIKE ? OR a.store_name LIKE ?)'; $like = "%{$ds}%"; array_push($bn, $like, $like, $like); }
    if ($df === 'active')  $wh[] = 'a.revoked_at IS NULL';
    if ($df === 'revoked') $wh[] = 'a.revoked_at IS NOT NULL';
    $ws  = $wh ? 'WHERE ' . implode(' AND ', $wh) : '';
    $dt  = (int)qv("SELECT COUNT(*) FROM license_activations a JOIN licenses l ON l.id=a.license_id {$ws}", $bn);
    $dtp = max(1, (int)ceil($dt / $dpp)); $dp = min($dp, $dtp); $do = ($dp - 1) * $dpp;
    $devs = q("SELECT a.*, l.customer_name, l.plan_code, l.id AS lid, l.status AS ls, l.expires_at AS lexp
               FROM license_activations a JOIN licenses l ON l.id=a.license_id {$ws}
               ORDER BY a.last_seen_at DESC LIMIT {$dpp} OFFSET {$do}", $bn);
    $nAct = (int)qv("SELECT COUNT(*) FROM license_activations WHERE revoked_at IS NULL");
    $nRev = (int)qv("SELECT COUNT(*) FROM license_activations WHERE revoked_at IS NOT NULL");
    $keep = ['page' => 'devices', 'q' => $ds, 'f' => $df];
?>
    <div class="flex flex-wrap items-center gap-3 mb-4">
      <div class="chips">
        <a class="chip <?= $df === '' ? 'on' : '' ?>" href="<?= e(url(['page' => 'devices', 'q' => $ds])) ?>">All <b><?= $nAct + $nRev ?></b></a>
        <a class="chip <?= $df === 'active' ? 'on' : '' ?>" href="<?= e(url(['page' => 'devices', 'q' => $ds, 'f' => 'active'])) ?>">Active <b><?= $nAct ?></b></a>
        <a class="chip <?= $df === 'revoked' ? 'on' : '' ?>" href="<?= e(url(['page' => 'devices', 'q' => $ds, 'f' => 'revoked'])) ?>">Revoked <b><?= $nRev ?></b></a>
      </div>
      <form method="get" class="relative ml-auto w-full sm:w-auto" role="search">
        <input type="hidden" name="page" value="devices"><?php if ($df): ?><input type="hidden" name="f" value="<?= e($df) ?>"><?php endif; ?>
        <span class="absolute left-3 top-1/2 -translate-y-1/2 muted"><?= icon('search', 'w-4 h-4') ?></span>
        <input type="search" name="q" value="<?= e($ds) ?>" placeholder="Machine ID, customer or store" class="input sm:w-72" style="padding-left:2.2rem" aria-label="Search devices">
      </form>
    </div>
    <section class="card">
      <div class="tbl-wrap"><table class="tbl">
        <thead><tr><th>Customer</th><th>Machine</th><th>Store</th><th>Version</th><th>Last seen</th><th>Status</th><th></th></tr></thead>
        <tbody>
        <?php foreach ($devs as $d): ?>
        <tr>
          <td><a class="a-link" href="<?= e(url(['page' => 'licenses', 'detail' => $d['lid']])) ?>"><?= e($d['customer_name']) ?></a><div><?= plan_pill($d['plan_code']) ?></div></td>
          <td><span class="key" title="<?= e($d['machine_id']) ?>"><?= e(substr($d['machine_id'], 0, 12)) ?>…</span></td>
          <td><?= e($d['store_name'] ?? '—') ?></td>
          <td class="muted"><?= e($d['app_version'] ?? '—') ?></td>
          <td class="muted"><?= e(fmt_date($d['last_seen_at'])) ?></td>
          <td><?= $d['revoked_at'] ? pill('Revoked', 'bad') : status_pill(eff_status(['status' => $d['ls'], 'expires_at' => $d['lexp']])) ?></td>
          <td style="text-align:right">
            <?php if (!$d['revoked_at']): ?><?= act_form('revoke_device', ['activation_id' => $d['id']], '<button class="btn btn-sm btn-danger">Revoke</button>', 'Revoke this device? It will need to activate again.') ?><?php endif; ?>
          </td>
        </tr>
        <?php endforeach; ?>
        <?php if (!$devs): ?><tr><td colspan="7"><?= empty_state('devices', 'No devices found', $ds !== '' || $df !== '' ? 'Try a different search or filter.' : 'Devices appear here once a customer activates a license.') ?></td></tr><?php endif; ?>
        </tbody>
      </table></div>
      <?= pager($dp, $dtp, $keep, 'dp') ?>
    </section>

<?php
/* ════════════════════════════════════════════════════════════
   TRIALS
════════════════════════════════════════════════════════════ */
elseif ($page === 'trials'):
    $tf = (string)($_GET['f'] ?? ''); $ts = trim((string)($_GET['q'] ?? ''));
    $wh = []; $bn = [];
    if ($ts !== '') { $wh[] = 'machine_id LIKE ?'; $bn[] = "%{$ts}%"; }
    if ($tf === 'active')  $wh[] = 'expires_at > UTC_TIMESTAMP()';
    if ($tf === 'expired') $wh[] = 'expires_at <= UTC_TIMESTAMP()';
    $ws = $wh ? 'WHERE ' . implode(' AND ', $wh) : '';
    $trials = q("SELECT *, DATEDIFF(expires_at, UTC_TIMESTAMP()) AS dl FROM license_trials {$ws} ORDER BY last_seen_at DESC LIMIT 300", $bn);
    $nA = (int)qv("SELECT COUNT(*) FROM license_trials WHERE expires_at > UTC_TIMESTAMP()");
    $nE = (int)qv("SELECT COUNT(*) FROM license_trials WHERE expires_at <= UTC_TIMESTAMP()");
?>
    <div class="flex flex-wrap items-center gap-3 mb-4">
      <div class="chips">
        <a class="chip <?= $tf === '' ? 'on' : '' ?>" href="<?= e(url(['page' => 'trials', 'q' => $ts])) ?>">All <b><?= $nA + $nE ?></b></a>
        <a class="chip <?= $tf === 'active' ? 'on' : '' ?>" href="<?= e(url(['page' => 'trials', 'q' => $ts, 'f' => 'active'])) ?>">Active <b><?= $nA ?></b></a>
        <a class="chip <?= $tf === 'expired' ? 'on' : '' ?>" href="<?= e(url(['page' => 'trials', 'q' => $ts, 'f' => 'expired'])) ?>">Expired <b><?= $nE ?></b></a>
      </div>
      <form method="get" class="relative ml-auto w-full sm:w-auto" role="search">
        <input type="hidden" name="page" value="trials"><?php if ($tf): ?><input type="hidden" name="f" value="<?= e($tf) ?>"><?php endif; ?>
        <span class="absolute left-3 top-1/2 -translate-y-1/2 muted"><?= icon('search', 'w-4 h-4') ?></span>
        <input type="search" name="q" value="<?= e($ts) ?>" placeholder="Machine ID" class="input sm:w-64" style="padding-left:2.2rem" aria-label="Search trials">
      </form>
    </div>
    <section class="card">
      <div class="tbl-wrap"><table class="tbl">
        <thead><tr><th>Machine</th><th>Started</th><th>Expires</th><th>Remaining</th><th>Last seen</th></tr></thead>
        <tbody>
        <?php foreach ($trials as $t): $dl = (int)$t['dl']; ?>
        <tr>
          <td><span class="key" title="<?= e($t['machine_id']) ?>"><?= e(substr($t['machine_id'], 0, 16)) ?>…</span></td>
          <td class="muted"><?= e(fmt_date($t['started_at'])) ?></td>
          <td class="muted"><?= e(fmt_date($t['expires_at'])) ?></td>
          <td><?= $dl > 0 ? pill($dl . ' days left', $dl <= 3 ? 'warn' : 'ok') : pill('Expired', 'mute') ?></td>
          <td class="muted"><?= e(fmt_date($t['last_seen_at'])) ?></td>
        </tr>
        <?php endforeach; ?>
        <?php if (!$trials): ?><tr><td colspan="5"><?= empty_state('trials', 'No trials found', 'Trial registrations from the app show up here.') ?></td></tr><?php endif; ?>
        </tbody>
      </table></div>
    </section>

<?php
/* ════════════════════════════════════════════════════════════
   SYSTEM HEALTH
════════════════════════════════════════════════════════════ */
elseif ($page === 'health'):
    $dbOk = false; $dbVer = '—'; $dbTables = 0;
    try {
        $dbVer = (string)qv("SELECT VERSION()");
        $dbTables = (int)qv("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema=DATABASE()");
        $dbOk = true;
    } catch (Exception $ex) { /* surfaced via $dbOk */ }
    $df = (float)@disk_free_space('/'); $dtot = (float)@disk_total_space('/');
    $dpct = $dtot > 0 ? (int)round(($dtot - $df) / $dtot * 100) : 0;
    $diskTone = $dpct > 85 ? 'bad' : ($dpct > 60 ? 'warn' : 'ok');
    $tsizes = [];
    try { $tsizes = q("SELECT table_name AS tn, ROUND((data_length + index_length) / 1024 / 1024, 2) AS mb FROM information_schema.tables WHERE table_schema=DATABASE() ORDER BY (data_length + index_length) DESC LIMIT 5"); }
    catch (Exception $ex) { /* skip */ }
?>
    <div class="grid gap-5 md:grid-cols-3 mb-5">
      <section class="card card-pad">
        <div class="flex items-center justify-between mb-2"><span class="soft font-medium">PHP</span><?= pill('Running', 'ok') ?></div>
        <div class="text-2xl font-semibold tnum"><?= e(PHP_VERSION) ?></div>
        <div class="hint mb-3">Peak memory <?= round(memory_get_peak_usage(true) / 1048576, 1) ?> MB</div>
        <?php foreach (['pdo_mysql', 'json', 'mbstring', 'openssl'] as $ext): $on = extension_loaded($ext); ?>
        <div class="flex items-center gap-2 soft"><span style="color:var(--<?= $on ? 'ok' : 'bad' ?>)"><?= icon($on ? 'check' : 'x', 'w-3.5 h-3.5') ?></span><span class="mono" style="font-size:12px"><?= $ext ?></span></div>
        <?php endforeach; ?>
      </section>
      <section class="card card-pad">
        <div class="flex items-center justify-between mb-2"><span class="soft font-medium">Database</span><?= pill($dbOk ? 'Connected' : 'Error', $dbOk ? 'ok' : 'bad') ?></div>
        <div class="text-2xl font-semibold">MySQL</div>
        <div class="hint mb-3"><?= e($dbVer) ?> · <?= $dbTables ?> tables</div>
        <?php foreach ($tsizes as $ts2): ?><div class="flex justify-between soft"><span class="mono" style="font-size:12px"><?= e($ts2['tn']) ?></span><span class="tnum"><?= e($ts2['mb']) ?> MB</span></div><?php endforeach; ?>
      </section>
      <section class="card card-pad">
        <div class="flex items-center justify-between mb-2"><span class="soft font-medium">Disk</span><?= pill($dpct . '% used', $diskTone) ?></div>
        <div class="text-2xl font-semibold tnum"><?= round($df / 1073741824, 1) ?> GB <span class="text-sm muted font-normal">free</span></div>
        <div class="hint mb-3">of <?= round($dtot / 1073741824, 1) ?> GB</div>
        <div class="bar" style="height:8px"><i style="width:<?= $dpct ?>%;background:var(--<?= $diskTone ?>)"></i></div>
      </section>
    </div>

    <div class="grid gap-5 md:grid-cols-2 mb-5">
      <section class="card card-pad">
        <h3 class="font-semibold mb-3">License tables</h3>
        <?php foreach (['license_plans', 'licenses', 'license_activations', 'license_trials', 'businesses'] as $tbl):
            try { $c = (int)qv("SELECT COUNT(*) FROM {$tbl}"); $ok = true; } catch (Exception $ex) { $c = 0; $ok = false; } ?>
        <div class="flex items-center justify-between py-1.5">
          <div class="flex items-center gap-2"><span style="color:var(--<?= $ok ? 'ok' : 'bad' ?>)"><?= icon($ok ? 'check' : 'x', 'w-3.5 h-3.5') ?></span><span class="mono" style="font-size:12px"><?= $tbl ?></span></div>
          <span class="hint tnum"><?= $ok ? number_format($c) . ' rows' : 'missing' ?></span>
        </div>
        <?php endforeach; ?>
      </section>
      <section class="card card-pad">
        <h3 class="font-semibold mb-3">Application</h3>
        <?php $jwt = defined('JWT_EXPIRY') ? (JWT_EXPIRY / 3600) . 'h' : '—';
        foreach ([['API version', cfg('APP_VERSION')], ['App name', cfg('APP_NAME')], ['Auth required', cfg('REQUIRE_AUTH', false) ? 'Yes' : 'No'], ['JWT expiry', $jwt], ['Server time', gmdate('Y-m-d H:i:s') . ' UTC']] as [$l, $v]): ?>
        <div class="flex justify-between py-1.5"><span class="soft"><?= e($l) ?></span><span class="font-medium"><?= e($v) ?></span></div>
        <?php endforeach; ?>
      </section>
    </div>

    <section class="card">
      <div class="card-h"><h3>Last 24 hours</h3></div>
      <?php
      $ev24 = q(
          "SELECT 'Activation' AS tp, a.activated_at AS ts, a.machine_id AS mid, l.customer_name AS who
             FROM license_activations a JOIN licenses l ON l.id = a.license_id
            WHERE a.activated_at >= DATE_SUB(UTC_TIMESTAMP(), INTERVAL 24 HOUR)
           UNION ALL
           SELECT 'Trial', started_at, machine_id, 'Trial user'
             FROM license_trials
            WHERE started_at >= DATE_SUB(UTC_TIMESTAMP(), INTERVAL 24 HOUR)
           ORDER BY ts DESC LIMIT 20"
      );
      if ($ev24): foreach ($ev24 as $ev): ?>
      <div class="flex items-center gap-3 px-5 py-2.5" style="border-bottom:1px solid var(--line-2)">
        <?= pill($ev['tp'], $ev['tp'] === 'Activation' ? 'info' : 'warn', false) ?>
        <span class="font-medium"><?= e($ev['who']) ?></span>
        <span class="key"><?= e(substr($ev['mid'], 0, 10)) ?>…</span>
        <span class="ml-auto hint"><?= e($ev['ts']) ?> UTC</span>
      </div>
      <?php endforeach; else: echo empty_state('health', 'No activity in the last 24 hours', 'New activations and trial starts will appear here.'); endif; ?>
    </section>

<?php endif; ?>

  </div>
</div>
<div id="toast" role="status" aria-live="polite"></div>
<?php endif; ?>

<script>
(function () {
  const root = document.documentElement;
  const $ = (s, c = document) => c.querySelector(s);

  // Theme
  const sun = $('#iconSun'), moon = $('#iconMoon');
  const sync = () => { const d = root.classList.contains('dark'); sun?.classList.toggle('hidden', d); moon?.classList.toggle('hidden', !d); };
  sync();
  $('#themeToggle')?.addEventListener('click', () => {
    root.classList.toggle('dark');
    localStorage.setItem('bf_theme', root.classList.contains('dark') ? 'dark' : 'light');
    sync();
  });

  // Mobile nav
  const rail = $('#rail'), scrim = $('#railScrim');
  const setRail = o => { rail?.classList.toggle('open', o); scrim?.classList.toggle('open', o); };
  $('#railToggle')?.addEventListener('click', () => setRail(true));
  scrim?.addEventListener('click', () => setRail(false));

  // Toast + copy
  const toast = $('#toast'); let tt;
  const say = m => { if (!toast) return; toast.textContent = m; toast.classList.add('show'); clearTimeout(tt); tt = setTimeout(() => toast.classList.remove('show'), 1800); };
  const copyText = async t => {
    try { await navigator.clipboard.writeText(t); return true; } catch (_) {
      const a = document.createElement('textarea'); a.value = t; a.style.position = 'fixed'; a.style.opacity = '0';
      document.body.appendChild(a); a.select(); const ok = document.execCommand('copy'); a.remove(); return ok;
    }
  };
  document.addEventListener('click', async ev => {
    const b = ev.target.closest('[data-copy]');
    if (b) { say((await copyText(b.dataset.copy)) ? (b.dataset.toast || 'Copied') : 'Copy failed — select the text manually'); return; }
    document.querySelectorAll('details.menu[open]').forEach(d => { if (!d.contains(ev.target)) d.open = false; });
  });

  // Confirm prompts on forms
  document.addEventListener('submit', ev => {
    const c = ev.target.dataset?.confirm;
    if (c && !confirm(c)) ev.preventDefault();
  });

  // Shortcuts: "/" search, "n" new license, Esc closes drawer
  document.addEventListener('keydown', ev => {
    const typing = /^(INPUT|TEXTAREA|SELECT)$/.test(document.activeElement?.tagName || '');
    if (ev.key === 'Escape') { $('[data-close]')?.click(); document.querySelectorAll('details.menu[open]').forEach(d => d.open = false); setRail(false); }
    if (typing || ev.metaKey || ev.ctrlKey || ev.altKey) return;
    if (ev.key === '/') { const s = $('#globalSearch') || $('input[type=search]'); if (s) { ev.preventDefault(); s.focus(); } }
    if (ev.key === 'n' && !$('#issueForm')) location.href = '?page=issue';
  });

  // Issue form live summary
  const f = $('#issueForm');
  if (f) {
    const days = () => {
      const c = parseInt(f.custom_days.value, 10);
      if (c > 0) return Math.min(c, 3650);
      const r = f.querySelector('[name=duration_days]:checked');
      return r ? parseInt(r.value, 10) : 365;
    };
    const upd = () => {
      const p = f.querySelector('[name=plan_code]:checked');
      const n = f.customer_name.value.trim();
      const pvName = $('#pvName'); pvName.textContent = n || 'Not entered yet'; pvName.classList.toggle('muted', !n);
      $('#pvPlan').textContent = p ? p.dataset.name + ' · KES ' + p.dataset.price + '/mo' : '—';
      $('#pvDev').textContent = p ? p.dataset.devices : '—';
      const d = new Date(Date.now() + days() * 864e5);
      $('#pvExp').textContent = d.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' }) + ' (' + days() + ' days)';
    };
    f.custom_days.addEventListener('input', () => { if (f.custom_days.value) f.querySelectorAll('[name=duration_days]').forEach(r => r.checked = false); });
    f.querySelectorAll('[name=duration_days]').forEach(r => r.addEventListener('change', () => { f.custom_days.value = ''; }));
    f.addEventListener('input', upd); f.addEventListener('change', upd); upd();
  }
})();
</script>
</body>
</html>