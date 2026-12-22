package com.venuenexus.platform.storage;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MinioObjectStoreTest {

    @Test
    @DisplayName("MinioObjectStore ensures bucket exists, uploads, reads stream, presigns, and deletes")
    void minioLifecycleWorksCleanly() throws Exception {
        InMemoryMinioOperations ops = new InMemoryMinioOperations();
        MinioObjectStore store = new MinioObjectStore(ops);
        byte[] payload = "QR-SHEET-PNG-DATA".getBytes(StandardCharsets.UTF_8);

        store.put("qr-sheets", "tenant-1/resource-1/sheet.png", new ByteArrayInputStream(payload), payload.length, "image/png");

        assertThat(ops.buckets).contains("qr-sheets");
        assertThat(store.exists("qr-sheets", "tenant-1/resource-1/sheet.png")).isTrue();
        try (InputStream stream = store.get("qr-sheets", "tenant-1/resource-1/sheet.png")) {
            assertThat(stream.readAllBytes()).isEqualTo(payload);
        }

        String presignedUrl = store.presignGet("qr-sheets", "tenant-1/resource-1/sheet.png", Duration.ofMinutes(15));
        assertThat(presignedUrl)
                .contains("/qr-sheets/tenant-1/resource-1/sheet.png")
                .contains("X-Amz-Expires=900");

        store.delete("qr-sheets", "tenant-1/resource-1/sheet.png");
        assertThat(store.exists("qr-sheets", "tenant-1/resource-1/sheet.png")).isFalse();
    }

    @Test
    @DisplayName("MinioObjectStore rejects path traversal and non-positive presign TTL")
    void minioRejectsInvalidKeysAndTtl() {
        MinioObjectStore store = new MinioObjectStore(new InMemoryMinioOperations());
        assertThatThrownBy(() -> store.presignGet("qr-sheets", "../bad.pdf", Duration.ofMinutes(5)))
                .isInstanceOf(ObjectStorageException.class);
        assertThatThrownBy(() -> store.presignGet("qr-sheets", "ok.pdf", Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static final class InMemoryMinioOperations implements MinioObjectStore.MinioOperations {
        private final Set<String> buckets = ConcurrentHashMap.newKeySet();
        private final Map<String, byte[]> objects = new ConcurrentHashMap<>();

        @Override
        public boolean bucketExists(String bucket) {
            return buckets.contains(bucket);
        }

        @Override
        public void makeBucket(String bucket) {
            buckets.add(bucket);
        }

        @Override
        public void putObject(String bucket, String key, InputStream content, long contentLength, String contentType) throws Exception {
            objects.put(bucket + "/" + key, content.readAllBytes());
        }

        @Override
        public InputStream getObject(String bucket, String key) {
            byte[] bytes = objects.get(bucket + "/" + key);
            if (bytes == null) {
                throw new IllegalStateException("Missing object");
            }
            return new ByteArrayInputStream(bytes);
        }

        @Override
        public boolean statObject(String bucket, String key) {
            return objects.containsKey(bucket + "/" + key);
        }

        @Override
        public void removeObject(String bucket, String key) {
            objects.remove(bucket + "/" + key);
        }

        @Override
        public String presignGet(String bucket, String key, int expirySeconds) {
            return "http://127.0.0.1:9000/" + bucket + "/" + key + "?X-Amz-Expires=" + expirySeconds;
        }
    }
}
