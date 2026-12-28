package com.venuenexus.platform.storage;

import java.io.InputStream;
import java.time.Duration;

/**
 * Shared abstraction for object storage (MinIO in deployment, local volume fallback).
 * Uses streaming I/O so large objects are not buffered fully in memory.
 */
public interface ObjectStore {

    void put(String bucket, String key, InputStream content, long contentLength, String contentType);

    InputStream get(String bucket, String key);

    boolean exists(String bucket, String key);

    void delete(String bucket, String key);

    String presignGet(String bucket, String key, Duration ttl);
}

