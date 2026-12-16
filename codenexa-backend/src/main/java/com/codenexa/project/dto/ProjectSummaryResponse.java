package com.codenexa.project.dto;

import java.time.LocalDateTime;

public record ProjectSummaryResponse(Long id, String name, String description, int versionCount,
                                     int latestVersion, int latestFileCount, long latestSizeBytes,
                                     LocalDateTime createdAt, LocalDateTime updatedAt) {}