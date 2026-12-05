package com.dayflow.zero.inbox.infrastructure;

import com.dayflow.zero.inbox.domain.CaptureType;
import com.dayflow.zero.inbox.domain.ExtractionResult;
import java.nio.file.Path;

public interface DocumentExtractionEngine {
    ExtractionResult extract(CaptureType captureType, Path filePath);
}
