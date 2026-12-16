package com.codenexa.project.dto;

import com.codenexa.project.entity.ProjectVersion;
import com.codenexa.project.entity.SourceFile;
import java.time.LocalDateTime;
import java.util.List;

public record VersionDetailResponse(Long id, int versionNumber, String note, int fileCount,
                                    long totalSizeBytes, LocalDateTime createdAt,
                                    List<SourceFileResponse> files) {

    public static VersionDetailResponse of(ProjectVersion version, List<SourceFile> files) {
        return new VersionDetailResponse(version.getId(), version.getVersionNumber(), version.getNote(),
                version.getFileCount(), version.getTotalSizeBytes(), version.getCreatedAt(),
                files.stream().map(SourceFileResponse::from).toList());
    }
}