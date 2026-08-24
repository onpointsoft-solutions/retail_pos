package com.retailpos.service;

import com.retailpos.model.AppSettings;
import com.retailpos.model.Sale;
import com.retailpos.repository.SaleRepository;
import com.retailpos.util.BarcodeUtil;
import javax.print.*;
import javax.print.attribute.HashPrintRequestAttributeSet;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.print.*;
import java.time.format.DateTimeFormatter;
import java.nio.file.Path;
import java.util.*;
import java.util.List;

public class PrintService {
    private static PrintService instance;
    private final SaleRepository saleRepo = new SaleRepository();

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

    // ── Customer receipt ──────────────────────────────────────────────────────

    public void printReceipt(Sale sale, AppSettings settings) {
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName("Receipt-" + sale.getReceiptNumber());
        configurePrinter(job, settings.getPrinterName());
        job.setPrintable(new ReceiptPrintable(sale, settings), createPageFormat(settings.getPaperWidth()));
        try {
            job.print();
        } catch (PrinterException e) {
            System.err.println("[PrintService] Failed to print receipt: " + e.getMessage());
            throw new RuntimeException("Print failed: " + e.getMessage(), e);
        }
    }

    public void reprintReceipt(String saleId, AppSettings settings) throws Exception {
        Sale sale = saleRepo.findById(saleId)
            .orElseThrow(() -> new Exception("Sale not found: " + saleId));
        printReceipt(sale, settings);
    }

    // ── Kitchen ticket ────────────────────────────────────────────────────────

    /**
     * Sends a kitchen ticket to the designated kitchen printer (or the main
     * printer if no separate kitchen printer is configured).  The ticket uses
     * a larger font and shows only what the kitchen needs: order context,
     * item names, quantities, and any special notes.
     */
    public void printKitchenTicket(Sale sale, AppSettings settings) {
        String kitchenPrinter = settings.getKitchenPrinterName();
        String effectivePrinter = (kitchenPrinter != null && !kitchenPrinter.isBlank())
            ? kitchenPrinter : settings.getPrinterName();
        PrinterJob job = PrinterJob.getPrinterJob();
        job.setJobName("Kitchen-" + sale.getReceiptNumber());
        configurePrinter(job, effectivePrinter);
        job.setPrintable(new KitchenTicketPrintable(sale, settings), createPageFormat(settings.getPaperWidth()));
        try {
            job.print();
        } catch (PrinterException e) {
            System.err.println("[PrintService] Failed to print kitchen ticket: " + e.getMessage());
            throw new RuntimeException("Kitchen ticket failed: " + e.getMessage(), e);
        }
    }

    // ── PDF receipt ───────────────────────────────────────────────────────────

    public Path saveReceiptPdf(Sale sale, AppSettings settings) throws Exception {
        String safeReceipt = sale.getReceiptNumber().replaceAll("[^A-Za-z0-9_-]", "_");
        String timestamp = java.time.LocalDateTime.now()
            .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS"));
        Path file = com.retailpos.util.AppPaths.receiptDirectory()
            .resolve("Receipt_" + safeReceipt + "_" + timestamp + ".pdf");

        com.itextpdf.text.Document document =
            new com.itextpdf.text.Document(com.itextpdf.text.PageSize.A6);
        com.itextpdf.text.pdf.PdfWriter.getInstance(document,
            new java.io.FileOutputStream(file.toFile()));
        document.open();

        com.itextpdf.text.Font titleFont =
            new com.itextpdf.text.Font(com.itextpdf.text.Font.FontFamily.HELVETICA, 14,
                com.itextpdf.text.Font.BOLD);
        com.itextpdf.text.Font normalFont =
            new com.itextpdf.text.Font(com.itextpdf.text.Font.FontFamily.HELVETICA, 10);

        document.add(new com.itextpdf.text.Paragraph(settings.getStoreName(), titleFont));
        if (!settings.getStoreAddress().isBlank())
            document.add(new com.itextpdf.text.Paragraph(settings.getStoreAddress(), normalFont));
        if (!settings.getStorePhone().isBlank())
            document.add(new com.itextpdf.text.Paragraph("Tel: " + settings.getStorePhone(), normalFont));

        // Restaurant order context
        String notes = sale.getOrderNotes();
        if (notes != null && !notes.isBlank()) {
            document.add(new com.itextpdf.text.Paragraph(notes, normalFont));
        }

        document.add(new com.itextpdf.text.Paragraph("Receipt: " + sale.getReceiptNumber(), normalFont));
        document.add(new com.itextpdf.text.Paragraph(
            "Date: " + DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm").format(sale.getCreatedAt()), normalFont));
        document.add(new com.itextpdf.text.Paragraph("Waiter: " + sale.getCashierName(), normalFont));
        document.add(new com.itextpdf.text.Paragraph("--------------------------------", normalFont));

        for (Sale.SaleItem item : sale.getItems()) {
            document.add(new com.itextpdf.text.Paragraph(
                item.getProductName() + "\n"
                + item.getQuantity() + " x " + fmt(item.getUnitPrice())
                + "     " + fmt(item.getLineTotal()), normalFont));
        }

        document.add(new com.itextpdf.text.Paragraph("--------------------------------", normalFont));
        document.add(new com.itextpdf.text.Paragraph("Subtotal: " + fmt(sale.getSubtotal()), normalFont));
        if (sale.getDiscountAmount() > 0)
            document.add(new com.itextpdf.text.Paragraph("Discount: -" + fmt(sale.getDiscountAmount()), normalFont));
        document.add(new com.itextpdf.text.Paragraph("VAT: " + fmt(sale.getTaxAmount()), normalFont));
        // Service charge line (read from orderNotes if present; here we just note it)
        document.add(new com.itextpdf.text.Paragraph("TOTAL: " + fmt(sale.getGrandTotal()), titleFont));
        document.add(new com.itextpdf.text.Paragraph(settings.getStoreFooter(), normalFont));
        document.close();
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
            g2.drawString("TEST PRINT — Restaurant POS", 10, y); y += 14;
            g2.drawString("Printer is working correctly.", 10, y); y += 14;
            g2.drawString(repeat("-", cols), 10, y);
            return Printable.PAGE_EXISTS;
        }, createPageFormat(settings.getPaperWidth()));
        try { job.print(); } catch (PrinterException e) {
            throw new RuntimeException("Test print failed: " + e.getMessage(), e);
        }
    }

    // ── Printer helpers ───────────────────────────────────────────────────────

    private void configurePrinter(PrinterJob job, String printerName) {
        if (printerName != null && !printerName.isBlank()) {
            for (javax.print.PrintService ps : PrintServiceLookup.lookupPrintServices(null, null)) {
                if (ps.getName().equals(printerName)) {
                    try { job.setPrintService(ps); } catch (Exception ignored) {}
                    break;
                }
            }
        }
    }

    private PageFormat createPageFormat(int paperWidthMm) {
        PrinterJob job = PrinterJob.getPrinterJob();
        PageFormat pf = job.defaultPage();
        Paper paper = new Paper();
        double widthPt  = paperWidthMm * 2.835;
        double heightPt = 1200; // tall enough for a full restaurant order
        paper.setSize(widthPt, heightPt);
        paper.setImageableArea(5, 5, widthPt - 10, heightPt - 10);
        pf.setPaper(paper);
        pf.setOrientation(PageFormat.PORTRAIT);
        return pf;
    }

    // ── Customer receipt printable ────────────────────────────────────────────

    private static class ReceiptPrintable implements Printable {
        private final Sale sale;
        private final AppSettings settings;
        private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

        ReceiptPrintable(Sale sale, AppSettings settings) {
            this.sale = sale; this.settings = settings;
        }

        @Override
        public int print(Graphics graphics, PageFormat pf, int page) throws PrinterException {
            if (page > 0) return NO_SUCH_PAGE;
            Graphics2D g = (Graphics2D) graphics;
            g.translate(pf.getImageableX(), pf.getImageableY());
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int cols = settings.getCharsPerLine();
            Font bold   = new Font("Monospaced", Font.BOLD,  9);
            Font normal = new Font("Monospaced", Font.PLAIN, 9);
            g.setColor(Color.BLACK);
            int y = 12, lh = 13;

            // Logo
            if (settings.getLogoPath() != null && !settings.getLogoPath().isBlank()) {
                try {
                    Image img = javax.imageio.ImageIO.read(new java.io.File(settings.getLogoPath()));
                    if (img != null) { g.drawImage(img, 10, y, 50, 30, null); y += 38; }
                } catch (Exception ignored) {}
            }

            // Header
            g.setFont(bold);   g.drawString(center(settings.getStoreName(), cols), 10, y); y += lh;
            g.setFont(normal);
            if (!settings.getStoreAddress().isBlank()) { g.drawString(center(settings.getStoreAddress(), cols), 10, y); y += lh; }
            if (!settings.getStorePhone().isBlank())   { g.drawString(center("Tel: " + settings.getStorePhone(), cols), 10, y); y += lh; }
            g.drawString(repeat("-", cols), 10, y); y += lh;

            // Restaurant order context (order type + table ref + waiter)
            String notes = sale.getOrderNotes();
            if (notes != null && !notes.isBlank()) {
                for (String part : notes.split("\\|")) {
                    String trimmed = part.trim();
                    if (!trimmed.isBlank()) { g.drawString(trimmed, 10, y); y += lh; }
                }
                g.drawString(repeat("-", cols), 10, y); y += lh;
            }

            // Receipt info
            g.setFont(bold);   g.drawString("ORDER RECEIPT", 10, y); y += lh; g.setFont(normal);
            g.drawString("Receipt#: " + sale.getReceiptNumber(), 10, y); y += lh;
            if (sale.getCreatedAt() != null) { g.drawString("Date: " + DT.format(sale.getCreatedAt()), 10, y); y += lh; }
            if (sale.getCashierName() != null) { g.drawString("Waiter: " + sale.getCashierName(), 10, y); y += lh; }
            g.drawString(repeat("-", cols), 10, y); y += lh;

            // Items
            for (Sale.SaleItem item : sale.getItems()) {
                String nameLine = truncate(item.getProductName(), cols - 12);
                g.drawString(nameLine, 10, y); y += lh;
                String priceLine = item.getQuantity() + " x " + fmt(item.getUnitPrice());
                String totalLine = fmt(item.getLineTotal());
                int pad = cols - priceLine.length() - totalLine.length();
                g.drawString(priceLine + repeat(" ", Math.max(1, pad)) + totalLine, 10, y); y += lh;
            }
            g.drawString(repeat("-", cols), 10, y); y += lh;

            // Totals
            g.drawString(padded("Subtotal:", fmt(sale.getSubtotal()), cols), 10, y); y += lh;
            if (sale.getDiscountAmount() > 0) {
                g.drawString(padded("Discount:", "-" + fmt(sale.getDiscountAmount()), cols), 10, y); y += lh;
            }
            if (sale.getTaxAmount() > 0) {
                g.drawString(padded("VAT (16%):", fmt(sale.getTaxAmount()), cols), 10, y); y += lh;
            }
            // Service charge (stored in settings)
            if (settings.getServiceChargeRate() > 0) {
                double sc = sale.getSubtotal() * settings.getServiceChargeRate() / 100.0;
                g.drawString(padded(
                    "Service (" + String.format("%.0f%%", settings.getServiceChargeRate()) + "):",
                    fmt(sc), cols), 10, y); y += lh;
            }
            g.setFont(bold);
            g.drawString(padded("TOTAL:", fmt(sale.getGrandTotal()), cols), 10, y); y += lh;
            g.setFont(normal);
            g.drawString(padded("Payment:", sale.getPaymentMethod(), cols), 10, y); y += lh;
            if ("CASH".equalsIgnoreCase(sale.getPaymentMethod()) && sale.getCashTendered() > 0) {
                g.drawString(padded("Cash:", fmt(sale.getCashTendered()), cols), 10, y); y += lh;
                g.drawString(padded("Change:", fmt(sale.getChange()), cols), 10, y); y += lh;
            }
            if (sale.getPaymentReference() != null && !sale.getPaymentReference().isBlank()) {
                g.drawString("Ref: " + sale.getPaymentReference(), 10, y); y += lh;
            }
            g.drawString(repeat("-", cols), 10, y); y += lh;

            // QR code
            try {
                BufferedImage qr = BarcodeUtil.generateQRCode(sale.getReceiptNumber(), 60);
                int qrX = (int)((pf.getImageableWidth() - 60) / 2);
                g.drawImage(qr, 10 + qrX, y, null); y += 68;
            } catch (Exception ignored) {}

            // Footer
            if (!settings.getStoreFooter().isBlank()) {
                g.drawString(center(settings.getStoreFooter(), cols), 10, y); y += lh;
            }
            g.drawString(repeat(" ", cols), 10, y);
            return PAGE_EXISTS;
        }
    }

    // ── Kitchen ticket printable ──────────────────────────────────────────────

    /**
     * Large-format kitchen ticket: clear item list, order context at top,
     * no prices, no QR — just what the kitchen needs.
     */
    private static class KitchenTicketPrintable implements Printable {
        private final Sale sale;
        private final AppSettings settings;
        private static final DateTimeFormatter TM = DateTimeFormatter.ofPattern("HH:mm");

        KitchenTicketPrintable(Sale sale, AppSettings settings) {
            this.sale = sale; this.settings = settings;
        }

        @Override
        public int print(Graphics graphics, PageFormat pf, int page) throws PrinterException {
            if (page > 0) return NO_SUCH_PAGE;
            Graphics2D g = (Graphics2D) graphics;
            g.translate(pf.getImageableX(), pf.getImageableY());
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int cols = settings.getCharsPerLine();
            // Kitchen uses larger fonts so items are readable from a distance
            Font big    = new Font("Monospaced", Font.BOLD,  13);
            Font medium = new Font("Monospaced", Font.BOLD,  11);
            Font small  = new Font("Monospaced", Font.PLAIN,  9);
            g.setColor(Color.BLACK);
            int y = 16, lhBig = 18, lhMed = 15, lhSml = 13;

            // ── Kitchen header ────────────────────────────────────────────────
            g.setFont(big);
            g.drawString("*** KITCHEN ORDER ***", 10, y); y += lhBig;

            // Order context bar (order type | table | waiter)
            String notes = sale.getOrderNotes();
            if (notes != null && !notes.isBlank()) {
                g.setFont(medium);
                for (String part : notes.split("\\|")) {
                    String trimmed = part.trim();
                    if (!trimmed.isBlank()) { g.drawString(trimmed, 10, y); y += lhMed; }
                }
            }

            // Receipt number + time
            g.setFont(small);
            g.drawString("Order#: " + sale.getReceiptNumber(), 10, y); y += lhSml;
            if (sale.getCreatedAt() != null) {
                g.drawString("Time:   " + TM.format(sale.getCreatedAt()), 10, y); y += lhSml;
            }
            g.drawString(repeat("=", cols), 10, y); y += lhSml;

            // ── Items (big, no prices) ────────────────────────────────────────
            g.setFont(big);
            g.drawString("ITEMS:", 10, y); y += lhBig;
            g.setFont(medium);
            for (Sale.SaleItem item : sale.getItems()) {
                // Quantity badge + name
                String qtyBadge = "[" + item.getQuantity() + "]";
                String name = truncate(item.getProductName(), cols - qtyBadge.length() - 2);
                g.drawString(qtyBadge + "  " + name, 10, y); y += lhMed + 2;
            }

            g.setFont(small);
            g.drawString(repeat("=", cols), 10, y); y += lhSml;
            g.drawString(repeat(" ", cols), 10, y); // paper feed gap
            return PAGE_EXISTS;
        }
    }

    // ── Shared formatting helpers ─────────────────────────────────────────────

    static String center(String text, int width) {
        if (text == null) return "";
        if (text.length() >= width) return text;
        int pad = (width - text.length()) / 2;
        return repeat(" ", pad) + text;
    }

    static String padded(String left, String right, int width) {
        int pad = width - left.length() - right.length();
        return left + repeat(" ", Math.max(1, pad)) + right;
    }

    static String repeat(String s, int n) {
        if (n <= 0) return "";
        return s.repeat(n);
    }

    static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max) : s;
    }

    static String fmt(double v) { return String.format("%.2f", v); }
}
