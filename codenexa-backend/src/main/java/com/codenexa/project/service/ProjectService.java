package com.codenexa.project.service;

import com.codenexa.common.exception.ApiException;
import com.codenexa.project.dto.ProjectDetailResponse;
import com.codenexa.project.dto.ProjectSummaryResponse;
import com.codenexa.project.dto.UpdateProjectRequest;
import com.codenexa.project.dto.UploadResponse;
import com.codenexa.project.dto.VersionDetailResponse;
import com.codenexa.project.entity.Project;
import com.codenexa.project.entity.ProjectVersion;
import com.codenexa.project.entity.SourceFile;
import com.codenexa.project.repository.ProjectRepository;
import com.codenexa.project.repository.ProjectVersionRepository;
import com.codenexa.project.repository.SourceFileRepository;
import com.codenexa.storage.StorageService;
import com.codenexa.user.entity.User;
import com.codenexa.user.repository.UserRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

@Service
public class ProjectService {

    private static final Logger log = LoggerFactory.getLogger(ProjectService.class);

    private final UserRepository userRepository;
    private final ProjectRepository projectRepository;
    private final ProjectVersionRepository versionRepository;
    private final SourceFileRepository sourceFileRepository;
    private final UploadProcessor uploadProcessor;
    private final StorageService storage;

    public ProjectService(UserRepository userRepository, ProjectRepository projectRepository,
                          ProjectVersionRepository versionRepository, SourceFileRepository sourceFileRepository,
                          UploadProcessor uploadProcessor, StorageService storage) {
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.versionRepository = versionRepository;
        this.sourceFileRepository = sourceFileRepository;
        this.uploadProcessor = uploadProcessor;
        this.storage = storage;
    }

    // ---------------------------------------------------------------- create

    @Transactional
    public UploadResponse createProject(String email, String name, String description,
                                        List<MultipartFile> files, String paths) {
        Long userId = currentUserId(email);
        String cleanName = validateName(name);
        String cleanDescription = validateDescription(description);
        if (projectRepository.existsByUserIdAndName(userId, cleanName)) {
            throw duplicateName();
        }

        UploadProcessor.ProcessedUpload upload = uploadProcessor.process(files, paths);
        try {
            Project project;
            try {
                project = projectRepository.saveAndFlush(new Project(userId, cleanName, cleanDescription));
            } catch (DataIntegrityViolationException ex) {
                throw duplicateName();   // two requests with the same name at the same moment
            }
            ProjectVersion version = saveVersion(project, 1, "Initial upload", upload, userId);
            return toUploadResponse(project.getId(), version, upload);
        } finally {
            storage.deleteQuietly(upload.stagingDir());
        }
    }

    // ---------------------------------------------------------------- new version

    @Transactional
    public UploadResponse uploadVersion(String email, Long projectId, String note,
                                        List<MultipartFile> files, String paths) {
        Long userId = currentUserId(email);
        Project project = projectRepository.findByIdAndUserIdForUpdate(projectId, userId)
                .orElseThrow(ProjectService::projectNotFound);
        String cleanNote = validateNote(note);

        UploadProcessor.ProcessedUpload upload = uploadProcessor.process(files, paths);
        try {
            int nextNumber = versionRepository.findMaxVersionNumber(projectId) + 1;
            ProjectVersion version = saveVersion(project, nextNumber, cleanNote, upload, userId);
            project.touch();
            projectRepository.save(project);
            return toUploadResponse(project.getId(), version, upload);
        } finally {
            storage.deleteQuietly(upload.stagingDir());
        }
    }

    // ---------------------------------------------------------------- read

    @Transactional(readOnly = true)
    public List<ProjectSummaryResponse> listProjects(String email) {
        Long userId = currentUserId(email);
        List<Project> projects = projectRepository.findByUserIdOrderByUpdatedAtDesc(userId);
        if (projects.isEmpty()) {
            return List.of();
        }
        List<Long> ids = projects.stream().map(Project::getId).toList();
        Map<Long, List<ProjectVersion>> versionsByProject = versionRepository.findByProjectIdIn(ids).stream()
                .collect(Collectors.groupingBy(ProjectVersion::getProjectId));

        return projects.stream().map(project -> {
            List<ProjectVersion> versions = versionsByProject.getOrDefault(project.getId(), List.of());
            ProjectVersion latest = versions.stream()
                    .max(Comparator.comparingInt(ProjectVersion::getVersionNumber)).orElse(null);
            return new ProjectSummaryResponse(project.getId(), project.getName(), project.getDescription(),
                    versions.size(),
                    latest == null ? 0 : latest.getVersionNumber(),
                    latest == null ? 0 : latest.getFileCount(),
                    latest == null ? 0L : latest.getTotalSizeBytes(),
                    project.getCreatedAt(), project.getUpdatedAt());
        }).toList();
    }

    @Transactional(readOnly = true)
    public ProjectDetailResponse getProject(String email, Long projectId) {
        Project project = findOwnedProject(email, projectId);
        return toDetail(project);
    }

    @Transactional(readOnly = true)
    public VersionDetailResponse getVersion(String email, Long projectId, int versionNumber) {
        Project project = findOwnedProject(email, projectId);
        ProjectVersion version = versionRepository.findByProjectIdAndVersionNumber(project.getId(), versionNumber)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Version not found."));
        List<SourceFile> files = sourceFileRepository.findByVersionIdOrderByRelativePathAsc(version.getId());
        return VersionDetailResponse.of(version, files);
    }

    // ---------------------------------------------------------------- update and delete

    @Transactional
    public ProjectDetailResponse updateProject(String email, Long projectId, UpdateProjectRequest request) {
        Long userId = currentUserId(email);
        Project project = projectRepository.findByIdAndUserId(projectId, userId)
                .orElseThrow(ProjectService::projectNotFound);
        String name = validateName(request.name());
        String description = validateDescription(request.description());
        if (projectRepository.existsByUserIdAndNameAndIdNot(userId, name, projectId)) {
            throw duplicateName();
        }
        project.update(name, description);
        try {
            projectRepository.saveAndFlush(project);
        } catch (DataIntegrityViolationException ex) {
            throw duplicateName();
        }
        return toDetail(project);
    }

    /** Deliberately not @Transactional: the database delete commits first, then the files are removed. */
    public void deleteProject(String email, Long projectId) {
        Long userId = currentUserId(email);
        Project project = projectRepository.findByIdAndUserId(projectId, userId)
                .orElseThrow(ProjectService::projectNotFound);
        projectRepository.delete(project);   // versions and file records go with it (ON DELETE CASCADE)
        storage.deleteProjectFolder(userId, projectId);
    }

    // ---------------------------------------------------------------- helpers

    private ProjectVersion saveVersion(Project project, int number, String note,
                                       UploadProcessor.ProcessedUpload upload, Long userId) {
        String relativePath = storage.relativeVersionPath(userId, project.getId(), number);

        ProjectVersion version = versionRepository.save(new ProjectVersion(
                project.getId(), number, note, upload.files().size(), upload.totalBytes(), relativePath));

        List<SourceFile> rows = upload.files().stream()
                .map(file -> new SourceFile(version.getId(), file.relativePath(), file.fileName(),
                        file.sizeBytes(), file.language(), file.sha256()))
                .toList();
        sourceFileRepository.saveAll(rows);

        // Files move into place last. If the database transaction then fails, remove them again.
        storage.commitVersion(upload.stagingDir(), relativePath);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    log.warn("Transaction rolled back; removing stored version folder {}", relativePath);
                    storage.deleteVersionFolder(relativePath);
                }
            }
        });
        return version;
    }

    private UploadResponse toUploadResponse(Long projectId, ProjectVersion version,
                                            UploadProcessor.ProcessedUpload upload) {
        return new UploadResponse(projectId, version.getVersionNumber(), version.getFileCount(),
                version.getTotalSizeBytes(), upload.skippedCount());
    }

    private ProjectDetailResponse toDetail(Project project) {
        return ProjectDetailResponse.of(project,
                versionRepository.findByProjectIdOrderByVersionNumberDesc(project.getId()));
    }

    private Project findOwnedProject(String email, Long projectId) {
        return projectRepository.findByIdAndUserId(projectId, currentUserId(email))
                .orElseThrow(ProjectService::projectNotFound);
    }

    private Long currentUserId(String email) {
        return userRepository.findByEmail(email)
                .map(User::getId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "User not found."));
    }

    private String validateName(String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Project name is required.");
        }
        if (clean.length() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Project name must be at most 100 characters.");
        }
        return clean;
    }

    private String validateDescription(String description) {
        String clean = description == null ? "" : description.trim();
        if (clean.length() > 1000) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Description must be at most 1000 characters.");
        }
        return clean.isEmpty() ? null : clean;
    }

    private String validateNote(String note) {
        String clean = note == null ? "" : note.trim();
        if (clean.length() > 500) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Note must be at most 500 characters.");
        }
        return clean.isEmpty() ? null : clean;
    }

    private static ApiException projectNotFound() {
        // The same answer for "does not exist" and "belongs to someone else"
        return new ApiException(HttpStatus.NOT_FOUND, "Project not found.");
    }

    private static ApiException duplicateName() {
        return new ApiException(HttpStatus.CONFLICT, "You already have a project with this name.");
    }
}