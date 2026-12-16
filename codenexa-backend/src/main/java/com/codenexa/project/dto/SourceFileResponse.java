package com.codenexa.project.dto;

import com.codenexa.project.entity.SourceFile;

public record SourceFileResponse(Long id, String relativePath, String fileName, long sizeBytes, String language) {

    public static SourceFileResponse from(SourceFile file) {
        return new SourceFileResponse(file.getId(), file.getRelativePath(), file.getFileName(),
                file.getSizeBytes(), file.getLanguage());
    }
}