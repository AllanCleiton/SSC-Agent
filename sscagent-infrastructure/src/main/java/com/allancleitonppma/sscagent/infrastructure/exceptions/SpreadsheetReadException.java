package com.allancleitonppma.sscagent.infrastructure.exceptions;

public class SpreadsheetReadException extends RuntimeException {

    public SpreadsheetReadException(String message, Throwable cause) {
        super(message, cause);
    }
}