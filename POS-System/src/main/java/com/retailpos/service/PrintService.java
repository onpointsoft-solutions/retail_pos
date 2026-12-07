package com.retailpos.service;

import com.retailpos.model.AppSettings;
import com.retailpos.model.JobCard;
import com.retailpos.model.PurchaseOrder;
import com.retailpos.model.Quotation;
import com.retailpos.model.Sale;
import com.retailpos.repository.CustomerRepository;
import com.retailpos.repository.SaleRepository;
import com.retailpos.util.BarcodeUtil;
import javax.print.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.print.*;
import java.time.format.DateTimeFormatter;
import java.nio.file.Path;
import java.util.*;
import java.util.List;

/**
 * PrintService — handles thermal receipt printing and PDF receipt generation.
 *
 * Receipts include:
 *   • Store branding (logo, name, address, phone, KRA PIN, website)
 *   • Custom lines 1 & 2
 *   • Receipt number, date, cashier name (optional)
 *   • Customer name + phone + loyalty points (optional, when customer attached)
 *   • All line items with quantity, unit price, line total
 *   • Subtotal, discount, VAT breakdown (optional), grand total
 *   • Payment method, cash tendered & change (for cash), M-Pesa / card reference
 *   • QR code of receipt number (optional)
 *   • Barcode (optional)
 *   • Footer message, website, trailing blank lines for tear-off
 */
public class PrintService {

    private static PrintService instance;
    private final SaleRepository     saleRepo     = new SaleRepository();
    private final CustomerRepository customerRepo = new CustomerRepository();

    private PrintService() {}

    public static synchronized PrintService getInstance() {
        if (instance == null) instance = new PrintService();
        return instance;
    }

    public List<String> getAvailablePrinters() {
        List<String> names = new ArrayList<>();
        javax.print.PrintService[] services = PrintServiceLookup.lookupPrintServices(null, null);
        for (javax.print.PrintService ps : services) names.add(ps.getName());
        return names;
    }

    // ── Thermal receipt ───────────────────────────────────────────────────────

    public void printReceipt(Sale sale, AppSettings settings) {
        // Enrich sale with customer data if customer is attached
        Sale enriched = enrich(sale, settings);
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName("Receipt-" + enriched.getReceiptNumber());
        configurePrinter(job, settings.getPrinterName());
        job.setPrintable(new ReceiptPrintable(enriched, settings),
            createPageFormat(settings.getPaperWidth()));
        try {
            job.print();
        } catch (PrinterException e) {
            throw new RuntimeException("Print failed: " + e.getMessage(), e);
        }
    }

    public void reprintReceipt(String saleId, AppSettings settings) throws Exception {
        Sale sale = saleRepo.findById(saleId)
            .orElseThrow(() -> new Exception("Sale not found: " + saleId));
        printReceipt(sale, settings);
    }

    // ── PDF receipt ───────────────────────────────────────────────────────────

    public Path saveReceiptPdf(Sale sale, AppSettings settings) throws Exception {
        Sale enriched = enrich(sale, settings);
        String safe = enriched.getReceiptNumber().replaceAll("[^A-Za-z0-9_-]", "_");
        String ts   = java.time.LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS"));
        Path file = com.retailpos.util.AppPaths.receiptDirectory()
            .resolve("Receipt_" + safe + "_" + ts + ".pdf");

        com.itextpdf.text.Document doc =
            new com.itextpdf.text.Document(com.itextpdf.text.PageSize.A6);
        com.itextpdf.text.pdf.PdfWriter.getInstance(doc,
            new java.io.FileOutputStream(file.toFile()));
        doc.open();

        com.itextpdf.text.Font boldLg =
            new com.itextpdf.text.Font(com.itextpdf.text.Font.FontFamily.HELVETICA, 14, com.itextpdf.text.Font.BOLD);
        com.itextpdf.text.Font boldSm =
            new com.itextpdf.text.Font(com.itextpdf.text.Font.FontFamily.HELVETICA,  9, com.itextpdf.text.Font.BOLD);
        com.itextpdf.text.Font norm =
            new com.itextpdf.text.Font(com.itextpdf.text.Font.FontFamily.HELVETICA,  9);
        com.itextpdf.text.Font small =
            new com.itextpdf.text.Font(com.itextpdf.text.Font.FontFamily.HELVETICA,  8);
        com.itextpdf.text.Font muted =
            new com.itextpdf.text.Font(com.itextpdf.text.Font.FontFamily.HELVETICA,  8,
                com.itextpdf.text.Font.NORMAL,
                new com.itextpdf.text.BaseColor(100, 100, 100));

        // ── Logo ──────────────────────────────────────────────────────────────
        if (settings.getLogoPath() != null && !settings.getLogoPath().isBlank()) {
            try {
                com.itextpdf.text.Image img =
                    com.itextpdf.text.Image.getInstance(settings.getLogoPath());
                img.scaleToFit(60, 40);
                img.setAlignment(com.itextpdf.text.Image.ALIGN_CENTER);
                doc.add(img);
            } catch (Exception ignored) {}
        }

        // ── Store header ──────────────────────────────────────────────────────
        para(doc, settings.getStoreName(), boldLg, com.itextpdf.text.Element.ALIGN_CENTER);
        if (!settings.getStoreAddress().isBlank())
            para(doc, settings.getStoreAddress(), small, com.itextpdf.text.Element.ALIGN_CENTER);
        if (!settings.getStorePhone().isBlank())
            para(doc, "Tel: " + settings.getStorePhone(), small, com.itextpdf.text.Element.ALIGN_CENTER);
        if (!settings.getKraPin().isBlank())
            para(doc, "KRA PIN: " + settings.getKraPin(), small, com.itextpdf.text.Element.ALIGN_CENTER);
        if (!settings.getReceiptCustomLine1().isBlank())
            para(doc, settings.getReceiptCustomLine1(), small, com.itextpdf.text.Element.ALIGN_CENTER);
        if (!settings.getReceiptCustomLine2().isBlank())
            para(doc, settings.getReceiptCustomLine2(), small, com.itextpdf.text.Element.ALIGN_CENTER);
        doc.add(new com.itextpdf.text.Chunk(com.itextpdf.text.Chunk.NEWLINE));

        // ── Receipt identity ──────────────────────────────────────────────────
        para(doc, "RECEIPT", boldSm, com.itextpdf.text.Element.ALIGN_LEFT);
        para(doc, "Receipt #: " + enriched.getReceiptNumber(), norm,
            com.itextpdf.text.Element.ALIGN_LEFT);
        if (enriched.getCreatedAt() != null)
            para(doc, "Date: " + DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm")
                .format(enriched.getCreatedAt()), norm, com.itextpdf.text.Element.ALIGN_LEFT);
        if (settings.isShowCashierOnReceipt() && enriched.getCashierName() != null)
            para(doc, "Cashier: " + enriched.getCashierName(), norm,
                com.itextpdf.text.Element.ALIGN_LEFT);

        // ── Customer block ────────────────────────────────────────────────────
        if (settings.isShowCustomerOnReceipt()
                && enriched.getCustomerName() != null
                && !enriched.getCustomerName().isBlank()) {
            para(doc, "Customer: " + enriched.getCustomerName(), norm,
                com.itextpdf.text.Element.ALIGN_LEFT);
            if (enriched.getCustomerPhone() != null && !enriched.getCustomerPhone().isBlank())
                para(doc, "Phone: " + enriched.getCustomerPhone(), norm,
                    com.itextpdf.text.Element.ALIGN_LEFT);
        }
        doc.add(new com.itextpdf.text.Chunk(com.itextpdf.text.Chunk.NEWLINE));

        // ── Items table ───────────────────────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable tbl =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{3f, 1f, 1.2f, 1.5f});
        tbl.setWidthPercentage(100);
        for (String h : new String[]{"Item", "Qty", "Price", "Total"}) {
            com.itextpdf.text.pdf.PdfPCell cell =
                new com.itextpdf.text.pdf.PdfPCell(
                    new com.itextpdf.text.Phrase(h, boldSm));
            cell.setBorder(com.itextpdf.text.Rectangle.BOTTOM);
            cell.setPadding(3);
            tbl.addCell(cell);
        }
        for (Sale.SaleItem item : enriched.getItems()) {
            cell(tbl, item.getProductName(), norm, com.itextpdf.text.Element.ALIGN_LEFT);
            cell(tbl, String.valueOf(item.getQuantity()), norm, com.itextpdf.text.Element.ALIGN_CENTER);
            cell(tbl, fmt(item.getUnitPrice()), norm, com.itextpdf.text.Element.ALIGN_RIGHT);
            cell(tbl, fmt(item.getLineTotal()), norm, com.itextpdf.text.Element.ALIGN_RIGHT);
            if (item.getDiscount() > 0) {
                com.itextpdf.text.pdf.PdfPCell discCell =
                    new com.itextpdf.text.pdf.PdfPCell(
                        new com.itextpdf.text.Phrase("  Discount: -" + fmt(item.getDiscount()), muted));
                discCell.setColspan(4);
                discCell.setBorder(0);
                tbl.addCell(discCell);
            }
        }
        doc.add(tbl);
        doc.add(new com.itextpdf.text.Chunk(com.itextpdf.text.Chunk.NEWLINE));

        // ── Totals ────────────────────────────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable totals =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{2f, 1.5f});
        totals.setWidthPercentage(100);
        totalsRow(totals, "Subtotal:", fmt(enriched.getSubtotal()), norm, false);
        if (enriched.getDiscountAmount() > 0)
            totalsRow(totals, "Discount:", "-" + fmt(enriched.getDiscountAmount()), norm, false);
        if (settings.isShowVatOnReceipt() && enriched.getTaxAmount() > 0) {
            totalsRow(totals, "VAT (" + String.format("%.0f%%", settings.getTaxRate()) + "):",
                fmt(enriched.getTaxAmount()), norm, false);
        }
        totalsRow(totals, "TOTAL (KES):", fmt(enriched.getGrandTotal()), boldSm, true);
        totalsRow(totals, "Payment:", enriched.getPaymentMethod(), norm, false);
        if ("CASH".equalsIgnoreCase(enriched.getPaymentMethod())
                && enriched.getCashTendered() > 0) {
            totalsRow(totals, "Cash:", fmt(enriched.getCashTendered()), norm, false);
            totalsRow(totals, "Change:", fmt(enriched.getChange()), norm, false);
        }
        if (enriched.getPaymentReference() != null
                && !enriched.getPaymentReference().isBlank())
            totalsRow(totals, "Ref:", enriched.getPaymentReference(), norm, false);
        doc.add(totals);

        // ── Loyalty points ────────────────────────────────────────────────────
        if (settings.isShowLoyaltyOnReceipt()
                && enriched.getCustomerLoyaltyPoints() > 0) {
            doc.add(new com.itextpdf.text.Chunk(com.itextpdf.text.Chunk.NEWLINE));
            para(doc, "Loyalty Points Balance: " + enriched.getCustomerLoyaltyPoints()
                + " pts", muted, com.itextpdf.text.Element.ALIGN_CENTER);
        }

        // ── QR code ───────────────────────────────────────────────────────────
        if (settings.isShowQrOnReceipt()) {
            try {
                BufferedImage qr = BarcodeUtil.generateQRCode(enriched.getReceiptNumber(), 80);
                com.itextpdf.text.Image qrImg =
                    com.itextpdf.text.Image.getInstance(qr, null);
                qrImg.setAlignment(com.itextpdf.text.Image.ALIGN_CENTER);
                qrImg.scaleAbsolute(60, 60);
                doc.add(qrImg);
            } catch (Exception ignored) {}
        }

        // ── eTIMS / KRA block ───────────────────────────────────────────────────
        if (settings.isEtimsEnabled()) {
            String status = enriched.getEtimsStatus();
            if (status == null || status.isBlank()) status = "PENDING";
            doc.add(new com.itextpdf.text.Chunk(com.itextpdf.text.Chunk.NEWLINE));
            if ("SUBMITTED".equals(status)) {
                String kraNo = enriched.getEtimsRcptNo();
                if (kraNo != null && !kraNo.isBlank())
                    para(doc, "KRA Invoice No: " + kraNo, small, com.itextpdf.text.Element.ALIGN_CENTER);
                para(doc, "eTIMS: Submitted to KRA", small, com.itextpdf.text.Element.ALIGN_CENTER);
            } else if ("FAILED".equals(status)) {
                para(doc, "[KRA submission failed - retry pending]", muted, com.itextpdf.text.Element.ALIGN_CENTER);
            } else {
                para(doc, "[Pending KRA submission]", muted, com.itextpdf.text.Element.ALIGN_CENTER);
            }
        }

        // ── Footer ────────────────────────────────────────────────────────────
        if (!settings.getStoreFooter().isBlank()) {
            doc.add(new com.itextpdf.text.Chunk(com.itextpdf.text.Chunk.NEWLINE));
            para(doc, settings.getStoreFooter(), muted, com.itextpdf.text.Element.ALIGN_CENTER);
        }
        if (!settings.getReceiptWebsite().isBlank())
            para(doc, settings.getReceiptWebsite(), muted, com.itextpdf.text.Element.ALIGN_CENTER);

        doc.close();
        return file;
    }

    // ── Test print ────────────────────────────────────────────────────────────

    public void testPrint(AppSettings settings) {
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName("TestPrint");
        configurePrinter(job, settings.getPrinterName());
        int cols = settings.getCharsPerLine();
        job.setPrintable((g, pf, page) -> {
            if (page > 0) return Printable.NO_SUCH_PAGE;
            Graphics2D g2 = (Graphics2D) g;
            g2.translate(pf.getImageableX(), pf.getImageableY());
            Font f = new Font("Monospaced", Font.PLAIN, 9);
            g2.setFont(f); g2.setColor(Color.BLACK);
            int y = 20;
            g2.drawString(center(settings.getStoreName(), cols), 10, y); y += 14;
            g2.drawString(repeat("-", cols), 10, y); y += 14;
            g2.drawString("*** TEST PRINT ***", 10, y); y += 14;
            g2.drawString("Printer configured correctly.", 10, y); y += 14;
            g2.drawString(repeat("-", cols), 10, y);
            return Printable.PAGE_EXISTS;
        }, createPageFormat(settings.getPaperWidth()));
        try { job.print(); } catch (PrinterException e) {
            throw new RuntimeException("Test print failed: " + e.getMessage(), e);
        }
    }

    // ── Customer data enrichment ──────────────────────────────────────────────

    /**
     * Attaches customer name, phone, and loyalty balance to the sale object
     * so the receipt printer can display them without needing a separate lookup.
     */
    private Sale enrich(Sale sale, AppSettings settings) {
        if (!settings.isShowCustomerOnReceipt() && !settings.isShowLoyaltyOnReceipt())
            return sale;
        if (sale.getCustomerId() == null || sale.getCustomerId().isBlank())
            return sale;
        if (sale.getCustomerName() != null && !sale.getCustomerName().isBlank())
            return sale; // already enriched
        try {
            customerRepo.findById(sale.getCustomerId()).ifPresent(c -> {
                sale.setCustomerName(c.getName());
                sale.setCustomerPhone(c.getPhone());
                sale.setCustomerLoyaltyPoints(c.getLoyaltyPoints());
            });
        } catch (Exception ignored) {}
        return sale;
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Thermal receipt printable
    // ═════════════════════════════════════════════════════════════════════════

    private static class ReceiptPrintable implements Printable {
        private final Sale        sale;
        private final AppSettings s;
        private static final DateTimeFormatter DT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

        ReceiptPrintable(Sale sale, AppSettings s) {
            this.sale = sale; this.s = s;
        }

        @Override
        public int print(Graphics graphics, PageFormat pf, int page) throws PrinterException {
            if (page > 0) return NO_SUCH_PAGE;
            Graphics2D g = (Graphics2D) graphics;
            g.translate(pf.getImageableX(), pf.getImageableY());
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            int cols = s.getCharsPerLine();
            Font bold   = new Font("Monospaced", Font.BOLD,  9);
            Font normal = new Font("Monospaced", Font.PLAIN, 9);
            g.setColor(Color.BLACK);
            int y = 12, lh = 13;

            // ── Logo ──────────────────────────────────────────────────────────
            if (s.getLogoPath() != null && !s.getLogoPath().isBlank()) {
                try {
                    Image img = javax.imageio.ImageIO.read(
                        new java.io.File(s.getLogoPath()));
                    if (img != null) {
                        int logoW = (int) pf.getImageableWidth() - 20;
                        int logoH = 40;
                        g.drawImage(img, 10, y, logoW, logoH, null);
                        y += logoH + 4;
                    }
                } catch (Exception ignored) {}
            }

            // ── Store header ──────────────────────────────────────────────────
            g.setFont(bold);
            g.drawString(center(s.getStoreName(), cols), 10, y); y += lh;
            g.setFont(normal);
            if (!s.getStoreAddress().isBlank()) {
                g.drawString(center(s.getStoreAddress(), cols), 10, y); y += lh; }
            if (!s.getStorePhone().isBlank()) {
                g.drawString(center("Tel: " + s.getStorePhone(), cols), 10, y); y += lh; }
            if (!s.getKraPin().isBlank()) {
                g.drawString(center("KRA PIN: " + s.getKraPin(), cols), 10, y); y += lh; }
            if (!s.getReceiptCustomLine1().isBlank()) {
                g.drawString(center(s.getReceiptCustomLine1(), cols), 10, y); y += lh; }
            if (!s.getReceiptCustomLine2().isBlank()) {
                g.drawString(center(s.getReceiptCustomLine2(), cols), 10, y); y += lh; }
            g.drawString(repeat("-", cols), 10, y); y += lh;

            // ── Receipt identity ──────────────────────────────────────────────
            g.setFont(bold); g.drawString("RECEIPT", 10, y); y += lh; g.setFont(normal);
            g.drawString("Receipt#: " + sale.getReceiptNumber(), 10, y); y += lh;
            if (sale.getCreatedAt() != null) {
                g.drawString("Date: " + DT.format(sale.getCreatedAt()), 10, y); y += lh; }
            if (s.isShowCashierOnReceipt() && sale.getCashierName() != null) {
                g.drawString("Cashier: " + sale.getCashierName(), 10, y); y += lh; }

            // ── Customer block ────────────────────────────────────────────────
            if (s.isShowCustomerOnReceipt()
                    && sale.getCustomerName() != null
                    && !sale.getCustomerName().isBlank()) {
                g.drawString("Customer: " + truncate(sale.getCustomerName(), cols - 10),
                    10, y); y += lh;
                if (sale.getCustomerPhone() != null && !sale.getCustomerPhone().isBlank()) {
                    g.drawString("Phone: " + sale.getCustomerPhone(), 10, y); y += lh;
                }
            }
            g.drawString(repeat("-", cols), 10, y); y += lh;

            // ── Items ─────────────────────────────────────────────────────────
            for (Sale.SaleItem item : sale.getItems()) {
                String name = truncate(item.getProductName(), cols - 2);
                g.drawString(name, 10, y); y += lh;
                String qty  = item.getQuantity() + " x " + fmt(item.getUnitPrice());
                String tot  = fmt(item.getLineTotal());
                int    pad  = cols - qty.length() - tot.length();
                g.drawString(qty + repeat(" ", Math.max(1, pad)) + tot, 10, y); y += lh;
                if (item.getDiscount() > 0) {
                    g.drawString("  Disc: -" + fmt(item.getDiscount()), 10, y); y += lh;
                }
            }
            g.drawString(repeat("-", cols), 10, y); y += lh;

            // ── Totals ────────────────────────────────────────────────────────
            g.drawString(padded("Subtotal:", fmt(sale.getSubtotal()), cols), 10, y); y += lh;
            if (sale.getDiscountAmount() > 0) {
                g.drawString(padded("Discount:", "-" + fmt(sale.getDiscountAmount()), cols),
                    10, y); y += lh;
            }
            if (s.isShowVatOnReceipt() && sale.getTaxAmount() > 0) {
                g.drawString(padded("VAT (" + String.format("%.0f%%", s.getTaxRate()) + "):",
                    fmt(sale.getTaxAmount()), cols), 10, y); y += lh;
            }
            g.setFont(bold);
            g.drawString(padded("TOTAL KES:", fmt(sale.getGrandTotal()), cols), 10, y); y += lh;
            g.setFont(normal);
            g.drawString(padded("Payment:", sale.getPaymentMethod(), cols), 10, y); y += lh;
            if ("CASH".equalsIgnoreCase(sale.getPaymentMethod())
                    && sale.getCashTendered() > 0) {
                g.drawString(padded("Tendered:", fmt(sale.getCashTendered()), cols), 10, y); y += lh;
                g.drawString(padded("Change:",   fmt(sale.getChange()),        cols), 10, y); y += lh;
            }
            if (sale.getPaymentReference() != null
                    && !sale.getPaymentReference().isBlank()) {
                g.drawString("Ref: " + truncate(sale.getPaymentReference(), cols - 5),
                    10, y); y += lh;
            }
            g.drawString(repeat("-", cols), 10, y); y += lh;

            // ── Loyalty points ────────────────────────────────────────────────
            if (s.isShowLoyaltyOnReceipt() && sale.getCustomerLoyaltyPoints() > 0) {
                g.drawString(center(
                    "Loyalty Points: " + sale.getCustomerLoyaltyPoints() + " pts", cols),
                    10, y); y += lh;
                g.drawString(repeat("-", cols), 10, y); y += lh;
            }

            // ── QR code ───────────────────────────────────────────────────────
            if (s.isShowQrOnReceipt()) {
                try {
                    BufferedImage qr = BarcodeUtil.generateQRCode(sale.getReceiptNumber(), 60);
                    int qrX = (int)((pf.getImageableWidth() - 60) / 2);
                    g.drawImage(qr, 10 + qrX, y, null); y += 68;
                } catch (Exception ignored) {}
            }

            // ── Barcode ───────────────────────────────────────────────────────
            if (s.isShowBarcodeOnReceipt()) {
                try {
                    BufferedImage bc = BarcodeUtil.generateBarcode(
                        sale.getReceiptNumber(),
                        (int) pf.getImageableWidth() - 20, 25);
                    g.drawImage(bc, 10, y, null); y += 33;
                } catch (Exception ignored) {}
            }

            // ── eTIMS / KRA block ─────────────────────────────────────────────
            if (s.isEtimsEnabled()) {
                String status = sale.getEtimsStatus();
                if (status == null || status.isBlank()) status = "PENDING";
                g.drawString(repeat("-", cols), 10, y); y += lh;
                if ("SUBMITTED".equals(status)) {
                    String kraNo = sale.getEtimsRcptNo();
                    if (kraNo != null && !kraNo.isBlank())
                        g.drawString(center("KRA Invoice: " + kraNo, cols), 10, y); y += lh;
                    g.drawString(center("eTIMS: Submitted to KRA", cols), 10, y); y += lh;
                } else if ("FAILED".equals(status)) {
                    g.drawString(center("[KRA submission failed - retry pending]", cols), 10, y); y += lh;
                } else {
                    g.drawString(center("[Pending KRA submission]", cols), 10, y); y += lh;
                }
                g.drawString(repeat("-", cols), 10, y); y += lh;
            }

            // ── Footer ────────────────────────────────────────────────────────
            if (!s.getStoreFooter().isBlank()) {
                g.drawString(center(s.getStoreFooter(), cols), 10, y); y += lh; }
            if (!s.getReceiptWebsite().isBlank()) {
                g.drawString(center(s.getReceiptWebsite(), cols), 10, y); y += lh; }

            // Trailing blank lines for tear-off margin
            int trailing = s.getReceiptTrailingLines();
            for (int i = 0; i < trailing; i++) { y += lh; }
            g.drawString(" ", 10, y); // force paper to advance
            return PAGE_EXISTS;
        }
    }

    // ── Printer / page helpers ────────────────────────────────────────────────

    private void configurePrinter(PrinterJob job, String printerName) {
        if (printerName != null && !printerName.isBlank()) {
            for (javax.print.PrintService ps :
                    PrintServiceLookup.lookupPrintServices(null, null)) {
                if (ps.getName().equals(printerName)) {
                    try { job.setPrintService(ps); } catch (Exception ignored) {}
                    break;
                }
            }
        }
    }

    private PageFormat createPageFormat(int paperWidthMm) {
        PrinterJob job = PrinterJob.getPrinterJob();
        PageFormat pf  = job.defaultPage();
        Paper paper    = new Paper();
        double widthPt  = paperWidthMm * 2.835;
        double heightPt = 1200;
        paper.setSize(widthPt, heightPt);
        paper.setImageableArea(5, 5, widthPt - 10, heightPt - 10);
        pf.setPaper(paper);
        pf.setOrientation(PageFormat.PORTRAIT);
        return pf;
    }

    // ── iText PDF helpers ─────────────────────────────────────────────────────

    private static void para(com.itextpdf.text.Document doc, String text,
                              com.itextpdf.text.Font font, int align) throws Exception {
        com.itextpdf.text.Paragraph p = new com.itextpdf.text.Paragraph(text, font);
        p.setAlignment(align);
        p.setSpacingAfter(2);
        doc.add(p);
    }

    private static void cell(com.itextpdf.text.pdf.PdfPTable tbl,
                              String text, com.itextpdf.text.Font font, int align) {
        com.itextpdf.text.pdf.PdfPCell cell =
            new com.itextpdf.text.pdf.PdfPCell(
                new com.itextpdf.text.Phrase(text, font));
        cell.setBorder(0);
        cell.setPadding(2);
        cell.setHorizontalAlignment(align);
        tbl.addCell(cell);
    }

    private static void totalsRow(com.itextpdf.text.pdf.PdfPTable tbl,
                                   String label, String value,
                                   com.itextpdf.text.Font font, boolean bold) {
        com.itextpdf.text.pdf.PdfPCell l =
            new com.itextpdf.text.pdf.PdfPCell(
                new com.itextpdf.text.Phrase(label, font));
        l.setBorder(0); l.setPadding(2);
        com.itextpdf.text.pdf.PdfPCell v =
            new com.itextpdf.text.pdf.PdfPCell(
                new com.itextpdf.text.Phrase(value, font));
        v.setBorder(bold ? com.itextpdf.text.Rectangle.TOP : 0);
        v.setPadding(2);
        v.setHorizontalAlignment(com.itextpdf.text.Element.ALIGN_RIGHT);
        tbl.addCell(l); tbl.addCell(v);
    }

    // ── Shared text helpers ───────────────────────────────────────────────────

    public static String center(String text, int width) {
        if (text == null) return "";
        if (text.length() >= width) return text;
        int pad = (width - text.length()) / 2;
        return repeat(" ", pad) + text;
    }

    public static String padded(String left, String right, int width) {
        int pad = width - left.length() - right.length();
        return left + repeat(" ", Math.max(1, pad)) + right;
    }

    public static String repeat(String s, int n) {
        if (n <= 0) return "";
        return s.repeat(n);
    }

    public static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) : s;
    }

    public static String fmt(double v) { return String.format("%.2f", v); }

    // ═════════════════════════════════════════════════════════════════════════
    //  Purchase Order PDF
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Exports a Purchase Order to a professional A4 PDF and returns the file path.
     * Includes: store header, supplier details, PO number/date/status,
     * line items table with ordered/received/outstanding quantities, grand total,
     * delivery date, notes, and an official footer.
     */
    @SuppressWarnings("deprecation")
    public Path savePurchaseOrderPdf(
            com.retailpos.model.PurchaseOrder po,
            AppSettings settings) throws Exception {

        String safe = po.getId().substring(0, 8).toUpperCase();
        String ts   = java.time.LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path file = com.retailpos.util.AppPaths.receiptDirectory()
            .resolve("PO_" + safe + "_" + ts + ".pdf");

        com.itextpdf.text.Document doc =
            new com.itextpdf.text.Document(com.itextpdf.text.PageSize.A4, 36, 36, 40, 40);
        com.itextpdf.text.pdf.PdfWriter writer =
            com.itextpdf.text.pdf.PdfWriter.getInstance(doc,
                new java.io.FileOutputStream(file.toFile()));

        // Page number footer
        writer.setPageEvent(new com.itextpdf.text.pdf.PdfPageEventHelper() {
            final com.itextpdf.text.Font f =
                new com.itextpdf.text.Font(
                    com.itextpdf.text.Font.FontFamily.HELVETICA, 8,
                    com.itextpdf.text.Font.NORMAL,
                    com.itextpdf.text.BaseColor.GRAY);
            @Override public void onEndPage(
                    com.itextpdf.text.pdf.PdfWriter pw,
                    com.itextpdf.text.Document d) {
                com.itextpdf.text.pdf.ColumnText.showTextAligned(
                    pw.getDirectContent(),
                    com.itextpdf.text.Element.ALIGN_RIGHT,
                    new com.itextpdf.text.Phrase("Page " + pw.getPageNumber(), f),
                    d.right(), d.bottom() - 10, 0);
            }
        });

        doc.open();

        // ── Fonts ─────────────────────────────────────────────────────────────
        com.itextpdf.text.Font fTitle =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 20,
                com.itextpdf.text.Font.BOLD, new com.itextpdf.text.BaseColor(15, 23, 42));
        com.itextpdf.text.Font fH1 =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 14,
                com.itextpdf.text.Font.BOLD);
        com.itextpdf.text.Font fBold =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 10,
                com.itextpdf.text.Font.BOLD);
        com.itextpdf.text.Font fNorm =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 10);
        com.itextpdf.text.Font fSmall =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 8);
        com.itextpdf.text.Font fMuted =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 9,
                com.itextpdf.text.Font.NORMAL,
                new com.itextpdf.text.BaseColor(100, 116, 139));
        com.itextpdf.text.Font fHdrCell =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 9,
                com.itextpdf.text.Font.BOLD,
                com.itextpdf.text.BaseColor.WHITE);

        com.itextpdf.text.BaseColor navyBg =
            new com.itextpdf.text.BaseColor(15, 23, 42);
        com.itextpdf.text.BaseColor lightBg =
            new com.itextpdf.text.BaseColor(241, 245, 249);
        com.itextpdf.text.BaseColor borderCol =
            new com.itextpdf.text.BaseColor(203, 213, 225);

        // ── Top header: logo + company name + "PURCHASE ORDER" title ──────────
        com.itextpdf.text.pdf.PdfPTable topHeader =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{3f, 2f});
        topHeader.setWidthPercentage(100);
        topHeader.setSpacingAfter(14);

        // Left: logo + store name
        com.itextpdf.text.pdf.PdfPCell logoCell =
            new com.itextpdf.text.pdf.PdfPCell();
        logoCell.setBorder(0);
        logoCell.setPaddingBottom(6);
        if (settings.getLogoPath() != null && !settings.getLogoPath().isBlank()) {
            try {
                com.itextpdf.text.Image logo =
                    com.itextpdf.text.Image.getInstance(settings.getLogoPath());
                logo.scaleToFit(70, 46);
                logoCell.addElement(logo);
            } catch (Exception ignored) {}
        }
        logoCell.addElement(new com.itextpdf.text.Paragraph(settings.getStoreName(), fTitle));
        if (!settings.getStoreAddress().isBlank())
            logoCell.addElement(new com.itextpdf.text.Paragraph(settings.getStoreAddress(), fMuted));
        if (!settings.getStorePhone().isBlank())
            logoCell.addElement(new com.itextpdf.text.Paragraph("Tel: " + settings.getStorePhone(), fMuted));
        if (!settings.getKraPin().isBlank())
            logoCell.addElement(new com.itextpdf.text.Paragraph("KRA PIN: " + settings.getKraPin(), fMuted));
        topHeader.addCell(logoCell);

        // Right: "PURCHASE ORDER" in navy block
        com.itextpdf.text.pdf.PdfPCell poTitleCell =
            new com.itextpdf.text.pdf.PdfPCell();
        poTitleCell.setBorder(0);
        poTitleCell.setBackgroundColor(navyBg);
        poTitleCell.setPadding(12);
        poTitleCell.setHorizontalAlignment(com.itextpdf.text.Element.ALIGN_RIGHT);
        com.itextpdf.text.Font fPOTitle =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 18,
                com.itextpdf.text.Font.BOLD,
                com.itextpdf.text.BaseColor.WHITE);
        poTitleCell.addElement(phrase("PURCHASE ORDER", fPOTitle,
            com.itextpdf.text.Element.ALIGN_RIGHT));
        com.itextpdf.text.Font fPoMeta =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 9,
                com.itextpdf.text.Font.NORMAL,
                new com.itextpdf.text.BaseColor(148, 163, 184));
        poTitleCell.addElement(phrase("PO #:  " + safe, fPoMeta,
            com.itextpdf.text.Element.ALIGN_RIGHT));
        poTitleCell.addElement(phrase("Date:  " + (po.getCreatedAt() != null
            ? po.getCreatedAt().toLocalDate().toString() : ""), fPoMeta,
            com.itextpdf.text.Element.ALIGN_RIGHT));
        String statusStr = po.getStatus() != null ? po.getStatus() : "ORDERED";
        poTitleCell.addElement(phrase("Status:  " + statusStr, fPoMeta,
            com.itextpdf.text.Element.ALIGN_RIGHT));
        topHeader.addCell(poTitleCell);
        doc.add(topHeader);

        // ── Supplier + delivery info row ──────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable metaRow =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{1f, 1f});
        metaRow.setWidthPercentage(100);
        metaRow.setSpacingAfter(14);

        com.itextpdf.text.pdf.PdfPCell supCell = infoBlock("SUPPLIER", fBold, lightBg, borderCol);
        supCell.addElement(new com.itextpdf.text.Paragraph(
            po.getSupplierName() != null ? po.getSupplierName() : "—", fNorm));
        metaRow.addCell(supCell);

        com.itextpdf.text.pdf.PdfPCell delCell = infoBlock("DELIVERY INFO", fBold, lightBg, borderCol);
        delCell.addElement(new com.itextpdf.text.Paragraph("Expected: " +
            (po.getExpectedDeliveryDate() != null
                ? po.getExpectedDeliveryDate().toString() : "—"), fNorm));
        if (po.getNotes() != null && !po.getNotes().isBlank())
            delCell.addElement(new com.itextpdf.text.Paragraph("Notes: " + po.getNotes(), fMuted));
        metaRow.addCell(delCell);
        doc.add(metaRow);

        // ── Items table ───────────────────────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable items =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{3.5f, 1f, 1f, 1f, 1.5f, 1.5f});
        items.setWidthPercentage(100);
        items.setSpacingAfter(8);

        for (String h : new String[]{
                "Product / Description", "Ordered", "Received", "Outstanding",
                "Unit Cost (KES)", "Line Total (KES)"}) {
            com.itextpdf.text.pdf.PdfPCell hc =
                new com.itextpdf.text.pdf.PdfPCell(
                    new com.itextpdf.text.Phrase(h, fHdrCell));
            hc.setBackgroundColor(navyBg);
            hc.setPadding(7);
            hc.setBorderColor(navyBg);
            int al = h.equals("Product / Description")
                ? com.itextpdf.text.Element.ALIGN_LEFT
                : com.itextpdf.text.Element.ALIGN_CENTER;
            hc.setHorizontalAlignment(al);
            items.addCell(hc);
        }

        double grandTotal = 0;
        boolean shade = false;
        for (com.retailpos.model.PurchaseOrder.PurchaseOrderItem li : po.getItems()) {
            com.itextpdf.text.BaseColor rowBg = shade ? lightBg : com.itextpdf.text.BaseColor.WHITE;
            shade = !shade;
            double lineTotal = li.getOrderedQty() * li.getBuyingPrice();
            grandTotal += lineTotal;

            poItemCell(items, li.getProductName() != null ? li.getProductName() : "—",
                fNorm, rowBg, borderCol, com.itextpdf.text.Element.ALIGN_LEFT);
            poItemCell(items, String.valueOf(li.getOrderedQty()),
                fNorm, rowBg, borderCol, com.itextpdf.text.Element.ALIGN_CENTER);
            poItemCell(items, String.valueOf(li.getReceivedQty()),
                fNorm, rowBg, borderCol, com.itextpdf.text.Element.ALIGN_CENTER);
            poItemCell(items, String.valueOf(li.getOutstandingQty()),
                fNorm, rowBg, borderCol, com.itextpdf.text.Element.ALIGN_CENTER);
            poItemCell(items, fmt(li.getBuyingPrice()),
                fNorm, rowBg, borderCol, com.itextpdf.text.Element.ALIGN_RIGHT);
            poItemCell(items, fmt(lineTotal),
                fNorm, rowBg, borderCol, com.itextpdf.text.Element.ALIGN_RIGHT);
        }
        doc.add(items);

        // ── Totals block ──────────────────────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable totals =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{3f, 1.5f});
        totals.setWidthPercentage(40);
        totals.setHorizontalAlignment(com.itextpdf.text.Element.ALIGN_RIGHT);
        totals.setSpacingAfter(20);

        addTotalRow(totals, "ORDER TOTAL (KES):", fmt(grandTotal),
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 11,
                com.itextpdf.text.Font.BOLD),
            navyBg, com.itextpdf.text.BaseColor.WHITE);
        doc.add(totals);

        // ── Authorisation section ─────────────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable auth =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{1f, 1f});
        auth.setWidthPercentage(100);
        auth.setSpacingBefore(10);

        for (String label : new String[]{"Prepared by", "Authorised by"}) {
            com.itextpdf.text.pdf.PdfPCell ac =
                new com.itextpdf.text.pdf.PdfPCell();
            ac.setBorder(0);
            ac.setBorderWidthBottom(1);
            ac.setBorderColorBottom(borderCol);
            ac.setPaddingBottom(6);
            ac.setPaddingTop(30);
            ac.addElement(new com.itextpdf.text.Paragraph(label + ":", fMuted));
            auth.addCell(ac);
        }
        doc.add(auth);

        // ── Footer note ───────────────────────────────────────────────────────
        doc.add(new com.itextpdf.text.Chunk(com.itextpdf.text.Chunk.NEWLINE));
        com.itextpdf.text.Font fFooter =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 8,
                com.itextpdf.text.Font.ITALIC,
                new com.itextpdf.text.BaseColor(120, 130, 140));
        com.itextpdf.text.Paragraph footerP = new com.itextpdf.text.Paragraph(
            "This is a computer-generated purchase order. "
            + "Please confirm receipt of goods against this document. "
            + "For queries contact: " + settings.getStorePhone()
            + (!settings.getStoreAddress().isBlank() ? " | " + settings.getStoreAddress() : ""),
            fFooter);
        footerP.setAlignment(com.itextpdf.text.Element.ALIGN_CENTER);
        doc.add(footerP);

        doc.close();
        return file;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Quotation PDF
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Exports a Quotation to a professional A4 PDF.
     * Includes: company branding, "QUOTATION" title block, customer details,
     * job card reference, parts table, labour line, subtotal/discount/VAT/total,
     * validity date, terms & conditions, authorisation signature block.
     */
    @SuppressWarnings("deprecation")
    public Path saveQuotationPdf(
            com.retailpos.model.Quotation q,
            com.retailpos.model.JobCard jobCard,
            AppSettings settings) throws Exception {

        String safe = q.getQuotationNumber().replaceAll("[^A-Za-z0-9_-]", "_");
        String ts   = java.time.LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        Path file = com.retailpos.util.AppPaths.receiptDirectory()
            .resolve("Quote_" + safe + "_" + ts + ".pdf");

        com.itextpdf.text.Document doc =
            new com.itextpdf.text.Document(com.itextpdf.text.PageSize.A4, 36, 36, 40, 40);
        com.itextpdf.text.pdf.PdfWriter writer =
            com.itextpdf.text.pdf.PdfWriter.getInstance(doc,
                new java.io.FileOutputStream(file.toFile()));

        // Page numbers
        writer.setPageEvent(new com.itextpdf.text.pdf.PdfPageEventHelper() {
            final com.itextpdf.text.Font pf =
                new com.itextpdf.text.Font(
                    com.itextpdf.text.Font.FontFamily.HELVETICA, 8,
                    com.itextpdf.text.Font.NORMAL,
                    com.itextpdf.text.BaseColor.GRAY);
            @Override public void onEndPage(
                    com.itextpdf.text.pdf.PdfWriter pw,
                    com.itextpdf.text.Document d) {
                com.itextpdf.text.pdf.ColumnText.showTextAligned(
                    pw.getDirectContent(),
                    com.itextpdf.text.Element.ALIGN_RIGHT,
                    new com.itextpdf.text.Phrase("Page " + pw.getPageNumber(), pf),
                    d.right(), d.bottom() - 10, 0);
            }
        });

        doc.open();

        // ── Colour / font palette ─────────────────────────────────────────────
        com.itextpdf.text.BaseColor navyBg =
            new com.itextpdf.text.BaseColor(15, 23, 42);
        com.itextpdf.text.BaseColor accentBg =
            new com.itextpdf.text.BaseColor(37, 99, 235);
        com.itextpdf.text.BaseColor lightBg =
            new com.itextpdf.text.BaseColor(241, 245, 249);
        com.itextpdf.text.BaseColor borderCol =
            new com.itextpdf.text.BaseColor(203, 213, 225);

        com.itextpdf.text.Font fStoreName =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 20,
                com.itextpdf.text.Font.BOLD,
                new com.itextpdf.text.BaseColor(15, 23, 42));
        com.itextpdf.text.Font fQuoteTitle =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 18,
                com.itextpdf.text.Font.BOLD,
                com.itextpdf.text.BaseColor.WHITE);
        com.itextpdf.text.Font fBold =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 10,
                com.itextpdf.text.Font.BOLD);
        com.itextpdf.text.Font fNorm =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 10);
        com.itextpdf.text.Font fMuted =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 9,
                com.itextpdf.text.Font.NORMAL,
                new com.itextpdf.text.BaseColor(100, 116, 139));
        com.itextpdf.text.Font fHdrWhite =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 9,
                com.itextpdf.text.Font.BOLD,
                com.itextpdf.text.BaseColor.WHITE);
        com.itextpdf.text.Font fMetaWhite =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 9,
                com.itextpdf.text.Font.NORMAL,
                new com.itextpdf.text.BaseColor(148, 163, 184));
        com.itextpdf.text.Font fTotalBig =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 12,
                com.itextpdf.text.Font.BOLD,
                com.itextpdf.text.BaseColor.WHITE);

        // ── Top header: logo + company | "QUOTATION" block ────────────────────
        com.itextpdf.text.pdf.PdfPTable topHdr =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{3f, 2f});
        topHdr.setWidthPercentage(100);
        topHdr.setSpacingAfter(14);

        com.itextpdf.text.pdf.PdfPCell storeCell =
            new com.itextpdf.text.pdf.PdfPCell();
        storeCell.setBorder(0); storeCell.setPaddingBottom(6);
        if (settings.getLogoPath() != null && !settings.getLogoPath().isBlank()) {
            try {
                com.itextpdf.text.Image logo =
                    com.itextpdf.text.Image.getInstance(settings.getLogoPath());
                logo.scaleToFit(70, 46);
                storeCell.addElement(logo);
            } catch (Exception ignored) {}
        }
        storeCell.addElement(new com.itextpdf.text.Paragraph(settings.getStoreName(), fStoreName));
        if (!settings.getStoreAddress().isBlank())
            storeCell.addElement(new com.itextpdf.text.Paragraph(settings.getStoreAddress(), fMuted));
        if (!settings.getStorePhone().isBlank())
            storeCell.addElement(new com.itextpdf.text.Paragraph("Tel: " + settings.getStorePhone(), fMuted));
        if (!settings.getKraPin().isBlank())
            storeCell.addElement(new com.itextpdf.text.Paragraph("KRA PIN: " + settings.getKraPin(), fMuted));
        topHdr.addCell(storeCell);

        com.itextpdf.text.pdf.PdfPCell titleCell =
            new com.itextpdf.text.pdf.PdfPCell();
        titleCell.setBackgroundColor(accentBg);
        titleCell.setBorder(0); titleCell.setPadding(12);
        titleCell.setHorizontalAlignment(com.itextpdf.text.Element.ALIGN_RIGHT);
        titleCell.addElement(phrase("QUOTATION", fQuoteTitle,
            com.itextpdf.text.Element.ALIGN_RIGHT));
        titleCell.addElement(phrase("Quote #:  " + q.getQuotationNumber(), fMetaWhite,
            com.itextpdf.text.Element.ALIGN_RIGHT));
        titleCell.addElement(phrase("Date:  " + (q.getCreatedAt() != null
            ? q.getCreatedAt().toLocalDate().toString() : ""), fMetaWhite,
            com.itextpdf.text.Element.ALIGN_RIGHT));
        if (q.getValidUntil() != null)
            titleCell.addElement(phrase("Valid until:  " + q.getValidUntil().toLocalDate(), fMetaWhite,
                com.itextpdf.text.Element.ALIGN_RIGHT));
        com.itextpdf.text.Font fStatus =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 9,
                com.itextpdf.text.Font.BOLD,
                new com.itextpdf.text.BaseColor(253, 230, 138));
        titleCell.addElement(phrase(
            "Status:  " + (q.getStatus() != null ? q.getStatus().display() : "Draft"),
            fStatus, com.itextpdf.text.Element.ALIGN_RIGHT));
        topHdr.addCell(titleCell);
        doc.add(topHdr);

        // ── Customer + Job Card info row ───────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable infoRow =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{1f, 1f});
        infoRow.setWidthPercentage(100);
        infoRow.setSpacingAfter(14);

        com.itextpdf.text.pdf.PdfPCell custCell =
            infoBlock("QUOTATION FOR", fBold, lightBg, borderCol);
        custCell.addElement(new com.itextpdf.text.Paragraph(
            q.getCustomerName() != null ? q.getCustomerName() : "—", fNorm));
        if (q.getCustomerPhone() != null && !q.getCustomerPhone().isBlank())
            custCell.addElement(new com.itextpdf.text.Paragraph("Tel: " + q.getCustomerPhone(), fMuted));
        infoRow.addCell(custCell);

        com.itextpdf.text.pdf.PdfPCell jobCell =
            infoBlock("JOB CARD REFERENCE", fBold, lightBg, borderCol);
        jobCell.addElement(new com.itextpdf.text.Paragraph(
            "Job #:  " + (q.getJobCardNumber() != null ? q.getJobCardNumber() : "—"), fNorm));
        if (jobCard != null) {
            jobCell.addElement(new com.itextpdf.text.Paragraph(
                "Asset:  " + jobCard.getAssetDescription(), fNorm));
            jobCell.addElement(new com.itextpdf.text.Paragraph(
                "Problem:  " + truncate(jobCard.getProblemDescription(), 60), fMuted));
        }
        infoRow.addCell(jobCell);
        doc.add(infoRow);

        // ── Parts / items table ───────────────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable itemsTbl =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{3.5f, 0.8f, 1.4f, 1f, 1.5f});
        itemsTbl.setWidthPercentage(100);
        itemsTbl.setSpacingAfter(0);

        for (String h : new String[]{
                "Description / Part", "Qty", "Unit Price (KES)", "VAT %", "Total (KES)"}) {
            com.itextpdf.text.pdf.PdfPCell hc =
                new com.itextpdf.text.pdf.PdfPCell(
                    new com.itextpdf.text.Phrase(h, fHdrWhite));
            hc.setBackgroundColor(navyBg);
            hc.setPadding(7);
            hc.setBorderColor(navyBg);
            hc.setHorizontalAlignment(h.equals("Description / Part")
                ? com.itextpdf.text.Element.ALIGN_LEFT
                : com.itextpdf.text.Element.ALIGN_CENTER);
            itemsTbl.addCell(hc);
        }

        boolean shade = false;
        for (com.retailpos.model.Quotation.QuotationItem li : q.getItems()) {
            com.itextpdf.text.BaseColor rowBg = shade ? lightBg : com.itextpdf.text.BaseColor.WHITE;
            shade = !shade;
            poItemCell(itemsTbl, li.getProductName(), fNorm, rowBg, borderCol,
                com.itextpdf.text.Element.ALIGN_LEFT);
            poItemCell(itemsTbl, String.valueOf(li.getQuantity()),
                fNorm, rowBg, borderCol, com.itextpdf.text.Element.ALIGN_CENTER);
            poItemCell(itemsTbl, fmt(li.getUnitPrice()),
                fNorm, rowBg, borderCol, com.itextpdf.text.Element.ALIGN_RIGHT);
            poItemCell(itemsTbl, String.format("%.0f%%", li.getTaxRate()),
                fNorm, rowBg, borderCol, com.itextpdf.text.Element.ALIGN_CENTER);
            poItemCell(itemsTbl, fmt(li.getLineTotal()),
                fNorm, rowBg, borderCol, com.itextpdf.text.Element.ALIGN_RIGHT);
        }

        // Labour line (if any)
        if (q.getLabourTotal() > 0) {
            com.itextpdf.text.BaseColor labourBg = shade ? lightBg : com.itextpdf.text.BaseColor.WHITE;
            poItemCell(itemsTbl, "Labour / Service Charge", fNorm, labourBg, borderCol,
                com.itextpdf.text.Element.ALIGN_LEFT);
            poItemCell(itemsTbl, "1", fNorm, labourBg, borderCol,
                com.itextpdf.text.Element.ALIGN_CENTER);
            poItemCell(itemsTbl, fmt(q.getLabourTotal()), fNorm, labourBg, borderCol,
                com.itextpdf.text.Element.ALIGN_RIGHT);
            poItemCell(itemsTbl, "0%", fNorm, labourBg, borderCol,
                com.itextpdf.text.Element.ALIGN_CENTER);
            poItemCell(itemsTbl, fmt(q.getLabourTotal()), fNorm, labourBg, borderCol,
                com.itextpdf.text.Element.ALIGN_RIGHT);
        }
        doc.add(itemsTbl);

        // ── Totals ────────────────────────────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable totTbl =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{3f, 1.5f});
        totTbl.setWidthPercentage(45);
        totTbl.setHorizontalAlignment(com.itextpdf.text.Element.ALIGN_RIGHT);
        totTbl.setSpacingBefore(2);
        totTbl.setSpacingAfter(16);

        addTotalRow(totTbl, "Subtotal:", fmt(q.getSubtotal()),
            fNorm, lightBg, new com.itextpdf.text.BaseColor(15, 23, 42));
        if (q.getDiscountAmount() > 0)
            addTotalRow(totTbl, "Discount:", "-" + fmt(q.getDiscountAmount()),
                fNorm, lightBg, new com.itextpdf.text.BaseColor(220, 38, 38));
        if (q.getTaxAmount() > 0)
            addTotalRow(totTbl, "VAT:", fmt(q.getTaxAmount()),
                fNorm, lightBg, new com.itextpdf.text.BaseColor(15, 23, 42));
        if (q.getLabourTotal() > 0)
            addTotalRow(totTbl, "Labour:", fmt(q.getLabourTotal()),
                fNorm, lightBg, new com.itextpdf.text.BaseColor(15, 23, 42));
        addTotalRow(totTbl, "GRAND TOTAL (KES):", fmt(q.getGrandTotal()),
            fTotalBig, accentBg, com.itextpdf.text.BaseColor.WHITE);
        doc.add(totTbl);

        // ── Notes ─────────────────────────────────────────────────────────────
        if (q.getNotes() != null && !q.getNotes().isBlank()) {
            doc.add(new com.itextpdf.text.Paragraph("Notes:", fBold));
            doc.add(new com.itextpdf.text.Paragraph(q.getNotes(), fNorm));
            doc.add(new com.itextpdf.text.Chunk(com.itextpdf.text.Chunk.NEWLINE));
        }

        // ── Terms ─────────────────────────────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable terms =
            new com.itextpdf.text.pdf.PdfPTable(1);
        terms.setWidthPercentage(100);
        terms.setSpacingAfter(16);
        com.itextpdf.text.pdf.PdfPCell termsCell =
            new com.itextpdf.text.pdf.PdfPCell();
        termsCell.setBackgroundColor(lightBg);
        termsCell.setBorderColor(borderCol);
        termsCell.setPadding(10);
        termsCell.addElement(new com.itextpdf.text.Paragraph("Terms & Conditions", fBold));
        com.itextpdf.text.Font fTerms =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 8);
        String[] termsLines = {
            "1. This quotation is valid until the date stated above.",
            "2. Prices are inclusive of VAT at the applicable rate.",
            "3. Payment is due upon completion of work unless credit terms have been agreed.",
            "4. Parts ordered specifically for this job are non-refundable.",
            "5. " + settings.getStoreName() + " reserves the right to revise this quote if additional faults are discovered."
        };
        for (String tl : termsLines)
            termsCell.addElement(new com.itextpdf.text.Paragraph(tl, fTerms));
        terms.addCell(termsCell);
        doc.add(terms);

        // ── Signature block ───────────────────────────────────────────────────
        com.itextpdf.text.pdf.PdfPTable sigBlock =
            new com.itextpdf.text.pdf.PdfPTable(new float[]{1f, 1f});
        sigBlock.setWidthPercentage(100);
        for (String sigLabel : new String[]{
                "Prepared by: " + (q.getCreatedByName() != null ? q.getCreatedByName() : ""),
                "Customer Acceptance"}) {
            com.itextpdf.text.pdf.PdfPCell sc =
                new com.itextpdf.text.pdf.PdfPCell();
            sc.setBorder(0);
            sc.setBorderWidthBottom(1);
            sc.setBorderColorBottom(borderCol);
            sc.setPaddingBottom(6);
            sc.setPaddingTop(32);
            sc.addElement(new com.itextpdf.text.Paragraph(sigLabel + ":", fMuted));
            sigBlock.addCell(sc);
        }
        doc.add(sigBlock);

        // ── Footer ────────────────────────────────────────────────────────────
        doc.add(new com.itextpdf.text.Chunk(com.itextpdf.text.Chunk.NEWLINE));
        com.itextpdf.text.Font fFooter =
            new com.itextpdf.text.Font(
                com.itextpdf.text.Font.FontFamily.HELVETICA, 8,
                com.itextpdf.text.Font.ITALIC,
                new com.itextpdf.text.BaseColor(120, 130, 140));
        com.itextpdf.text.Paragraph fp =
            new com.itextpdf.text.Paragraph(
                "Thank you for choosing " + settings.getStoreName() + ". "
                + "Questions? Contact us: " + settings.getStorePhone()
                + (!settings.getStoreAddress().isBlank()
                    ? " | " + settings.getStoreAddress() : ""),
                fFooter);
        fp.setAlignment(com.itextpdf.text.Element.ALIGN_CENTER);
        doc.add(fp);

        doc.close();
        return file;
    }

    // ── iText layout helpers (PO / Quotation) ─────────────────────────────────

    private static com.itextpdf.text.Paragraph phrase(
            String text,
            com.itextpdf.text.Font font, int align) {
        com.itextpdf.text.Paragraph p =
            new com.itextpdf.text.Paragraph(text, font);
        p.setAlignment(align);
        p.setSpacingAfter(2);
        return p;
    }

    private static com.itextpdf.text.pdf.PdfPCell infoBlock(
            String heading,
            com.itextpdf.text.Font headingFont,
            com.itextpdf.text.BaseColor bg,
            com.itextpdf.text.BaseColor border) {
        com.itextpdf.text.pdf.PdfPCell cell =
            new com.itextpdf.text.pdf.PdfPCell();
        cell.setBackgroundColor(bg);
        cell.setBorderColor(border);
        cell.setPadding(10);
        cell.addElement(new com.itextpdf.text.Paragraph(heading, headingFont));
        return cell;
    }

    private static void poItemCell(
            com.itextpdf.text.pdf.PdfPTable tbl,
            String text,
            com.itextpdf.text.Font font,
            com.itextpdf.text.BaseColor bg,
            com.itextpdf.text.BaseColor border,
            int align) {
        com.itextpdf.text.pdf.PdfPCell c =
            new com.itextpdf.text.pdf.PdfPCell(
                new com.itextpdf.text.Phrase(text != null ? text : "", font));
        c.setBackgroundColor(bg);
        c.setBorderColor(border);
        c.setPadding(6);
        c.setHorizontalAlignment(align);
        tbl.addCell(c);
    }

    private static void addTotalRow(
            com.itextpdf.text.pdf.PdfPTable tbl,
            String label, String value,
            com.itextpdf.text.Font font,
            com.itextpdf.text.BaseColor bg,
            com.itextpdf.text.BaseColor fg) {
        com.itextpdf.text.Font coloured = new com.itextpdf.text.Font(font);
        coloured.setColor(fg);

        com.itextpdf.text.pdf.PdfPCell lc =
            new com.itextpdf.text.pdf.PdfPCell(
                new com.itextpdf.text.Phrase(label, coloured));
        lc.setBackgroundColor(bg); lc.setPadding(6); lc.setBorder(0);
        tbl.addCell(lc);

        com.itextpdf.text.pdf.PdfPCell vc =
            new com.itextpdf.text.pdf.PdfPCell(
                new com.itextpdf.text.Phrase(value, coloured));
        vc.setBackgroundColor(bg); vc.setPadding(6); vc.setBorder(0);
        vc.setHorizontalAlignment(com.itextpdf.text.Element.ALIGN_RIGHT);
        tbl.addCell(vc);
    }
}
