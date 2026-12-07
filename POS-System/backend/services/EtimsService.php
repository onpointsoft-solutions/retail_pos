<?php
declare(strict_types=1);

/**
 * EtimsService — KRA eTIMS VSCU API client.
 *
 * Each instance is scoped to ONE business. The constructor loads that business's
 * credentials from etims_credentials and throws if none exist.
 *
 * KRA API reference:
 *   Sandbox:    https://etims-sbx.kra.go.ke/etims-api/
 *   Production: https://etims.kra.go.ke/etims-api/
 *
 * Every request uses: POST {base}/{endpoint}
 *   Headers: Content-Type: application/json
 *            Authorization: Bearer {osdc_key}
 *
 * Response envelope:
 *   { "resultCd": "000", "resultMsg": "...", "resultDt": "...", "data": { ... } }
 *   resultCd "000" = success; anything else = error.
 */
class EtimsService
{
    private PDO    $db;
    private string $businessId;
    private array  $creds; // row from etims_credentials

    // KRA item classification fallback (retail general merchandise)
    private const DEFAULT_ITEM_CLS = '5020230602';

    // KRA tax type codes
    private const TAX_B = 'B'; // 16% VAT (standard)
    private const TAX_E = 'E'; // VAT exempt

    // Connect/read timeouts in seconds
    private const TIMEOUT_CONNECT = 8;
    private const TIMEOUT_READ    = 20;

    // ── Constructor ───────────────────────────────────────────────────────────

    public function __construct(PDO $db, string $businessId)
    {
        $this->db         = $db;
        $this->businessId = $businessId;

        $stmt = $db->prepare('SELECT * FROM etims_credentials WHERE business_id = ? LIMIT 1');
        $stmt->execute([$businessId]);
        $creds = $stmt->fetch(PDO::FETCH_ASSOC);

        if (!$creds) {
            throw new RuntimeException(
                "No eTIMS credentials configured for business {$businessId}. " .
                "Set them up in the admin panel under eTIMS → Credentials."
            );
        }
        $this->creds = $creds;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * One-time device registration with KRA.
     * Stores the returned osdc_key and sets initialized = 1.
     *
     * @return array { osdc_key, dvcSrlNo, resultMsg }
     * @throws RuntimeException on KRA error
     */
    public function initDevice(): array
    {
        $payload = [
            'tin'      => $this->creds['tin_no'],
            'bhfId'    => $this->creds['bhf_id'],
            'dvcSrlNo' => $this->creds['osdc_dvc_srl_no'],
        ];

        $result = $this->post('selectInitOsdcInfo', $payload);
        $data   = $result['data'] ?? [];

        $key = $data['info']['mrcNo'] ?? ($data['mrcNo'] ?? '');
        if (empty($key)) {
            // Some sandbox environments return the key directly
            $key = $result['resultMsg'] ?? '';
        }

        $this->db->prepare(
            'UPDATE etims_credentials
             SET osdc_key = ?, initialized = 1, updated_at = UTC_TIMESTAMP()
             WHERE business_id = ?'
        )->execute([$key, $this->businessId]);

        $this->creds['osdc_key']    = $key;
        $this->creds['initialized'] = 1;

        return [
            'osdc_key'  => $key,
            'dvcSrlNo'  => $this->creds['osdc_dvc_srl_no'],
            'resultMsg' => $result['resultMsg'] ?? 'Device initialized',
        ];
    }

    /**
     * Sync KRA code lists (item classification, tax types, unit codes).
     * Results are cached in etims_code_cache; call daily.
     */
    public function syncCodeList(): void
    {
        $this->requireInitialized();

        $typesToFetch = [
            'itemClsCd' => 0,  // root level (all classification codes)
            'taxTyCd'   => 0,
            'unityCd'   => 0,
            'prchrAcptcYn' => 0,
        ];

        foreach (array_keys($typesToFetch) as $codeType) {
            try {
                $result = $this->post('selectCodeList', [
                    'tin'      => $this->creds['tin_no'],
                    'bhfId'    => $this->creds['bhf_id'],
                    'lastReqDt' => '20200101000000',
                ]);
                $codes = $result['data']['clsList'] ?? [];

                foreach ($codes as $entry) {
                    $code = (string)($entry['cd']   ?? $entry['code']   ?? '');
                    $name = (string)($entry['cdNm'] ?? $entry['cdnm']   ?? $entry['name'] ?? '');
                    if (!$code) continue;
                    $this->db->prepare(
                        'INSERT INTO etims_code_cache (business_id, code_type, code, name, raw_json)
                         VALUES (?, ?, ?, ?, ?)
                         ON DUPLICATE KEY UPDATE name = VALUES(name), raw_json = VALUES(raw_json)'
                    )->execute([
                        $this->businessId,
                        $codeType,
                        $code,
                        $name,
                        json_encode($entry),
                    ]);
                }
                break; // selectCodeList returns all types at once
            } catch (RuntimeException $e) {
                // Non-fatal — codes will be re-fetched on next scheduled sync
                error_log("[EtimsService] Code sync failed: " . $e->getMessage());
            }
        }

        $this->db->prepare(
            'UPDATE etims_credentials SET last_code_sync = UTC_TIMESTAMP() WHERE business_id = ?'
        )->execute([$this->businessId]);
    }

    /**
     * Register a product with KRA (saveItem).
     * Returns the KRA-assigned itemCd and updates the products row.
     *
     * @param array $product  Row from products table
     * @return string         KRA itemCd
     */
    public function registerItem(array $product): string
    {
        $this->requireInitialized();

        $unitCd = $this->mapUnit((string)($product['unit'] ?? 'pcs'));
        $clsCd  = $product['etims_cls_cd'] ?: self::DEFAULT_ITEM_CLS;
        $taxCd  = ((float)($product['tax_rate'] ?? 0)) > 0 ? self::TAX_B : self::TAX_E;

        $payload = [
            'tin'        => $this->creds['tin_no'],
            'bhfId'      => $this->creds['bhf_id'],
            'itemCd'     => '',                            // KRA generates this
            'itemClsCd'  => $clsCd,
            'itemTyCd'   => '1',                           // 1 = finished goods
            'itemNm'     => mb_substr((string)($product['name'] ?? ''), 0, 100),
            'itemStdNm'  => mb_substr((string)($product['name'] ?? ''), 0, 100),
            'orgnNatCd'  => 'KE',
            'pkgUnitCd'  => $unitCd,
            'qtyUnitCd'  => $unitCd,
            'taxTyCd'    => $taxCd,
            'btchNo'     => null,
            'bcd'        => $product['barcode'] ?? null,
            'dftPrc'     => (float)($product['selling_price'] ?? 0),
            'addInfo'    => null,
            'sftyQty'    => (int)($product['minimum_stock'] ?? 0),
            'isrcAplcbYn'=> 'N',
            'regrNm'     => 'BizFlowPOS',
            'regrId'     => 'bizflow',
            'modrNm'     => 'BizFlowPOS',
            'modrId'     => 'bizflow',
        ];

        $result = $this->post('saveItem', $payload);
        $itemCd = (string)($result['data']['itemCd'] ?? $result['data']['item']['itemCd'] ?? '');

        if ($itemCd) {
            $this->db->prepare(
                'UPDATE products SET etims_item_cd = ?, etims_cls_cd = ?, etims_registered = 1
                 WHERE id = ?'
            )->execute([$itemCd, $clsCd, $product['id']]);
        }

        return $itemCd;
    }

    /**
     * Submit a completed tax invoice to KRA (saveTrnsSalesOsdc).
     *
     * @param array $sale   Row from sales table
     * @param array $items  Rows from sale_items for this sale
     * @return array        { rcptNo, intrlData, resultMsg }
     */
    public function submitInvoice(array $sale, array $items): array
    {
        $this->requireInitialized();

        $salesDt     = $this->kraDate($sale['created_at'] ?? gmdate('Y-m-d H:i:s'));
        $stockRlsDt  = $this->kraDateTime($sale['created_at'] ?? gmdate('Y-m-d H:i:s'));

        // Build item list — each item must reference a registered itemCd
        $itemList  = [];
        $itemSeq   = 1;
        $totTaxblAmt = 0.0;
        $totTaxAmt   = 0.0;
        $totAmt      = 0.0;

        foreach ($items as $item) {
            $qty      = (int)($item['quantity'] ?? 1);
            $prc      = (float)($item['unit_price'] ?? 0);
            $disc     = (float)($item['discount'] ?? 0);
            $taxRate  = (float)($item['tax_rate'] ?? 0);
            $splyAmt  = round($prc * $qty - $disc, 2);
            $taxblAmt = $taxRate > 0 ? round($splyAmt / (1 + $taxRate / 100), 2) : $splyAmt;
            $taxAmt   = round($splyAmt - $taxblAmt, 2);
            $lineTot  = round($splyAmt, 2);

            $totTaxblAmt += $taxblAmt;
            $totTaxAmt   += $taxAmt;
            $totAmt      += $lineTot;

            // Look up registered itemCd; fall back to unregistered placeholder
            $itemCd = $this->getItemCd($item['product_id'] ?? '');

            $itemList[] = [
                'itemSeq'    => $itemSeq++,
                'itemCd'     => $itemCd,
                'itemClsCd'  => self::DEFAULT_ITEM_CLS,
                'itemNm'     => mb_substr((string)($item['product_name'] ?? ''), 0, 100),
                'bcd'        => null,
                'pkgUnitCd'  => 'U',
                'pkg'        => $qty,
                'qtyUnitCd'  => 'U',
                'qty'        => $qty,
                'prc'        => $prc,
                'splyAmt'    => $splyAmt,
                'dcRt'       => 0,
                'dcAmt'      => $disc,
                'isrccCd'    => null,
                'isrccNm'    => null,
                'isrcRt'     => null,
                'isrcAmt'    => null,
                'taxTyCd'    => $taxRate > 0 ? self::TAX_B : self::TAX_E,
                'taxblAmt'   => $taxblAmt,
                'taxAmt'     => $taxAmt,
                'totAmt'     => $lineTot,
            ];
        }

        // Sequence number: use a counter stored per business in app_settings
        $invcNo = $this->nextInvoiceSequence();

        $payload = [
            'tin'        => $this->creds['tin_no'],
            'bhfId'      => $this->creds['bhf_id'],
            'invcNo'     => $invcNo,
            'orgInvcNo'  => 0,
            'cisInvcNo'  => null,
            'trdInvcNo'  => (string)($sale['receipt_number'] ?? ''),
            'rcptTyCd'   => 'S',  // S = Sale
            'pmtTyCd'    => $this->mapPaymentType((string)($sale['payment_method'] ?? 'CASH')),
            'salesSttsCd'=> '02', // 02 = approved
            'cfmDt'      => $stockRlsDt,
            'salesDt'    => $salesDt,
            'stockRlsDt' => $stockRlsDt,
            'cnclReqDt'  => null,
            'cnclDt'     => null,
            'rfdDt'      => null,
            'rfdRsnCd'   => null,
            'totItemCnt' => count($itemList),
            'taxblAmtA'  => 0,
            'taxblAmtB'  => round($totTaxblAmt, 2),
            'taxblAmtC'  => 0,
            'taxblAmtD'  => 0,
            'taxblAmtE'  => 0,
            'taxRtA'     => 0,
            'taxRtB'     => 16,
            'taxRtC'     => 0,
            'taxRtD'     => 0,
            'taxRtE'     => 0,
            'taxAmtA'    => 0,
            'taxAmtB'    => round($totTaxAmt, 2),
            'taxAmtC'    => 0,
            'taxAmtD'    => 0,
            'taxAmtE'    => 0,
            'totTaxblAmt'=> round($totTaxblAmt, 2),
            'totTaxAmt'  => round($totTaxAmt, 2),
            'totAmt'     => round($totAmt, 2),
            'prchrAcptcYn'=> 'N',
            'remark'     => null,
            'regrId'     => 'bizflow',
            'regrNm'     => 'BizFlowPOS',
            'modrId'     => 'bizflow',
            'modrNm'     => 'BizFlowPOS',
            'receipt'    => [
                'custTin'    => null,
                'custMblNo'  => null,
                'rptNo'      => $invcNo,
                'rcptPbctDt' => $stockRlsDt,
                'trdeNm'     => null,
                'adrs'       => null,
                'topMsg'     => 'BizFlow POS',
                'btmMsg'     => 'Thank you for your purchase',
                'prchrAcptcYn' => 'N',
            ],
            'itemList' => $itemList,
        ];

        $result  = $this->post('saveTrnsSalesOsdc', $payload);
        $rcptNo  = (string)($result['data']['rcptNo']   ?? $result['data']['receipt']['rcptNo'] ?? $invcNo);
        $intrlData = (string)($result['data']['intrlData'] ?? $result['data']['vsdcRcptPbctDate'] ?? '');
        $cuSn    = (string)($result['data']['cuSn']     ?? '');

        // Record in etims_invoices
        $this->db->prepare(
            'INSERT INTO etims_invoices
             (business_id, sale_id, receipt_number, etims_rcpt_no, etims_status,
              kra_cu_sn, etims_sign, submitted_at)
             VALUES (?, ?, ?, ?, \'SUBMITTED\', ?, ?, UTC_TIMESTAMP())
             ON DUPLICATE KEY UPDATE
               etims_rcpt_no = VALUES(etims_rcpt_no),
               etims_status  = \'SUBMITTED\',
               kra_cu_sn     = VALUES(kra_cu_sn),
               etims_sign    = VALUES(etims_sign),
               submitted_at  = UTC_TIMESTAMP()'
        )->execute([
            $this->businessId,
            $sale['id'],
            $sale['receipt_number'],
            $rcptNo,
            $cuSn,
            $intrlData,
        ]);

        return [
            'rcptNo'    => $rcptNo,
            'intrlData' => $intrlData,
            'cuSn'      => $cuSn,
            'resultMsg' => $result['resultMsg'] ?? 'Invoice submitted',
        ];
    }

    /**
     * Re-submit all PENDING/FAILED invoices for this business (up to 50 at once).
     * Returns count of successfully re-submitted invoices.
     */
    public function retryPending(): int
    {
        $this->requireInitialized();

        $rows = $this->db->prepare(
            "SELECT ei.sale_id, s.receipt_number, s.payment_method, s.created_at
             FROM etims_invoices ei
             JOIN sales s ON s.id = ei.sale_id
             WHERE ei.business_id = ?
               AND ei.etims_status IN ('PENDING','FAILED')
               AND ei.retry_count < 5
             ORDER BY ei.created_at ASC
             LIMIT 50"
        );
        $rows->execute([$this->businessId]);
        $pending = $rows->fetchAll(PDO::FETCH_ASSOC);

        $submitted = 0;
        foreach ($pending as $row) {
            try {
                $sale  = $this->db->prepare('SELECT * FROM sales WHERE id = ? LIMIT 1');
                $sale->execute([$row['sale_id']]);
                $saleRow = $sale->fetch(PDO::FETCH_ASSOC);
                if (!$saleRow) continue;

                $items = $this->db->prepare('SELECT * FROM sale_items WHERE sale_id = ?');
                $items->execute([$row['sale_id']]);
                $itemRows = $items->fetchAll(PDO::FETCH_ASSOC);

                $this->submitInvoice($saleRow, $itemRows);
                $submitted++;
            } catch (RuntimeException $e) {
                // Increment retry count, store error
                $this->db->prepare(
                    "UPDATE etims_invoices
                     SET retry_count = retry_count + 1,
                         etims_status = 'FAILED',
                         error_message = ?,
                         updated_at = UTC_TIMESTAMP()
                     WHERE sale_id = ? AND business_id = ?"
                )->execute([$e->getMessage(), $row['sale_id'], $this->businessId]);
            }
        }
        return $submitted;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private function requireInitialized(): void
    {
        if (empty($this->creds['initialized'])) {
            throw new RuntimeException(
                'eTIMS device not initialized for this business. ' .
                'Go to Admin → eTIMS and click "Initialize Device".'
            );
        }
    }

    private function getItemCd(string $productId): string
    {
        if (!$productId) return '';
        $stmt = $this->db->prepare(
            'SELECT etims_item_cd FROM products WHERE id = ? AND business_id = ? LIMIT 1'
        );
        $stmt->execute([$productId, $this->businessId]);
        return (string)($stmt->fetchColumn() ?: '');
    }

    private function nextInvoiceSequence(): int
    {
        // Store per-business invoice counter in app_settings
        $key = 'etims_invoice_seq';
        $stmt = $this->db->prepare(
            'SELECT value FROM app_settings WHERE business_id = ? AND `key` = ? LIMIT 1'
        );
        $stmt->execute([$this->businessId, $key]);
        $current = (int)($stmt->fetchColumn() ?: 0);
        $next    = $current + 1;

        $this->db->prepare(
            'INSERT INTO app_settings (business_id, `key`, value)
             VALUES (?, ?, ?)
             ON DUPLICATE KEY UPDATE value = VALUES(value)'
        )->execute([$this->businessId, $key, (string)$next]);

        return $next;
    }

    private function mapPaymentType(string $method): string
    {
        return match (strtoupper($method)) {
            'MPESA'        => '05',
            'CARD', 'VISA' => '04',
            'CREDIT'       => '06',
            'CHEQUE'       => '03',
            'TRANSFER'     => '02',
            default        => '01', // CASH
        };
    }

    private function mapUnit(string $unit): string
    {
        return match (strtolower(trim($unit))) {
            'kg'      => 'KG',
            'g', 'gm' => 'GRM',
            'litres', 'litre', 'liter', 'l' => 'LTR',
            'ml'      => 'MLT',
            'metres', 'metre', 'meter', 'm' => 'MTR',
            'cm'      => 'CMT',
            'boxes', 'box' => 'BX',
            'dozens', 'dozen' => 'DZN',
            'pairs', 'pair'   => 'PR',
            'bars', 'bar'     => 'BAR',
            default   => 'U',   // unit / pieces
        };
    }

    private function kraDate(string $dateTime): string
    {
        // KRA date format: YYYYMMDD
        $ts = strtotime($dateTime . (str_contains($dateTime, 'T') ? '' : ' UTC'));
        return $ts ? gmdate('Ymd', $ts) : gmdate('Ymd');
    }

    private function kraDateTime(string $dateTime): string
    {
        // KRA datetime format: YYYYMMDDHHmmss
        $ts = strtotime($dateTime . (str_contains($dateTime, 'T') ? '' : ' UTC'));
        return $ts ? gmdate('YmdHis', $ts) : gmdate('YmdHis');
    }

    // ── HTTP layer ────────────────────────────────────────────────────────────

    /**
     * POST to a KRA eTIMS endpoint.
     * Uses curl for reliability; falls back to file_get_contents if curl unavailable.
     *
     * @throws RuntimeException on HTTP error or KRA resultCd != '000'
     */
    private function post(string $endpoint, array $body): array
    {
        $url     = rtrim($this->kraBaseUrl(), '/') . '/' . $endpoint;
        $json    = json_encode($body, JSON_UNESCAPED_UNICODE);
        $headers = [
            'Content-Type: application/json',
            'Accept: application/json',
        ];
        if (!empty($this->creds['osdc_key'])) {
            $headers[] = 'Authorization: Bearer ' . $this->creds['osdc_key'];
        }

        if (function_exists('curl_init')) {
            $ch = curl_init($url);
            curl_setopt_array($ch, [
                CURLOPT_POST           => true,
                CURLOPT_POSTFIELDS     => $json,
                CURLOPT_HTTPHEADER     => $headers,
                CURLOPT_RETURNTRANSFER => true,
                CURLOPT_CONNECTTIMEOUT => self::TIMEOUT_CONNECT,
                CURLOPT_TIMEOUT        => self::TIMEOUT_READ,
                CURLOPT_SSL_VERIFYPEER => true,
            ]);
            $raw    = curl_exec($ch);
            $status = (int)curl_getinfo($ch, CURLINFO_HTTP_CODE);
            $err    = curl_error($ch);
            curl_close($ch);

            if ($raw === false) {
                throw new RuntimeException("KRA eTIMS connection failed: {$err}");
            }
        } else {
            // Fallback: stream context
            $ctx = stream_context_create([
                'http' => [
                    'method'  => 'POST',
                    'header'  => implode("\r\n", $headers),
                    'content' => $json,
                    'timeout' => self::TIMEOUT_READ,
                    'ignore_errors' => true,
                ],
                'ssl' => ['verify_peer' => true],
            ]);
            $raw    = file_get_contents($url, false, $ctx);
            $hdrs   = $http_response_header ?? [];
            $status = 200;
            foreach ($hdrs as $h) {
                if (preg_match('#HTTP/\S+\s+(\d+)#', $h, $m)) {
                    $status = (int)$m[1];
                }
            }
            if ($raw === false) {
                throw new RuntimeException("KRA eTIMS request failed (stream). Check network.");
            }
        }

        $decoded = json_decode($raw, true);
        if (!is_array($decoded)) {
            throw new RuntimeException("KRA eTIMS returned non-JSON (HTTP {$status}): " . substr($raw, 0, 300));
        }

        $resultCd = (string)($decoded['resultCd'] ?? '');
        if ($status >= 400 || ($resultCd !== '' && $resultCd !== '000')) {
            $msg = $decoded['resultMsg'] ?? $decoded['message'] ?? "KRA error (HTTP {$status}, code {$resultCd})";
            throw new RuntimeException("KRA eTIMS error [{$resultCd}]: {$msg}");
        }

        return $decoded;
    }

    private function kraBaseUrl(): string
    {
        return ($this->creds['environment'] ?? 'sandbox') === 'production'
            ? 'https://etims.kra.go.ke/etims-api/'
            : 'https://etims-sbx.kra.go.ke/etims-api/';
    }
}
