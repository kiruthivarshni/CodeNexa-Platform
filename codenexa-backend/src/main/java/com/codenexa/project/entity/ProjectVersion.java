package com.codenexa.project.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;

/** One immutable snapshot of a project's source code. */
@Entity
@Table(name = "project_versions")
public class ProjectVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_id", nullable = false, updatable = false)
    private Long projectId;

    @Column(name = "version_number", nullable = false, updatable = false)
    private int versionNumber;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "file_count", nullable = false)
    private int fileCount;

    @Column(name = "total_size_bytes", nullable = false)
    private long totalSizeBytes;

    @Column(name = "storage_path", nullable = false, length = 500)
    private String storagePath;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected ProjectVersion() {
        // required by Hibernate
    }

    public ProjectVersion(Long projectId, int versionNumber, String note,
                          int fileCount, long totalSizeBytes, String storagePath) {
        this.projectId = projectId;
        this.versionNumber = versionNumber;
        this.note = note;
        this.fileCount = fileCount;
        this.totalSizeBytes = totalSizeBytes;
        this.storagePath = storagePath;
        this.createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Long getProjectId() { return projectId; }
    public int getVersionNumber() { return versionNumber; }
    public String getNote() { return note; }
    public int getFileCount() { return fileCount; }
    public long getTotalSizeBytes() { return totalSizeBytes; }
    public String getStoragePath() { return storagePath; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}