package com.venuenexus.platform.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalObjectStoreTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Put, exists, get, presignGet, and delete work cleanly using streams")
    void putGetExistsPresignDeleteLifecycle() throws Exception {
        LocalObjectStore store = new LocalObjectStore(tempDir);
        byte[] payload = "QR-SHEET-PDF-BYTES".getBytes(StandardCharsets.UTF_8);

        store.put("qr-sheets", "tenant-a/table-7.pdf", new ByteArrayInputStream(payload), payload.length, "application/pdf");

        assertThat(store.exists("qr-sheets", "tenant-a/table-7.pdf")).isTrue();
        try (InputStream stream = store.get("qr-sheets", "tenant-a/table-7.pdf")) {
            assertThat(stream.readAllBytes()).isEqualTo(payload);
        }

        String presigned = store.presignGet("qr-sheets", "tenant-a/table-7.pdf", Duration.ofMinutes(15));
        assertThat(presigned).contains("expiresAt=");

        store.delete("qr-sheets", "tenant-a/table-7.pdf");
        assertThat(store.exists("qr-sheets", "tenant-a/table-7.pdf")).isFalse();
    }

    @Test
    @DisplayName("Path traversal attempts in bucket or key are rejected")
    void rejectsPathTraversalAttempts() {
        LocalObjectStore store = new LocalObjectStore(tempDir);
        byte[] payload = "x".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> store.put("qr-sheets", "../escape.pdf", new ByteArrayInputStream(payload), 1, "application/pdf"))
                .isInstanceOf(ObjectStorageException.class);
        assertThatThrownBy(() -> store.put("qr-sheets", "tenant/../../secret.txt", new ByteArrayInputStream(payload), 1, "text/plain"))
                .isInstanceOf(ObjectStorageException.class);
        assertThatThrownBy(() -> store.put("qr-sheets", "/etc/passwd", new ByteArrayInputStream(payload), 1, "text/plain"))
                .isInstanceOf(ObjectStorageException.class);
        assertThatThrownBy(() -> store.put("qr-sheets", "a\\..\\b.txt", new ByteArrayInputStream(payload), 1, "text/plain"))
                .isInstanceOf(ObjectStorageException.class);
        assertThatThrownBy(() -> store.put("qr-sheets", "C:drive.txt", new ByteArrayInputStream(payload), 1, "text/plain"))
                .isInstanceOf(ObjectStorageException.class);
        assertThatThrownBy(() -> store.get("../bad-bucket", "file.pdf"))
                .isInstanceOf(ObjectStorageException.class);
    }
}

