package com.codenexa.storage;

import com.codenexa.common.exception.ApiException;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class LocalStorageService implements StorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalStorageService.class);

    private final Path root;
    private final Path stagingRoot;
    private final Path usersRoot;

    public LocalStorageService(StorageProperties properties) {
        this.root = properties.getRoot();
        this.stagingRoot = root.resolve("_staging");
        this.usersRoot = root.resolve("users");
    }

    @Override
    public Path createStagingDir() {
        try {
            Files.createDirectories(stagingRoot);
            return Files.createTempDirectory(stagingRoot, "upload-");
        } catch (IOException ex) {
            log.error("Cannot create staging folder under {}", stagingRoot, ex);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not prepare storage for the upload.");
        }
    }

    @Override
    public String relativeVersionPath(long userId, long projectId, int versionNumber) {
        return "users/" + userId + "/projects/" + projectId + "/v" + versionNumber;
    }

    @Override
    public void commitVersion(Path stagingDir, String relativePath) {
        Path target = root.resolve(relativePath).normalize();
        if (!target.startsWith(usersRoot)) {
            throw new IllegalStateException("Version path escapes the storage root: " + relativePath);
        }
        if (Files.exists(target)) {
            // versions are immutable: never write into an existing version folder
            throw new ApiException(HttpStatus.CONFLICT, "This version already exists. Please try again.");
        }
        try {
            Files.createDirectories(target.getParent());
            Files.move(stagingDir, target);
        } catch (IOException ex) {
            log.error("Cannot move {} to {}", stagingDir, target, ex);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Could not save the uploaded files.");
        }
    }

    @Override
    public void deleteQuietly(Path stagingDir) {
        Path path = stagingDir.toAbsolutePath().normalize();
        if (!path.startsWith(stagingRoot)) {
            log.warn("Refusing to delete a folder outside the staging area: {}", path);
            return;
        }
        deleteTree(path);
    }

    @Override
    public void deleteVersionFolder(String relativePath) {
        Path path = root.resolve(relativePath).normalize();
        if (!path.startsWith(usersRoot)) {
            log.warn("Refusing to delete a folder outside the storage area: {}", path);
            return;
        }
        deleteTree(path);
    }

    @Override
    public void deleteProjectFolder(long userId, long projectId) {
        deleteTree(root.resolve("users/" + userId + "/projects/" + projectId).normalize());
    }

    private void deleteTree(Path directory) {
        try {
            if (!Files.exists(directory)) {
                return;
            }
            Files.walkFileTree(directory, new SimpleFileVisitor<Path>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.delete(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    Files.delete(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException ex) {
            log.warn("Could not fully delete {}", directory, ex);
        }
    }
}