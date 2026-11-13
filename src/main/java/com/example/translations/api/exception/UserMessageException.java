package com.example.translations.api.exception;

public class UserMessageException extends IllegalArgumentException {
    public UserMessageException(String message) {
        super(message);
    }

    public UserMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
