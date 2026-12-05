package com.dayflow.zero.inbox.infrastructure;

import com.dayflow.zero.inbox.domain.CaptureType;
import com.dayflow.zero.inbox.domain.ExtractionResult;
import java.nio.file.Path;
import org.springframework.stereotype.Component;

@Component
public class CompositeDocumentExtractionEngine implements DocumentExtractionEngine {

    private final PdfBoxExtractionAdapter pdfAdapter;
    private final TesseractOcrAdapter ocrAdapter;

    public CompositeDocumentExtractionEngine(
            PdfBoxExtractionAdapter pdfAdapter,
            TesseractOcrAdapter ocrAdapter) {
        this.pdfAdapter = pdfAdapter;
        this.ocrAdapter = ocrAdapter;
    }

    @Override
    public ExtractionResult extract(CaptureType captureType, Path filePath) {
        return switch (captureType) {
            case PDF -> pdfAdapter.extractPdf(filePath);
            case PNG, JPEG -> ocrAdapter.extractImage(filePath);
            case TEXT -> ExtractionResult.failed(null, "UNSUPPORTED", "Text items do not require file extraction.");
        };
    }
}
