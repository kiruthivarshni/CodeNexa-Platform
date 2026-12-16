package com.codenexa.project.dto;

public record UploadResponse(Long projectId, int versionNumber, int fileCount,
                             long totalSizeBytes, int skippedCount) {}