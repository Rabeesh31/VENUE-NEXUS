package com.venuenexus.platform.storage;

/**
 * Runtime exception raised by {@link ObjectStore} implementations on I/O, validation,
 * or missing-object failures.
 */
public class ObjectStorageException extends RuntimeException {

    public ObjectStorageException(String message) {
        super(message);
    }

    public ObjectStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}

