package com.venuenexus.platform.storage;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Local filesystem fallback implementation of {@link ObjectStore}.
 * Strictly blocks path traversal across buckets and keys.
 */
public class LocalObjectStore implements ObjectStore {

    private static final Pattern SAFE_BUCKET = Pattern.compile("^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$");

    private final Path rootDir;
    private final Clock clock;

    public LocalObjectStore(Path rootDir) {
        this(rootDir, Clock.systemUTC());
    }

    public LocalObjectStore(Path rootDir, Clock clock) {
        this.rootDir = Objects.requireNonNull(rootDir, "rootDir must not be null").toAbsolutePath().normalize();
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        try {
            Files.createDirectories(this.rootDir);
        } catch (IOException ex) {
            throw new ObjectStorageException("Failed to initialize local object store directory", ex);
        }
    }

    @Override
    public void put(String bucket, String key, InputStream content, long contentLength, String contentType) {
        Objects.requireNonNull(content, "content must not be null");
        Path target = resolveSafePath(bucket, key);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new ObjectStorageException("Failed to store object in local store", ex);
        }
    }

    @Override
    public InputStream get(String bucket, String key) {
        Path target = resolveSafePath(bucket, key);
        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            throw new ObjectStorageException("Object not found in local store");
        }
        try {
            return Files.newInputStream(target);
        } catch (IOException ex) {
            throw new ObjectStorageException("Failed to open object stream from local store", ex);
        }
    }

    @Override
    public boolean exists(String bucket, String key) {
        Path target = resolveSafePath(bucket, key);
        return Files.exists(target) && Files.isRegularFile(target);
    }

    @Override
    public void delete(String bucket, String key) {
        Path target = resolveSafePath(bucket, key);
        try {
            Files.deleteIfExists(target);
        } catch (IOException ex) {
            throw new ObjectStorageException("Failed to delete object from local store", ex);
        }
    }

    @Override
    public String presignGet(String bucket, String key, Duration ttl) {
        if (ttl == null || ttl.isNegative() || ttl.isZero()) {
            throw new IllegalArgumentException("Presign TTL must be positive");
        }
        Path target = resolveSafePath(bucket, key);
        if (!Files.exists(target)) {
            throw new ObjectStorageException("Cannot presign missing object");
        }
        Instant expiresAt = Instant.now(clock).plus(ttl);
        String encodedExpiry = URLEncoder.encode(expiresAt.toString(), StandardCharsets.UTF_8);
        return target.toUri() + "?expiresAt=" + encodedExpiry;
    }

    Path resolveSafePath(String bucket, String key) {
        if (bucket == null || !SAFE_BUCKET.matcher(bucket).matches()) {
            throw new ObjectStorageException("Invalid bucket name");
        }
        if (key == null || key.isBlank() || key.indexOf('\0') >= 0) {
            throw new ObjectStorageException("Invalid object key");
        }
        String normalizedKey = key.replace('\\', '/');
        if (normalizedKey.startsWith("/") || normalizedKey.contains(":")) {
            throw new ObjectStorageException("Absolute or drive-qualified object keys are forbidden");
        }
        String[] segments = normalizedKey.split("/");
        for (String segment : segments) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                throw new ObjectStorageException("Path traversal or empty segment detected in object key");
            }
        }
        Path bucketRoot = rootDir.resolve(bucket).normalize();
        if (!bucketRoot.startsWith(rootDir)) {
            throw new ObjectStorageException("Bucket escapes root directory");
        }
        Path resolved = bucketRoot.resolve(normalizedKey).normalize();
        if (!resolved.startsWith(bucketRoot) || resolved.equals(bucketRoot)) {
            throw new ObjectStorageException("Object key escapes bucket directory");
        }
        return resolved;
    }
}

