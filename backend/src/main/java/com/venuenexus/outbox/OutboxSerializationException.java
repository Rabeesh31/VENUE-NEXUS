package com.venuenexus.outbox;

/**
 * Non-retryable exception raised when an outbox payload fails structural envelope validation.
 */
public class OutboxSerializationException extends RuntimeException {

    public OutboxSerializationException(String message) {
        super(message);
    }

    public OutboxSerializationException(String message, Throwable cause) {
        super(message, cause);
    }
}

