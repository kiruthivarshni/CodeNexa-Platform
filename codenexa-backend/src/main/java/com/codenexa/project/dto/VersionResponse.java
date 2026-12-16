package com.codenexa.project.dto;

import com.codenexa.project.entity.ProjectVersion;
import java.time.LocalDateTime;

public record VersionResponse(Long id, int versionNumber, String note, int fileCount,
                              long totalSizeBytes, LocalDateTime createdAt) {

    public static VersionResponse from(ProjectVersion version) {
        return new VersionResponse(version.getId(), version.getVersionNumber(), version.getNote(),
                version.getFileCount(), version.getTotalSizeBytes(), version.getCreatedAt());
    }
}
