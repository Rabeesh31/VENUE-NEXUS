package com.venuenexus.qr;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Component;

/**
 * Renders A4 print sheets at 300 dpi (2480x3508 px) containing venue name, resource name,
 * an 11.9 cm QR code (1400 px), and "Scan to order", and embeds the sheet in a single-page A4 PDF.
 * Raw token text is never printed.
 */
@Component
public class QrSheetRenderer {

    public static final int WIDTH = 2480;
    public static final int HEIGHT = 3508;
    static final int QR_PIXELS = 1400;

    static {
        System.setProperty("java.awt.headless", "true");
    }

    public byte[] renderPng(String venueName, String resourceName, String qrContent) {
        String safeVenue = venueName != null ? venueName : "";
        String safeResource = resourceName != null ? resourceName : "";

        BufferedImage sheet = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, WIDTH, HEIGHT);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setColor(Color.BLACK);

            int maxTextWidth = WIDTH - 400;
            drawCentered(g, safeVenue, 450, 96, 40, maxTextWidth, Font.BOLD);
            drawCentered(g, safeResource, 900, 240, 80, maxTextWidth, Font.BOLD);

            BufferedImage qr = MatrixToImageWriter.toBufferedImage(encode(qrContent));
            g.drawImage(qr, (WIDTH - QR_PIXELS) / 2, 1150, null);

            drawCentered(g, "Scan to order", 1150 + QR_PIXELS + 260, 110, 60, maxTextWidth, Font.PLAIN);
        } finally {
            g.dispose();
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(sheet, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not encode the QR sheet PNG", ex);
        }
    }

    public byte[] pngToPdf(byte[] png) {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            PDImageXObject image = PDImageXObject.createFromByteArray(document, png, "qr-sheet");
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.drawImage(image, 0, 0, PDRectangle.A4.getWidth(), PDRectangle.A4.getHeight());
            }
            document.save(out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException("Could not build the QR sheet PDF", ex);
        }
    }

    private BitMatrix encode(String content) {
        try {
            Map<EncodeHintType, Object> hints = Map.of(
                    EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                    EncodeHintType.MARGIN, 2,
                    EncodeHintType.CHARACTER_SET, "UTF-8");
            return new QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, QR_PIXELS, QR_PIXELS, hints);
        } catch (WriterException ex) {
            throw new IllegalStateException("Could not encode the QR code", ex);
        }
    }

    private static void drawCentered(
            Graphics2D g, String text, int baselineY, int maxSize, int minSize, int maxWidth, int style) {
        int size = maxSize;
        FontMetrics fm = null;
        while (size >= minSize) {
            g.setFont(new Font(Font.SANS_SERIF, style, size));
            fm = g.getFontMetrics();
            if (fm.stringWidth(text) <= maxWidth) {
                break;
            }
            size -= 4;
        }
        if (fm == null) {
            return;
        }
        g.drawString(text, (WIDTH - fm.stringWidth(text)) / 2, baselineY);
    }
}
