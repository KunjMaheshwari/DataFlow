package com.dayflow.zero.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.inbox.domain.CaptureType;
import com.dayflow.zero.inbox.domain.ExtractionMethod;
import com.dayflow.zero.inbox.domain.ExtractionResult;
import com.dayflow.zero.inbox.domain.InboxItem;
import com.dayflow.zero.inbox.domain.ProcessingStatus;
import com.dayflow.zero.inbox.infrastructure.InboxFileStorageAdapter;
import com.dayflow.zero.inbox.infrastructure.PdfBoxExtractionAdapter;
import com.dayflow.zero.inbox.infrastructure.TesseractOcrAdapter;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InboxExtractionUnitTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldExtractTextFromRealMultiPagePdf() throws Exception {
        Path pdf = tempDir.resolve("bill.pdf");
        try (PDDocument doc = new PDDocument()) {
            for (int i = 1; i <= 2; i++) {
                PDPage page = new PDPage();
                doc.addPage(page);
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    cs.newLineAtOffset(50, 700);
                    cs.showText("DayFlow Zero Electricity Bill Page " + i + " Amount Due 84.50");
                    cs.endText();
                }
            }
            doc.save(pdf.toFile());
        }

        TesseractOcrAdapter missingOcr = new TesseractOcrAdapter(true, "/nonexistent/tesseract", "eng", 10);
        PdfBoxExtractionAdapter pdfAdapter = new PdfBoxExtractionAdapter(missingOcr);

        ExtractionResult result = pdfAdapter.extractPdf(pdf);
        assertThat(result.status()).isEqualTo(ProcessingStatus.READY_FOR_REVIEW);
        assertThat(result.method()).isEqualTo(ExtractionMethod.PDFBOX_TEXT);
        assertThat(result.pageCount()).isEqualTo(2);
        assertThat(result.extractedText()).contains("--- Page 1 ---");
        assertThat(result.extractedText()).contains("Electricity Bill Page 2");
    }

    @Test
    void shouldClassifyScannedPdfAsNeedsOcrWhenTesseractUnavailable() throws Exception {
        Path scanned = tempDir.resolve("scanned.pdf");
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage()); // No embedded text
            doc.save(scanned.toFile());
        }

        TesseractOcrAdapter missingOcr = new TesseractOcrAdapter(true, "/nonexistent/tesseract", "eng", 10);
        PdfBoxExtractionAdapter pdfAdapter = new PdfBoxExtractionAdapter(missingOcr);

        ExtractionResult result = pdfAdapter.extractPdf(scanned);
        assertThat(result.status()).isEqualTo(ProcessingStatus.NEEDS_OCR);
        assertThat(result.pageCount()).isEqualTo(1);
        assertThat(result.errorCode()).isEqualTo("OCR_UNAVAILABLE");
    }

    @Test
    void shouldRejectCorruptedPdfAndExcessivePageCount() throws Exception {
        Path corrupted = tempDir.resolve("corrupted.pdf");
        Files.writeString(corrupted, "%PDF-1.7\nthis-is-corrupted-binary-garbage");

        TesseractOcrAdapter missingOcr = new TesseractOcrAdapter(true, "/nonexistent/tesseract", "eng", 10);
        PdfBoxExtractionAdapter pdfAdapter = new PdfBoxExtractionAdapter(missingOcr);

        ExtractionResult corruptRes = pdfAdapter.extractPdf(corrupted);
        assertThat(corruptRes.status()).isEqualTo(ProcessingStatus.FAILED);
        assertThat(corruptRes.errorCode()).isEqualTo("PDF_CORRUPTED");

        Path huge = tempDir.resolve("huge.pdf");
        try (PDDocument doc = new PDDocument()) {
            for (int i = 0; i < InboxItem.MAX_PDF_PAGES + 1; i++) {
                doc.addPage(new PDPage());
            }
            doc.save(huge.toFile());
        }
        ExtractionResult hugeRes = pdfAdapter.extractPdf(huge);
        assertThat(hugeRes.status()).isEqualTo(ProcessingStatus.FAILED);
        assertThat(hugeRes.errorCode()).isEqualTo("PAGE_LIMIT_EXCEEDED");
    }

    @Test
    void shouldValidateMagicBytesAndSanitizeFilenames() {
        InboxFileStorageAdapter storage = new InboxFileStorageAdapter(tempDir.toString());

        byte[] png = new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        byte[] jpeg = new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0};
        byte[] pdf = "%PDF-1.4\n".getBytes(StandardCharsets.UTF_8);

        assertThat(storage.validateUpload("../../etc/receipt.png", png).sanitizedFilename())
                .isEqualTo("receipt.png");
        assertThat(storage.validateUpload("photo.jpg", jpeg).captureType()).isEqualTo(CaptureType.JPEG);
        assertThat(storage.validateUpload("doc.pdf", pdf).captureType()).isEqualTo(CaptureType.PDF);

        assertThatThrownBy(() -> storage.validateUpload("script.pdf", "alert(1)".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(DomainValidationException.class);
    }

    static byte[] createSamplePdfBytes(String text) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            if (text != null && !text.isBlank()) {
                try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    cs.newLineAtOffset(50, 700);
                    cs.showText(text);
                    cs.endText();
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
