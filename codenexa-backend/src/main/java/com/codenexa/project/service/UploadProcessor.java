package com.codenexa.project.service;

import com.codenexa.common.exception.ApiException;
import com.codenexa.storage.StorageService;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/**
 * Validates an upload (a .zip, loose files, or a folder), and unpacks the accepted files into a
 * temporary staging folder. Files are only streamed to disk and hashed, never run.
 */
@Component
public class UploadProcessor {

    private static final Logger log = LoggerFactory.getLogger(UploadProcessor.class);

    private static final Set<String> IGNORED_FOLDERS =
            Set.of(".git", "target", "node_modules", ".idea", ".vscode", "__macosx");

    private static final Map<String, String> LANGUAGES = Map.ofEntries(
            Map.entry("java", "JAVA"), Map.entry("kt", "KOTLIN"), Map.entry("xml", "XML"),
            Map.entry("properties", "PROPERTIES"), Map.entry("yml", "YAML"), Map.entry("yaml", "YAML"),
            Map.entry("json", "JSON"), Map.entry("sql", "SQL"), Map.entry("md", "MARKDOWN"),
            Map.entry("txt", "TEXT"), Map.entry("gradle", "GRADLE"), Map.entry("html", "HTML"),
            Map.entry("css", "CSS"), Map.entry("js", "JAVASCRIPT"), Map.entry("ts", "TYPESCRIPT"),
            Map.entry("py", "PYTHON"));

    private static final Set<String> WINDOWS_RESERVED = Set.of(
            "con", "prn", "aux", "nul",
            "com1", "com2", "com3", "com4", "com5", "com6", "com7", "com8", "com9",
            "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8", "lpt9");

    private static final int MAX_ZIP_ENTRIES = 20_000;
    private static final int MAX_PATH_LENGTH = 400;

    public record ProcessedFile(String relativePath, String fileName, long sizeBytes,
                                String language, String sha256) {}

    public record ProcessedUpload(Path stagingDir, List<ProcessedFile> files,
                                  long totalBytes, int skippedCount) {}

    private static final class Collector {
        final Path stagingDir;
        final List<ProcessedFile> files = new ArrayList<>();
        final Set<String> seenPaths = new HashSet<>();
        long totalBytes;
        int skipped;
        int zipEntries;

        Collector(Path stagingDir) {
            this.stagingDir = stagingDir;
        }
    }

    private final StorageService storage;
    private final long maxFileBytes;
    private final long maxUploadBytes;
    private final long maxExpandedBytes;
    private final int maxFiles;

    public UploadProcessor(StorageService storage,
                           @Value("${codenexa.upload.max-file-bytes}") long maxFileBytes,
                           @Value("${codenexa.upload.max-upload-bytes}") long maxUploadBytes,
                           @Value("${codenexa.upload.max-expanded-bytes}") long maxExpandedBytes,
                           @Value("${codenexa.upload.max-files}") int maxFiles) {
        this.storage = storage;
        this.maxFileBytes = maxFileBytes;
        this.maxUploadBytes = maxUploadBytes;
        this.maxExpandedBytes = maxExpandedBytes;
        this.maxFiles = maxFiles;
    }

    public ProcessedUpload process(List<MultipartFile> uploads, String pathsField) {
        if (uploads == null || uploads.isEmpty()) {
            throw bad("Select a .zip file, source files or a folder to upload.");
        }
        if (uploads.size() > maxFiles) {
            throw bad("Too many files in one upload (limit " + maxFiles + "). Upload a .zip instead.");
        }
        long rawTotal = uploads.stream().mapToLong(MultipartFile::getSize).sum();
        if (rawTotal > maxUploadBytes) {
            throw bad("The upload is larger than the " + (maxUploadBytes / (1024 * 1024)) + " MB limit.");
        }
        List<String> paths = resolvePaths(uploads, pathsField);

        Path staging = storage.createStagingDir();
        Collector collector = new Collector(staging);
        try {
            for (int i = 0; i < uploads.size(); i++) {
                handle(uploads.get(i), paths.get(i), collector);
            }
            if (collector.files.isEmpty()) {
                throw bad("No supported source files were found. Allowed types: "
                        + String.join(", ", new TreeSet<>(LANGUAGES.keySet())) + ".");
            }
            return new ProcessedUpload(staging, List.copyOf(collector.files),
                    collector.totalBytes, collector.skipped);
        } catch (RuntimeException ex) {
            storage.deleteQuietly(staging);
            throw ex;
        }
    }

    private List<String> resolvePaths(List<MultipartFile> uploads, String pathsField) {
        if (pathsField == null || pathsField.isBlank()) {
            return uploads.stream()
                    .map(file -> file.getOriginalFilename() == null ? "file" : file.getOriginalFilename())
                    .toList();
        }
        List<String> paths = Arrays.stream(pathsField.split("\n", -1))
                .map(path -> path.endsWith("\r") ? path.substring(0, path.length() - 1) : path)
                .toList();
        if (paths.size() != uploads.size()) {
            throw bad("The file list does not match the uploaded files.");
        }
        return paths;
    }

    private void handle(MultipartFile file, String rawPath, Collector collector) {
        try (InputStream in = file.getInputStream()) {
            if (rawPath.toLowerCase(Locale.ROOT).endsWith(".zip")) {
                readZip(in, collector);
            } else {
                addEntry(rawPath, in, collector);
            }
        } catch (ZipException | IllegalArgumentException ex) {
            throw bad("The zip file is corrupted or contains unreadable file names.");
        } catch (FileAlreadyExistsException ex) {
            throw bad("The upload contains conflicting file and folder names.");
        } catch (IOException ex) {
            log.error("Upload processing failed", ex);
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "The upload could not be processed.");
        }
    }

    private void readZip(InputStream raw, Collector collector) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(raw, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++collector.zipEntries > MAX_ZIP_ENTRIES) {
                    throw bad("The zip file contains too many entries.");
                }
                if (entry.isDirectory()) {
                    continue;
                }
                addEntry(entry.getName(), zip, collector);
            }
        }
    }

    private void addEntry(String rawPath, InputStream in, Collector collector) throws IOException {
        String path = normalize(rawPath);
        String[] segments = path.split("/");
        String fileName = segments[segments.length - 1];

        for (int i = 0; i < segments.length - 1; i++) {
            if (IGNORED_FOLDERS.contains(segments[i].toLowerCase(Locale.ROOT))) {
                collector.skipped++;
                return;
            }
        }
        String language = LANGUAGES.get(extensionOf(fileName));
        if (language == null || !hasSafeNames(path, segments)) {
            collector.skipped++;
            return;
        }
        if (!collector.seenPaths.add(path.toLowerCase(Locale.ROOT))) {
            collector.skipped++;   // duplicate path (names are compared ignoring case, as on Windows)
            return;
        }
        if (collector.files.size() >= maxFiles) {
            throw bad("Too many files (limit " + maxFiles + ").");
        }

        Path target = collector.stagingDir.resolve(path).normalize();
        if (!target.startsWith(collector.stagingDir)) {
            throw unsafePath(rawPath);
        }
        Files.createDirectories(target.getParent());

        MessageDigest digest = newDigest();
        long size = 0;
        boolean tooLarge = false;
        try (OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                size += read;
                if (size > maxFileBytes) {
                    tooLarge = true;
                    break;
                }
                if (collector.totalBytes + size > maxExpandedBytes) {
                    throw bad("The upload is too large once unpacked (limit "
                            + (maxExpandedBytes / (1024 * 1024)) + " MB).");
                }
                out.write(buffer, 0, read);
                digest.update(buffer, 0, read);
            }
        }
        if (tooLarge) {
            Files.deleteIfExists(target);
            collector.skipped++;
            return;
        }
        collector.totalBytes += size;
        collector.files.add(new ProcessedFile(path, fileName, size, language,
                java.util.HexFormat.of().formatHex(digest.digest())));
    }

    /**
     * Cleans a path from an upload. Anything that tries to escape the project folder
     * (.., absolute paths, drive letters) rejects the whole upload.
     */
    private String normalize(String rawPath) {
        if (rawPath == null) {
            throw unsafePath("(none)");
        }
        String path = rawPath.replace('\\', '/');
        if (path.startsWith("/") || path.contains(":")) {
            throw unsafePath(rawPath);
        }
        for (char ch : path.toCharArray()) {
            if (ch < 0x20 || ch == 0x7f) {
                throw unsafePath(rawPath);
            }
        }
        List<String> clean = new ArrayList<>();
        for (String segment : path.split("/")) {
            if (segment.equals("..")) {
                throw unsafePath(rawPath);
            }
            if (!segment.isEmpty() && !segment.equals(".")) {
                clean.add(segment);
            }
        }
        if (clean.isEmpty()) {
            throw unsafePath(rawPath);
        }
        return String.join("/", clean);
    }

    /** File names that Windows cannot store safely are skipped rather than rejected. */
    private boolean hasSafeNames(String path, String[] segments) {
        if (path.length() > MAX_PATH_LENGTH) {
            return false;
        }
        for (String segment : segments) {
            if (segment.length() > 255 || segment.endsWith(".") || segment.endsWith(" ")
                    || segment.matches(".*[<>\"|?*].*")) {
                return false;
            }
            int dot = segment.indexOf('.');
            String stem = (dot < 0 ? segment : segment.substring(0, dot)).toLowerCase(Locale.ROOT);
            if (WINDOWS_RESERVED.contains(stem)) {
                return false;
            }
        }
        return true;
    }

    private String extensionOf(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    }

    private MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private ApiException unsafePath(String rawPath) {
        log.warn("Rejected upload with unsafe path: {}", rawPath);
        return bad("The upload contains an unsafe file path and was rejected.");
    }

    private static ApiException bad(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }
}