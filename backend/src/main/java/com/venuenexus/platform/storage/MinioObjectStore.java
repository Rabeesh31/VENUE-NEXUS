package com.venuenexus.platform.storage;

import io.minio.BucketExistsArgs;
import io.minio.GetObjectArgs;
import io.minio.GetPresignedObjectUrlArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.RemoveObjectArgs;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import io.minio.http.Method;

import java.io.InputStream;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * MinIO S3-compatible implementation of {@link ObjectStore}.
 */
public class MinioObjectStore implements ObjectStore {

    private static final Pattern SAFE_BUCKET = Pattern.compile("^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$");
    private static final long UNKNOWN_PART_SIZE = 10L * 1024 * 1024;

    private final MinioOperations operations;

    public MinioObjectStore(MinioClient minioClient) {
        this(new SdkMinioOperations(Objects.requireNonNull(minioClient, "minioClient must not be null")));
    }

    MinioObjectStore(MinioOperations operations) {
        this.operations = Objects.requireNonNull(operations, "operations must not be null");
    }

    @Override
    public void put(String bucket, String key, InputStream content, long contentLength, String contentType) {
        validateBucketAndKey(bucket, key);
        Objects.requireNonNull(content, "content must not be null");
        try {
            if (!operations.bucketExists(bucket)) {
                operations.makeBucket(bucket);
            }
            operations.putObject(bucket, key, content, contentLength, contentType);
        } catch (Exception ex) {
            throw new ObjectStorageException("Failed to upload object to MinIO", ex);
        }
    }

    @Override
    public InputStream get(String bucket, String key) {
        validateBucketAndKey(bucket, key);
        try {
            return operations.getObject(bucket, key);
        } catch (Exception ex) {
            throw new ObjectStorageException("Failed to download object from MinIO", ex);
        }
    }

    @Override
    public boolean exists(String bucket, String key) {
        validateBucketAndKey(bucket, key);
        try {
            return operations.statObject(bucket, key);
        } catch (ErrorResponseException ex) {
            if ("NoSuchKey".equals(ex.errorResponse().code()) || "NoSuchBucket".equals(ex.errorResponse().code())) {
                return false;
            }
            throw new ObjectStorageException("Failed to check object existence in MinIO", ex);
        } catch (Exception ex) {
            throw new ObjectStorageException("Failed to check object existence in MinIO", ex);
        }
    }

    @Override
    public void delete(String bucket, String key) {
        validateBucketAndKey(bucket, key);
        try {
            operations.removeObject(bucket, key);
        } catch (Exception ex) {
            throw new ObjectStorageException("Failed to delete object from MinIO", ex);
        }
    }

    @Override
    public String presignGet(String bucket, String key, Duration ttl) {
        validateBucketAndKey(bucket, key);
        if (ttl == null || ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException("Presign TTL must be positive");
        }
        int seconds = Math.toIntExact(Math.min(ttl.toSeconds(), TimeUnit.DAYS.toSeconds(7)));
        if (seconds < 1) {
            seconds = 1;
        }
        try {
            return operations.presignGet(bucket, key, seconds);
        } catch (Exception ex) {
            throw new ObjectStorageException("Failed to presign object URL in MinIO", ex);
        }
    }

    private void validateBucketAndKey(String bucket, String key) {
        if (bucket == null || !SAFE_BUCKET.matcher(bucket).matches()) {
            throw new ObjectStorageException("Invalid bucket name");
        }
        if (key == null || key.isBlank() || key.contains("..") || key.startsWith("/") || key.contains("\\")) {
            throw new ObjectStorageException("Invalid object key");
        }
    }

    interface MinioOperations {
        boolean bucketExists(String bucket) throws Exception;

        void makeBucket(String bucket) throws Exception;

        void putObject(String bucket, String key, InputStream content, long contentLength, String contentType) throws Exception;

        InputStream getObject(String bucket, String key) throws Exception;

        boolean statObject(String bucket, String key) throws Exception;

        void removeObject(String bucket, String key) throws Exception;

        String presignGet(String bucket, String key, int expirySeconds) throws Exception;
    }

    private static final class SdkMinioOperations implements MinioOperations {
        private final MinioClient minioClient;

        private SdkMinioOperations(MinioClient minioClient) {
            this.minioClient = minioClient;
        }

        @Override
        public boolean bucketExists(String bucket) throws Exception {
            return minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build());
        }

        @Override
        public void makeBucket(String bucket) throws Exception {
            minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        }

        @Override
        public void putObject(String bucket, String key, InputStream content, long contentLength, String contentType) throws Exception {
            PutObjectArgs.Builder builder = PutObjectArgs.builder()
                    .bucket(bucket)
                    .object(key);
            if (contentLength >= 0) {
                builder.stream(content, contentLength, -1);
            } else {
                builder.stream(content, -1, UNKNOWN_PART_SIZE);
            }
            if (contentType != null && !contentType.isBlank()) {
                builder.contentType(contentType);
            }
            minioClient.putObject(builder.build());
        }

        @Override
        public InputStream getObject(String bucket, String key) throws Exception {
            return minioClient.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build());
        }

        @Override
        public boolean statObject(String bucket, String key) throws Exception {
            minioClient.statObject(StatObjectArgs.builder().bucket(bucket).object(key).build());
            return true;
        }

        @Override
        public void removeObject(String bucket, String key) throws Exception {
            minioClient.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(key).build());
        }

        @Override
        public String presignGet(String bucket, String key, int expirySeconds) throws Exception {
            return minioClient.getPresignedObjectUrl(GetPresignedObjectUrlArgs.builder()
                    .method(Method.GET)
                    .bucket(bucket)
                    .object(key)
                    .expiry(expirySeconds, TimeUnit.SECONDS)
                    .build());
        }
    }
}
