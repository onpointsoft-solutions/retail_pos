<?php
declare(strict_types=1);

require_once __DIR__ . '/../config/database.php';
require_once __DIR__ . '/../helpers/Response.php';
require_once __DIR__ . '/../middleware/AuthMiddleware.php';
require_once __DIR__ . '/../services/EtimsService.php';

/**
 * EtimsController — admin-only endpoints for eTIMS management.
 *
 * All routes require an ADMIN JWT (not a sync/license token).
 *
 * Routes registered in index.php:
 *   GET  /etims/businesses          → listBusinesses()
 *   GET  /etims/credentials/{bid}   → getCredentials()
 *   POST /etims/credentials         → saveCredentials()
 *   POST /etims/init/{bid}          → initDevice()
 *   POST /etims/sync-codes/{bid}    → syncCodes()
 *   POST /etims/retry/{bid}         → retryPending()
 *   GET  /etims/invoices            → listInvoices()   ?business_id=&status=&page=
 *   GET  /etims/stats               → stats()
 */
class EtimsController
{
    private PDO $db;

    public function __construct()
    {
        $this->db = Database::getConnection();
    }

    // ── GET /etims/businesses ─────────────────────────────────────────────────

    public function listBusinesses(array $payload): never
    {
        AuthMiddleware::requireRole($payload, 'ADMIN');

        $rows = $this->db->query(
            "SELECT b.id, b.name, b.status,
                    ec.tin_no, ec.bhf_id, ec.initialized, ec.environment,
                    ec.last_code_sync, ec.updated_at AS creds_updated,
                    (SELECT COUNT(*) FROM licenses l
                     WHERE l.business_id = b.id AND l.status = 'ACTIVE'
                       AND l.expires_at > UTC_TIMESTAMP()) AS active_licenses,
                    (SELECT COUNT(*) FROM etims_invoices ei
                     WHERE ei.business_id = b.id AND ei.etims_status = 'SUBMITTED') AS submitted_count,
                    (SELECT COUNT(*) FROM etims_invoices ei
                     WHERE ei.business_id = b.id AND ei.etims_status = 'FAILED') AS failed_count,
                    (SELECT COUNT(*) FROM etims_invoices ei
                     WHERE ei.business_id = b.id AND ei.etims_status = 'PENDING') AS pending_count
             FROM businesses b
             LEFT JOIN etims_credentials ec ON ec.business_id = b.id
             WHERE b.status = 'ACTIVE'
             ORDER BY b.name ASC"
        )->fetchAll(PDO::FETCH_ASSOC);

        Response::json(['businesses' => $rows]);
    }

    // ── GET /etims/credentials/{business_id} ─────────────────────────────────

    public function getCredentials(array $payload, array $params): never
    {
        AuthMiddleware::requireRole($payload, 'ADMIN');
        $bid = $this->validBusinessId($params['business_id'] ?? '');

        $row = $this->db->prepare(
            'SELECT business_id, tin_no, bhf_id, osdc_dvc_srl_no, initialized,
                    environment, last_code_sync, created_at, updated_at
             FROM etims_credentials WHERE business_id = ? LIMIT 1'
        );
        $row->execute([$bid]);
        $creds = $row->fetch(PDO::FETCH_ASSOC);

        // Never return osdc_key to the client
        Response::json(['credentials' => $creds ?: null]);
    }

    // ── POST /etims/credentials ───────────────────────────────────────────────

    public function saveCredentials(array $payload, array $body): never
    {
        AuthMiddleware::requireRole($payload, 'ADMIN');

        $bid    = $this->validBusinessId($body['business_id'] ?? '');
        $tin    = strtoupper(trim((string)($body['tin_no'] ?? '')));
        $bhfId  = trim((string)($body['bhf_id'] ?? '00'));
        $serial = trim((string)($body['osdc_dvc_srl_no'] ?? ''));
        $env    = in_array($body['environment'] ?? '', ['production', 'sandbox'], true)
                    ? $body['environment'] : 'sandbox';

        if (!$tin || !preg_match('/^[A-Z0-9]{9,15}$/', $tin)) {
            Response::error('Invalid KRA PIN (tin_no). Expected 9–15 alphanumeric characters.', 422);
        }
        if (!$bhfId) {
            Response::error('bhf_id (branch ID) is required.', 422);
        }

        // Verify business exists and has an active license
        $lic = $this->db->prepare(
            "SELECT id FROM licenses
             WHERE business_id = ? AND status = 'ACTIVE' AND expires_at > UTC_TIMESTAMP()
             LIMIT 1"
        );
        $lic->execute([$bid]);
        if (!$lic->fetch()) {
            Response::error(
                'This business has no active license. Issue a license before configuring eTIMS.',
                422
            );
        }

        // Auto-generate device serial if not supplied
        if (!$serial) {
            $serial = 'BIZF-' . strtoupper(substr(md5($bid . $bhfId), 0, 10));
        }

        $this->db->prepare(
            'INSERT INTO etims_credentials
             (business_id, tin_no, bhf_id, osdc_dvc_srl_no, environment, initialized)
             VALUES (?, ?, ?, ?, ?, 0)
             ON DUPLICATE KEY UPDATE
               tin_no          = VALUES(tin_no),
               bhf_id          = VALUES(bhf_id),
               osdc_dvc_srl_no = VALUES(osdc_dvc_srl_no),
               environment     = VALUES(environment),
               updated_at      = UTC_TIMESTAMP()'
        )->execute([$bid, $tin, $bhfId, $serial, $env]);

        Response::json([
            'message'        => 'eTIMS credentials saved.',
            'business_id'    => $bid,
            'osdc_dvc_srl_no'=> $serial,
        ]);
    }

    // ── POST /etims/init/{business_id} ────────────────────────────────────────

    public function initDevice(array $payload, array $params): never
    {
        AuthMiddleware::requireRole($payload, 'ADMIN');
        $bid = $this->validBusinessId($params['business_id'] ?? '');

        try {
            $etims  = new EtimsService($this->db, $bid);
            $result = $etims->initDevice();
            Response::json([
                'message'  => 'Device initialized successfully with KRA.',
                'osdc_key_preview' => substr($result['osdc_key'], 0, 8) . '…',
                'dvcSrlNo' => $result['dvcSrlNo'],
            ]);
        } catch (RuntimeException $e) {
            Response::error('eTIMS init failed: ' . $e->getMessage(), 500);
        }
    }

    // ── POST /etims/sync-codes/{business_id} ──────────────────────────────────

    public function syncCodes(array $payload, array $params): never
    {
        AuthMiddleware::requireRole($payload, 'ADMIN');
        $bid = $this->validBusinessId($params['business_id'] ?? '');

        try {
            $etims = new EtimsService($this->db, $bid);
            $etims->syncCodeList();
            Response::json(['message' => 'KRA code lists synced successfully.']);
        } catch (RuntimeException $e) {
            Response::error('Code sync failed: ' . $e->getMessage(), 500);
        }
    }

    // ── POST /etims/retry/{business_id} ──────────────────────────────────────

    public function retryPending(array $payload, array $params): never
    {
        AuthMiddleware::requireRole($payload, 'ADMIN');
        $bid = $this->validBusinessId($params['business_id'] ?? '');

        try {
            $etims = new EtimsService($this->db, $bid);
            $count = $etims->retryPending();
            Response::json(['message' => "Resubmitted {$count} pending invoice(s).", 'count' => $count]);
        } catch (RuntimeException $e) {
            Response::error('Retry failed: ' . $e->getMessage(), 500);
        }
    }

    // ── GET /etims/invoices ───────────────────────────────────────────────────

    public function listInvoices(array $payload): never
    {
        AuthMiddleware::requireRole($payload, 'ADMIN');

        $bid    = trim($_GET['business_id'] ?? '');
        $status = trim($_GET['status']      ?? '');
        $page   = max(1, (int)($_GET['page'] ?? 1));
        $limit  = 50;
        $offset = ($page - 1) * $limit;

        $where  = [];
        $binds  = [];
        if ($bid) {
            $where[] = 'ei.business_id = ?';
            $binds[] = $bid;
        }
        if ($status) {
            $where[] = 'ei.etims_status = ?';
            $binds[] = strtoupper($status);
        }
        $ws  = $where ? 'WHERE ' . implode(' AND ', $where) : '';
        $tot = (int)$this->db->prepare("SELECT COUNT(*) FROM etims_invoices ei {$ws}")
                             ->execute($binds) ? $this->db->prepare(
                                 "SELECT COUNT(*) FROM etims_invoices ei {$ws}"
                             ) : null;

        // Cleaner count query
        $cstmt = $this->db->prepare("SELECT COUNT(*) FROM etims_invoices ei {$ws}");
        $cstmt->execute($binds);
        $total = (int)$cstmt->fetchColumn();

        $stmt = $this->db->prepare(
            "SELECT ei.id, ei.business_id, b.name AS business_name,
                    ei.sale_id, ei.receipt_number, ei.etims_rcpt_no,
                    ei.etims_status, ei.kra_cu_sn, ei.etims_sign,
                    ei.error_message, ei.retry_count,
                    ei.submitted_at, ei.created_at
             FROM etims_invoices ei
             LEFT JOIN businesses b ON b.id = ei.business_id
             {$ws}
             ORDER BY ei.created_at DESC
             LIMIT {$limit} OFFSET {$offset}"
        );
        $stmt->execute($binds);

        Response::json([
            'invoices' => $stmt->fetchAll(PDO::FETCH_ASSOC),
            'total'    => $total,
            'page'     => $page,
            'pages'    => (int)ceil($total / $limit),
        ]);
    }

    // ── GET /etims/stats ──────────────────────────────────────────────────────

    public function stats(array $payload): never
    {
        AuthMiddleware::requireRole($payload, 'ADMIN');

        $today = gmdate('Y-m-d');
        $stats = [
            'submitted_today' => (int)$this->db->query(
                "SELECT COUNT(*) FROM etims_invoices
                 WHERE etims_status='SUBMITTED' AND DATE(submitted_at)='{$today}'"
            )->fetchColumn(),
            'pending_total' => (int)$this->db->query(
                "SELECT COUNT(*) FROM etims_invoices WHERE etims_status='PENDING'"
            )->fetchColumn(),
            'failed_total' => (int)$this->db->query(
                "SELECT COUNT(*) FROM etims_invoices WHERE etims_status='FAILED'"
            )->fetchColumn(),
            'submitted_total' => (int)$this->db->query(
                "SELECT COUNT(*) FROM etims_invoices WHERE etims_status='SUBMITTED'"
            )->fetchColumn(),
            'businesses_initialized' => (int)$this->db->query(
                "SELECT COUNT(*) FROM etims_credentials WHERE initialized=1"
            )->fetchColumn(),
            'businesses_configured' => (int)$this->db->query(
                "SELECT COUNT(*) FROM etims_credentials"
            )->fetchColumn(),
        ];

        Response::json($stats);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private function validBusinessId(string $bid): string
    {
        $bid = trim($bid);
        if (!preg_match(
            '/^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i',
            $bid
        )) {
            Response::error('Invalid business_id.', 422);
        }
        return strtolower($bid);
    }
}
