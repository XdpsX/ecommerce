package com.ecommerce.api.shared.error;

public final class MediaDependencyException extends RuntimeException {
    public MediaDependencyException() {
        super("Media assignment verification is temporarily unavailable.");
    }
}
