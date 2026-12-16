package com.codenexa.project.dto;

import com.codenexa.project.entity.Project;
import com.codenexa.project.entity.ProjectVersion;
import java.time.LocalDateTime;
import java.util.List;

public record ProjectDetailResponse(Long id, String name, String description, LocalDateTime createdAt,
                                    LocalDateTime updatedAt, List<VersionResponse> versions) {

    /** versions must be newest first. */
    public static ProjectDetailResponse of(Project project, List<ProjectVersion> versions) {
        return new ProjectDetailResponse(project.getId(), project.getName(), project.getDescription(),
                project.getCreatedAt(), project.getUpdatedAt(),
                versions.stream().map(VersionResponse::from).toList());
    }
}