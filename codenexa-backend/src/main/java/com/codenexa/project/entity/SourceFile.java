package com.codenexa.project.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

@Entity
@Table(name = "source_files")
public class SourceFile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "version_id", nullable = false, updatable = false)
    private Long versionId;

    @Column(name = "relative_path", nullable = false, length = 500)
    private String relativePath;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "language", nullable = false, length = 30)
    private String language;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected SourceFile() {
        // required by Hibernate
    }

    public SourceFile(Long versionId, String relativePath, String fileName,
                      long sizeBytes, String language, String sha256) {
        this.versionId = versionId;
        this.relativePath = relativePath;
        this.fileName = fileName;
        this.sizeBytes = sizeBytes;
        this.language = language;
        this.sha256 = sha256;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Long getVersionId() { return versionId; }
    public String getRelativePath() { return relativePath; }
    public String getFileName() { return fileName; }
    public long getSizeBytes() { return sizeBytes; }
    public String getLanguage() { return language; }
    public String getSha256() { return sha256; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}