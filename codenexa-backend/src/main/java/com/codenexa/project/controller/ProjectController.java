package com.codenexa.project.controller;

import com.codenexa.project.dto.ProjectDetailResponse;
import com.codenexa.project.dto.ProjectSummaryResponse;
import com.codenexa.project.dto.UpdateProjectRequest;
import com.codenexa.project.dto.UploadResponse;
import com.codenexa.project.dto.VersionDetailResponse;
import com.codenexa.project.service.ProjectService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/projects")
public class ProjectController {

    private final ProjectService projectService;

    public ProjectController(ProjectService projectService) {
        this.projectService = projectService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadResponse> create(
            Authentication authentication,
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "description", required = false) String description,
            @RequestParam(value = "paths", required = false) String paths,
            @RequestParam(value = "files", required = false) List<MultipartFile> files) {
        UploadResponse response = projectService.createProject(
                authentication.getName(), name, description, files, paths);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping
    public List<ProjectSummaryResponse> list(Authentication authentication) {
        return projectService.listProjects(authentication.getName());
    }

    @GetMapping("/{id}")
    public ProjectDetailResponse get(Authentication authentication, @PathVariable("id") Long id) {
        return projectService.getProject(authentication.getName(), id);
    }

    @PutMapping("/{id}")
    public ProjectDetailResponse update(Authentication authentication, @PathVariable("id") Long id,
                                        @Valid @RequestBody UpdateProjectRequest request) {
        return projectService.updateProject(authentication.getName(), id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(Authentication authentication, @PathVariable("id") Long id) {
        projectService.deleteProject(authentication.getName(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/{id}/versions", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadResponse> uploadVersion(
            Authentication authentication,
            @PathVariable("id") Long id,
            @RequestParam(value = "note", required = false) String note,
            @RequestParam(value = "paths", required = false) String paths,
            @RequestParam(value = "files", required = false) List<MultipartFile> files) {
        UploadResponse response = projectService.uploadVersion(authentication.getName(), id, note, files, paths);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}/versions/{number}")
    public VersionDetailResponse getVersion(Authentication authentication, @PathVariable("id") Long id,
                                            @PathVariable("number") int number) {
        return projectService.getVersion(authentication.getName(), id, number);
    }
}