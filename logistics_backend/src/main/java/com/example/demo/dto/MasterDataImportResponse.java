package com.example.demo.dto;

import java.util.List;

public record MasterDataImportResponse(
        String entityType,
        int processedCount,
        int createdCount,
        int updatedCount,
        List<String> keys
) {
}
