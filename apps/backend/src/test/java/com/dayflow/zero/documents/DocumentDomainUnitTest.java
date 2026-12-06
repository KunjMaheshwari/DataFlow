package com.dayflow.zero.documents;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dayflow.zero.common.DomainValidationException;
import com.dayflow.zero.documents.domain.DocumentModels;
import com.dayflow.zero.documents.domain.DocumentModels.SupportedFileFormat;
import com.dayflow.zero.documents.infrastructure.DocumentVaultAdapter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

class DocumentDomainUnitTest {

    @Test
    void shouldValidateFileSignaturesAndRejectExecutablesAndPathTraversal() throws Exception {
        Path tmp = Files.createTempDirectory("dayflow-doc-unit-");
        tmp.toFile().deleteOnExit();
        DocumentVaultAdapter vault = new DocumentVaultAdapter(tmp.toString());

        assertThat(DocumentVaultAdapter.detectFileFormat("invoice.pdf", "%PDF-1.7\n...".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo(SupportedFileFormat.PDF);
        assertThat(DocumentVaultAdapter.detectFileFormat("scan.png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}))
                .isEqualTo(SupportedFileFormat.PNG);
        assertThat(DocumentVaultAdapter.detectFileFormat("photo.jpg", new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00}))
                .isEqualTo(SupportedFileFormat.JPEG);
        assertThat(DocumentVaultAdapter.detectFileFormat("pic.webp", new byte[]{'R', 'I', 'F', 'F', 1, 2, 3, 4, 'W', 'E', 'B', 'P'}))
                .isEqualTo(SupportedFileFormat.WEBP);
        assertThat(DocumentVaultAdapter.detectFileFormat("notes.txt", "Hello local library".getBytes(StandardCharsets.UTF_8)))
                .isEqualTo(SupportedFileFormat.TXT);

        // Reject Windows PE/MZ executable disguised as .txt
        assertThatThrownBy(() -> vault.validate("malware.txt", new byte[]{'M', 'Z', 0x00, 0x01}))
                .isInstanceOf(DomainValidationException.class);

        // Reject ELF executable
        assertThatThrownBy(() -> vault.validate("run.sh", new byte[]{0x7F, 'E', 'L', 'F'}))
                .isInstanceOf(DomainValidationException.class);

        // Path traversal guard
        assertThatThrownBy(() -> vault.resolveSafePath("documents/../../etc/passwd"))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> vault.resolveSafePath("/abs/path.pdf"))
                .isInstanceOf(DomainValidationException.class);

        // Filename sanitization
        assertThat(DocumentVaultAdapter.sanitizeDisplayFilename("../../secret/my-bill.pdf", SupportedFileFormat.PDF))
                .isEqualTo("my-bill.pdf");
    }

    @Test
    void shouldNormalizeAndDeduplicateTagsAndValidateMetadata() {
        List<String> tags = DocumentModels.normalizeTags(List.of("  Tax  2026 ", "tax 2026", "RECEIPT", "  "));
        assertThat(tags).containsExactly("tax 2026", "receipt");

        assertThatThrownBy(() -> DocumentModels.validateDisplayName("   "))
                .isInstanceOf(DomainValidationException.class);
        assertThatThrownBy(() -> DocumentModels.validateFolderName(""))
                .isInstanceOf(DomainValidationException.class);
    }
}
