package com.example.demo.exception;

import java.util.Collections;
import java.util.List;

public class MasterDataValidationException extends RuntimeException {

    private final List<RowError> rowErrors;

    public MasterDataValidationException(String message, List<RowError> rowErrors) {
        super(message);
        this.rowErrors = rowErrors != null ? List.copyOf(rowErrors) : Collections.emptyList();
    }

    public List<RowError> getRowErrors() {
        return rowErrors;
    }

    public record RowError(int row, String field, String rejectedValue, String message) {
    }
}
