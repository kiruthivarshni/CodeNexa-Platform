package com.codenexa.analysis;

import com.codenexa.common.exception.ApiException;
import com.codenexa.project.entity.Project;
import com.codenexa.project.entity.ProjectVersion;
import com.codenexa.project.entity.SourceFile;
import com.codenexa.project.repository.ProjectRepository;
import com.codenexa.project.repository.ProjectVersionRepository;
import com.codenexa.project.repository.SourceFileRepository;
import com.codenexa.storage.StorageProperties;
import com.codenexa.user.entity.User;
import com.codenexa.user.repository.UserRepository;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AnalysisService {

    private static final Logger log = LoggerFactory.getLogger(AnalysisService.class);
    private static final String RUN_SELECT = "select r.*, v.version_number from analysis_runs r "
            + "join project_versions v on v.id = r.version_id ";

    private final UserRepository users;
    private final ProjectRepository projects;
    private final ProjectVersionRepository versions;
    private final SourceFileRepository sourceFiles;
    private final StorageProperties storage;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final Path workRoot;
    private final Path pmdHome;
    private final Path checkstyleJar;
    private final long timeoutSeconds;
    private final String node;
    private final Path eslintDir;
    private final Semaphore slots = new Semaphore(2);
    private final Set<Long> busyVersions = ConcurrentHashMap.newKeySet();

    public AnalysisService(UserRepository users, ProjectRepository projects, ProjectVersionRepository versions,
                           SourceFileRepository sourceFiles, StorageProperties storage, JdbcTemplate jdbc,
                           PlatformTransactionManager transactionManager,
                           @Value("${codenexa.analysis.work-dir:E:/CodeNexaStorage/_analysis-work}") String workDir,
                           @Value("${codenexa.analysis.pmd-home:D:/CodeNexaTools/pmd/pmd-bin-7.30.0}") String pmdHome,
                           @Value("${codenexa.analysis.checkstyle-jar:D:/CodeNexaTools/checkstyle/checkstyle-14.5.0-all.jar}")
                           String checkstyleJar,
                           @Value("${codenexa.analysis.timeout-seconds:180}") long timeoutSeconds,
                           @Value("${codenexa.analysis.node:node}") String node,
                           @Value("${codenexa.analysis.eslint-dir:D:/Projects/CodeNexa/analysis-config/eslint}")
                           String eslintDir) {
        this.node = node;
        this.eslintDir = Path.of(eslintDir).toAbsolutePath();
        this.users = users;
        this.projects = projects;
        this.versions = versions;
        this.sourceFiles = sourceFiles;
        this.storage = storage;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
        this.workRoot = Path.of(workDir).toAbsolutePath().normalize();
        this.pmdHome = Path.of(pmdHome);
        this.checkstyleJar = Path.of(checkstyleJar);
        this.timeoutSeconds = timeoutSeconds;
    }

    /** A run cannot survive a restart, so close any that were left open. */
    @EventListener(ApplicationReadyEvent.class)
    public void closeInterruptedRuns() {
        jdbc.update("update analysis_runs set status = 'FAILED', error_message = 'Interrupted by a server restart' "
                + "where status in ('QUEUED', 'RUNNING')");
    }

    // ---------------------------------------------------------------- run

    public Map<String, Object> analyze(String email, Long projectId, int versionNumber) {
        Project project = owned(email, projectId);
        ProjectVersion version = versions.findByProjectIdAndVersionNumber(project.getId(), versionNumber)
                .orElseThrow(() -> notFound("Version not found."));
        List<SourceFile> analyzable = sourceFiles.findByVersionIdOrderByRelativePathAsc(version.getId()).stream()
                .filter(f -> "JAVA".equals(f.getLanguage())
                        || "JAVASCRIPT".equals(f.getLanguage()) && !f.getRelativePath().endsWith(".min.js"))
                .toList();
        if (analyzable.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "This version has no Java or JavaScript files to analyze.");
        }
        if (!busyVersions.add(version.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "This version is already being analyzed.");
        }
        try {
            if (!slots.tryAcquire()) {
                throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "The analyzer is busy. Try again shortly.");
            }
            try {
                return execute(project, version, analyzable);
            } finally {
                slots.release();
            }
        } finally {
            busyVersions.remove(version.getId());
        }
    }

    private Map<String, Object> execute(Project project, ProjectVersion version, List<SourceFile> javaFiles) {
        long runId = insert("insert into analysis_runs (project_id, version_id, status, started_at) "
                + "values (?, ?, 'RUNNING', now(6))", project.getId(), version.getId());
        Path work = null;
        try {
            Files.createDirectories(workRoot);
            work = Files.createTempDirectory(workRoot, "run-" + runId + "-");
            Path src = Files.createDirectories(work.resolve("src"));
            Path out = Files.createDirectories(work.resolve("out"));
            copySnapshot(version, javaFiles, src);
            AnalysisEngine engine = new AnalysisEngine(new AnalysisEngine.Settings(pmdHome, checkstyleJar,
                    extract("pmd-ruleset.xml", work), extract("checkstyle.xml", work), timeoutSeconds,
                    node, eslintDir, extract("eslint-xml.mjs", work)));
            AnalysisEngine.Result result = engine.analyze(src, out);
            Map<String, Long> fileIds = javaFiles.stream()
                    .collect(Collectors.toMap(SourceFile::getRelativePath, SourceFile::getId));
            transaction.executeWithoutResult(tx -> save(runId, result, fileIds));
        } catch (Exception ex) {
            log.error("Analysis run {} failed", runId, ex);
            jdbc.update("update analysis_runs set status = 'FAILED', completed_at = now(6), "
                    + "error_message = 'The analysis could not be completed. See the server log.' where id = ?", runId);
        } finally {
            delete(work);
        }
        return jdbc.queryForMap(RUN_SELECT + "where r.id = ?", runId);
    }

    void requireRun(String email, long runId) {
        ownedRun(email, runId);
    }

    /** All files of the run's version. Callers must check ownership first. */
    Map<String, byte[]> snapshotFiles(long runId) throws IOException {
        long versionId = jdbc.queryForObject("select version_id from analysis_runs where id = ?", Long.class, runId);
        ProjectVersion version = versions.findById(versionId).orElseThrow(() -> notFound("Version not found."));
        Map<String, byte[]> files = new LinkedHashMap<>();
        for (SourceFile f : sourceFiles.findByVersionIdOrderByRelativePathAsc(versionId)) {
            files.put(f.getRelativePath(), Files.readAllBytes(inside(snapshot(version), f.getRelativePath())));
        }
        return files;
    }

    /** Static analysis of one candidate file in a throw-away folder. Nothing is executed. */
    AnalysisEngine.Result check(String path, String content) {
        if (!slots.tryAcquire()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "The analyzer is busy. Try again shortly.");
        }
        Path work = null;
        try {
            Files.createDirectories(workRoot);
            work = Files.createTempDirectory(workRoot, "check-");
            Path src = Files.createDirectories(work.resolve("src"));
            Path file = inside(src, path);
            Files.createDirectories(file.getParent());
            Files.writeString(file, content);
            return engine(work).analyze(src, Files.createDirectories(work.resolve("out")));
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Validation could not run.");
        } finally {
            delete(work);
            slots.release();
        }
    }

    private AnalysisEngine engine(Path work) throws IOException {
        return new AnalysisEngine(new AnalysisEngine.Settings(pmdHome, checkstyleJar,
                extract("pmd-ruleset.xml", work), extract("checkstyle.xml", work), timeoutSeconds,
                node, eslintDir, extract("eslint-xml.mjs", work)));
    }

    private void copySnapshot(ProjectVersion version, List<SourceFile> files, Path target) throws IOException {
        Path snapshot = snapshot(version);
        for (SourceFile file : files) {
            Path to = inside(target, file.getRelativePath());
            Files.createDirectories(to.getParent());
            Files.copy(inside(snapshot, file.getRelativePath()), to);
            if (!sha256(to).equalsIgnoreCase(file.getSha256())) {
                throw new IOException("Stored file changed since upload: " + file.getRelativePath());
            }
        }
    }

    private static String sha256(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private Path snapshot(ProjectVersion version) {
        return inside(storage.getRoot(), version.getStoragePath());
    }

    private static Path inside(Path base, String relative) {
        Path path = base.resolve(relative).normalize();
        if (!path.startsWith(base) || Files.isSymbolicLink(path)) {
            throw new IllegalStateException("Unsafe path: " + relative);
        }
        return path;
    }

    private static Path extract(String name, Path work) throws IOException {
        Path target = work.resolve(name);
        try (InputStream in = new ClassPathResource("analysis/" + name).getInputStream()) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return target;
    }

    private void delete(Path work) {
        if (work == null || !work.startsWith(workRoot)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(work)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ex) {
            log.warn("Could not delete {}", work, ex);
        }
    }

    private long insert(String sql, Object... args) {
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, keys);
        return keys.getKey().longValue();
    }

    private void save(long runId, AnalysisEngine.Result r, Map<String, Long> fileIds) {
        for (AnalysisEngine.ToolRun t : r.tools()) {
            jdbc.update("insert into analysis_tool_runs (run_id, tool, tool_version, status, exit_code, "
                            + "duration_ms, finding_count, error_message) values (?,?,?,?,?,?,?,?)",
                    runId, t.tool(), t.version(), t.status(), t.exitCode(), t.durationMs(), t.findings(),
                    t.error() == null ? null : t.error().substring(0, Math.min(2000, t.error().length())));
        }
        jdbc.batchUpdate("insert into analysis_issues (run_id, source_file_id, file_path, tool, rule_key, category, "
                        + "severity, message, start_line, end_line, start_column, code_snippet, remediation_minutes, "
                        + "fingerprint) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                r.issues().stream().map(i -> new Object[] {runId, fileIds.get(i.file()), i.file(), i.tool(),
                        i.rule(), i.category(), i.severity(), i.message(), i.startLine(), i.endLine(),
                        i.startColumn(), i.snippet(), i.minutes(), i.fingerprint()}).toList());
        jdbc.batchUpdate("insert into analysis_file_metrics (run_id, source_file_id, file_path, lines_of_code, "
                        + "issue_count, duplicated_lines, max_complexity, debt_minutes) values (?,?,?,?,?,?,?,?)",
                r.files().stream().map(f -> new Object[] {runId, fileIds.get(f.file()), f.file(), f.linesOfCode(),
                        f.issues(), f.duplicatedLines(), f.maxComplexity(), f.debtMinutes()}).toList());
        for (AnalysisEngine.Duplication d : r.duplications()) {
            long id = insert("insert into analysis_duplications (run_id, line_count, token_count, fragment) "
                    + "values (?,?,?,?)", runId, d.lines(), d.tokens(), d.fragment());
            for (AnalysisEngine.Occurrence o : d.occurrences()) {
                jdbc.update("insert into analysis_duplication_occurrences (duplication_id, source_file_id, "
                                + "file_path, start_line, end_line) values (?,?,?,?,?)",
                        id, fileIds.get(o.file()), o.file(), o.startLine(), o.endLine());
            }
        }
        long ok = r.tools().stream().filter(t -> "SUCCESS".equals(t.status())).count();
        boolean none = r.tools().stream().allMatch(t -> "FAILED".equals(t.status()));
        String status = none ? "FAILED" : ok == r.tools().size() ? "COMPLETED" : "COMPLETED_WITH_ERRORS";
        jdbc.update("update analysis_runs set status = ?, files_analyzed = ?, lines_of_code = ?, total_issues = ?, "
                        + "critical_count = ?, high_count = ?, medium_count = ?, low_count = ?, duplicated_lines = ?, "
                        + "duplication_percentage = ?, average_complexity = ?, max_complexity = ?, debt_minutes = ?, "
                        + "debt_ratio = ?, maintainability_rating = ?, quality_score = ?, completed_at = now(6) where id = ?",
                status, r.files().size(), r.linesOfCode(), r.issues().size(), count(r, "CRITICAL"), count(r, "HIGH"),
                count(r, "MEDIUM"), count(r, "LOW"), r.duplicatedLines(), r.duplicationPercentage(),
                r.averageComplexity(), r.maxComplexity(), r.debtMinutes(), r.debtRatio(), r.rating(),
                r.qualityScore(), runId);
    }

    private static long count(AnalysisEngine.Result result, String severity) {
        return result.issues().stream().filter(i -> i.severity().equals(severity)).count();
    }

    // ---------------------------------------------------------------- read

    public List<Map<String, Object>> history(String email, Long projectId) {
        owned(email, projectId);
        return jdbc.queryForList(RUN_SELECT + "where r.project_id = ? order by r.id desc", projectId);
    }

    public Map<String, Object> run(String email, long runId) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("run", ownedRun(email, runId));
        result.put("tools", jdbc.queryForList("select * from analysis_tool_runs where run_id = ?", runId));
        result.put("issues", issues(runId));
        result.put("files", jdbc.queryForList(
                "select * from analysis_file_metrics where run_id = ? order by debt_minutes desc", runId));
        return result;
    }

    public Map<String, Object> source(String email, long runId, String path) {
        Map<String, Object> run = ownedRun(email, runId);
        ProjectVersion version = versions.findById(((Number) run.get("version_id")).longValue())
                .orElseThrow(() -> notFound("Version not found."));
        // Only a path recorded for this version can be read
        SourceFile file = sourceFiles.findByVersionIdOrderByRelativePathAsc(version.getId()).stream()
                .filter(f -> f.getRelativePath().equals(path)).findFirst()
                .orElseThrow(() -> notFound("File not found."));
        try {
            byte[] bytes = Files.readAllBytes(inside(snapshot(version), file.getRelativePath()));
            return Map.of("path", path, "content", new String(bytes, StandardCharsets.UTF_8));
        } catch (IOException ex) {
            throw notFound("The stored file could not be read.");
        }
    }

    public Map<String, Object> compare(String email, long baseId, long targetId) {
        Map<String, Object> base = ownedRun(email, baseId);
        Map<String, Object> target = ownedRun(email, targetId);
        if (!base.get("project_id").equals(target.get("project_id"))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Both analyses must belong to the same project.");
        }
        if ("FAILED".equals(base.get("status")) || "FAILED".equals(target.get("status"))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "A failed analysis cannot be compared.");
        }
        // A tool that did not finish in both runs would make its issues look new or resolved
        Set<String> tools = successfulTools(baseId);
        tools.retainAll(successfulTools(targetId));

        Map<String, List<Map<String, Object>>> old = new HashMap<>();
        for (Map<String, Object> issue : issues(baseId)) {
            if (tools.contains((String) issue.get("tool"))) {
                old.computeIfAbsent((String) issue.get("fingerprint"), k -> new ArrayList<>()).add(issue);
            }
        }
        List<Map<String, Object>> added = new ArrayList<>();
        List<Map<String, Object>> remaining = new ArrayList<>();
        for (Map<String, Object> issue : issues(targetId)) {
            if (!tools.contains((String) issue.get("tool"))) {
                continue;
            }
            List<Map<String, Object>> matches = old.get((String) issue.get("fingerprint"));
            if (matches == null || matches.isEmpty()) {
                added.add(issue);
            } else {
                matches.remove(matches.size() - 1);
                remaining.add(issue);
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("base", base);
        result.put("target", target);
        result.put("tools", tools);
        result.put("added", added);
        result.put("resolved", old.values().stream().flatMap(List::stream).toList());
        result.put("remaining", remaining);
        return result;
    }

    private Set<String> successfulTools(long runId) {
        return new java.util.HashSet<>(jdbc.queryForList(
                "select tool from analysis_tool_runs where run_id = ? and status = 'SUCCESS'", String.class, runId));
    }

    private List<Map<String, Object>> issues(long runId) {
        return jdbc.queryForList("select * from analysis_issues where run_id = ? "
                + "order by field(severity, 'CRITICAL', 'HIGH', 'MEDIUM', 'LOW'), file_path, start_line", runId);
    }

    // ---------------------------------------------------------------- ownership

    private Long userId(String email) {
        return users.findByEmail(email).map(User::getId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "User not found."));
    }

    private Project owned(String email, Long projectId) {
        return projects.findByIdAndUserId(projectId, userId(email))
                .orElseThrow(() -> notFound("Project not found."));
    }

    private Map<String, Object> ownedRun(String email, long runId) {
        List<Map<String, Object>> rows = jdbc.queryForList(RUN_SELECT
                + "join projects p on p.id = r.project_id where r.id = ? and p.user_id = ?", runId, userId(email));
        if (rows.isEmpty()) {
            throw notFound("Analysis not found.");
        }
        return rows.get(0);
    }

    private static ApiException notFound(String message) {
        return new ApiException(HttpStatus.NOT_FOUND, message);
    }
}
