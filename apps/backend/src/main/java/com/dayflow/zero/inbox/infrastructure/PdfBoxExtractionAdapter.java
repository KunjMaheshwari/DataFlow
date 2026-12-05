package com.dayflow.zero.inbox.infrastructure;

import com.dayflow.zero.inbox.domain.ExtractionMethod;
import com.dayflow.zero.inbox.domain.ExtractionResult;
import com.dayflow.zero.inbox.domain.InboxItem;
import com.dayflow.zero.inbox.domain.ProcessingStatus;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/**
 * Local PDF text extraction via Apache PDFBox 3.x with scanned-PDF detection
 * and single-page-at-a-time Tesseract OCR fallback when local OCR is available.
 */
@Component
public class PdfBoxExtractionAdapter {

    private static final int MIN_EMBEDDED_TEXT_CHARS = 20;
    private static final float OCR_RENDER_DPI = 150f;

    private final TesseractOcrAdapter ocrAdapter;

    public PdfBoxExtractionAdapter(TesseractOcrAdapter ocrAdapter) {
        this.ocrAdapter = ocrAdapter;
    }

    public ExtractionResult extractPdf(Path pdfPath) {
        try (PDDocument document = Loader.loadPDF(pdfPath.toFile())) {
            int pages = document.getNumberOfPages();
            if (pages <= 0) {
                return ExtractionResult.failed(0, "EMPTY_PDF", "PDF contains zero pages.");
            }
            if (pages > InboxItem.MAX_PDF_PAGES) {
                return ExtractionResult.failed(
                        pages,
                        "PAGE_LIMIT_EXCEEDED",
                        "PDF has " + pages + " pages, exceeding the " + InboxItem.MAX_PDF_PAGES + "-page limit.");
            }

            String embedded = extractEmbeddedText(document, pages);
            if (embedded.trim().length() >= MIN_EMBEDDED_TEXT_CHARS) {
                return ExtractionResult.ready(embedded.trim(), pages, ExtractionMethod.PDFBOX_TEXT);
            }

            // Insufficient embedded text -> scanned/image-only PDF
            if (!ocrAdapter.isAvailable()) {
                return ExtractionResult.needsOcr(
                        pages,
                        "Scanned PDF detected with insufficient embedded text, and Tesseract OCR is not installed locally.");
            }

            return runPageByPageOcr(document, pages);
        } catch (IOException e) {
            return ExtractionResult.failed(null, "PDF_CORRUPTED", "Unable to parse PDF document: " + e.getMessage());
        } catch (Exception e) {
            return ExtractionResult.failed(null, "PDF_EXTRACTION_ERROR", "PDF extraction failed: " + e.getMessage());
        }
    }

    private String extractEmbeddedText(PDDocument document, int pages) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        StringBuilder sb = new StringBuilder();
        for (int p = 1; p <= pages; p++) {
            stripper.setStartPage(p);
            stripper.setEndPage(p);
            String pageText = stripper.getText(document);
            if (pageText != null && !pageText.isBlank()) {
                if (pages > 1) {
                    if (!sb.isEmpty()) sb.append("\n\n");
                    sb.append("--- Page ").append(p).append(" ---\n");
                }
                sb.append(pageText.trim());
            }
        }
        return sb.toString();
    }

    private ExtractionResult runPageByPageOcr(PDDocument document, int pages) throws IOException {
        PDFRenderer renderer = new PDFRenderer(document);
        StringBuilder combined = new StringBuilder();
        for (int i = 0; i < pages; i++) {
            Path tempPng = Files.createTempFile("dayflow-ocr-p" + (i + 1) + "-", ".png");
            try {
                BufferedImage img = renderer.renderImageWithDPI(i, OCR_RENDER_DPI);
                ImageIO.write(img, "png", tempPng.toFile());
                ExtractionResult pageRes = ocrAdapter.extractImage(tempPng);
                if (pageRes.status() != ProcessingStatus.READY_FOR_REVIEW) {
                    return ExtractionResult.failed(
                            pages,
                            pageRes.errorCode() != null ? pageRes.errorCode() : "OCR_FAILED",
                            "OCR failed on page " + (i + 1) + ": " + pageRes.errorMessage());
                }
                if (!pageRes.extractedText().isBlank()) {
                    if (pages > 1) {
                        if (!combined.isEmpty()) combined.append("\n\n");
                        combined.append("--- Page ").append(i + 1).append(" ---\n");
                    }
                    combined.append(pageRes.extractedText());
                }
            } finally {
                Files.deleteIfExists(tempPng);
            }
        }
        return ExtractionResult.ready(combined.toString().trim(), pages, ExtractionMethod.TESSERACT_OCR);
    }
}
