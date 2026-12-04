package com.example.demo.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Validates pagination bounds and per-resource sort allow-lists to prevent arbitrary
 * JPA property path traversal, PropertyReferenceException 500s, and unindexed scans.
 */
public final class SortAllowListValidator {

    public static final int DEFAULT_MAX_PAGE_SIZE = 100;

    private SortAllowListValidator() {
    }

    public static Pageable validate(Pageable pageable,
                                    Set<String> allowedFields,
                                    Sort defaultSort,
                                    int maxPageSize) {
        if (pageable == null) {
            return PageRequest.of(0, Math.min(20, maxPageSize), defaultSort);
        }
        int page = pageable.getPageNumber();
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        int cappedSize = Math.min(Math.max(1, pageable.getPageSize()), maxPageSize);

        Sort sort = pageable.getSort();
        if (sort.isUnsorted()) {
            return PageRequest.of(page, cappedSize, defaultSort);
        }
        validateSort(sort, allowedFields);
        return PageRequest.of(page, cappedSize, sort);
    }

    public static Pageable validateWithExplicitParams(Pageable pageable,
                                                      String sortParam,
                                                      String dirParam,
                                                      Set<String> allowedFields,
                                                      Sort defaultSort,
                                                      int maxPageSize) {
        Pageable validatedPageable = validate(pageable, allowedFields, defaultSort, maxPageSize);
        if (sortParam == null || sortParam.isBlank()) {
            return validatedPageable;
        }
        String trimmedField = sortParam.split(",")[0].trim();
        validateProperty(trimmedField, allowedFields);

        Sort.Direction direction = "asc".equalsIgnoreCase(dirParam)
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;
        return PageRequest.of(
                validatedPageable.getPageNumber(),
                validatedPageable.getPageSize(),
                Sort.by(direction, trimmedField));
    }

    public static void validateSort(Sort sort, Set<String> allowedFields) {
        if (sort == null || sort.isUnsorted()) {
            return;
        }
        for (Sort.Order order : sort) {
            validateProperty(order.getProperty(), allowedFields);
        }
    }

    public static Sort buildSort(String sortField, String dir, Set<String> allowedFields, String defaultField) {
        String candidate = (sortField == null || sortField.isBlank()) ? defaultField : sortField.trim();
        validateProperty(candidate, allowedFields);
        Sort.Direction direction = "asc".equalsIgnoreCase(dir)
                ? Sort.Direction.ASC
                : Sort.Direction.DESC;
        return Sort.by(direction, candidate);
    }

    public static int capPageSize(int requestedSize, int maxPageSize) {
        if (requestedSize < 1) {
            return 1;
        }
        return Math.min(requestedSize, maxPageSize);
    }

    public static void validatePageNumber(int page) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
    }

    private static void validateProperty(String property, Set<String> allowedFields) {
        if (property == null || property.isBlank() || !allowedFields.contains(property)) {
            List<String> sortedAllowed = new ArrayList<>(allowedFields);
            sortedAllowed.sort(String::compareTo);
            throw new IllegalArgumentException(
                    "Invalid sort field '" + property + "'. Allowed fields: " + String.join(", ", sortedAllowed));
        }
    }
}
