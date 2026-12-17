package com.codenexa.analysis;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/** Runs the trusted analyzers on a private copy of the sources. Uploaded code is only read, never executed. */
public class AnalysisEngine {

    private static final long MAX_REPORT_BYTES = 20L * 1024 * 1024;
    private static final int COMPLEXITY_LIMIT = 10;
    private static final Pattern COMPLEXITY = Pattern.compile("complexity of (\\d+)");

    public record Settings(Path pmdHome, Path checkstyleJar, Path pmdRuleset, Path checkstyleConfig,
                           long timeoutSeconds, String node, Path eslintDir, Path eslintFormatter) {

        /** Java analysis only. */
        public Settings(Path pmdHome, Path checkstyleJar, Path pmdRuleset, Path checkstyleConfig,
                        long timeoutSeconds) {
            this(pmdHome, checkstyleJar, pmdRuleset, checkstyleConfig, timeoutSeconds, null, null, null);
        }
    }

    public record Issue(String file, String tool, String rule, String category, String severity, String message,
                        int startLine, int endLine, Integer startColumn, String snippet, int minutes,
                        String fingerprint) { }

    public record Occurrence(String file, int startLine, int endLine) { }

    public record Duplication(int lines, int tokens, String fragment, List<Occurrence> occurrences) { }

    public record ToolRun(String tool, String version, String status, Integer exitCode, long durationMs,
                          int findings, String error) { }

    public record FileMetric(String file, int linesOfCode, int issues, int duplicatedLines,
                             Integer maxComplexity, int debtMinutes) { }

    public record Result(List<ToolRun> tools, List<Issue> issues, List<Duplication> duplications,
                         List<FileMetric> files, int linesOfCode, int duplicatedLines,
                         Double duplicationPercentage, Double averageComplexity, Integer maxComplexity,
                         Integer debtMinutes, Double debtRatio, String rating, Double qualityScore) { }

    private final Settings settings;

    public AnalysisEngine(Settings settings) {
        this.settings = settings;
    }

    /** @param sources folder holding only the .java and .js files to analyze; @param out folder for reports */
    public Result analyze(Path sources, Path out) throws IOException {
        Path src = sources.toRealPath();
        Map<String, List<String>> code = new HashMap<>();
        try (Stream<Path> walk = Files.walk(src)) {
            for (Path file : walk.filter(Files::isRegularFile).toList()) {
                // ISO-8859-1 never fails on odd bytes; re-decode each line as UTF-8
                List<String> lines = Files.readAllLines(file, StandardCharsets.ISO_8859_1).stream()
                        .map(l -> new String(l.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8))
                        .toList();
                code.put(relative(src, file.toString()), lines);
            }
        }
        List<ToolRun> tools = new ArrayList<>();
        List<Issue> issues = new ArrayList<>();
        List<Duplication> duplications = new ArrayList<>();
        Map<String, List<Integer>> complexity = new HashMap<>();
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        String pmdClasspath = settings.pmdHome().resolve("lib") + File.separator + "*";

        if (code.keySet().stream().anyMatch(f -> f.endsWith(".java"))) {
            Path pmdReport = out.resolve("pmd.xml");
            tools.add(run("PMD", "7.30.0", List.of(java, "-Xmx1g", "-cp", pmdClasspath, "net.sourceforge.pmd.cli.PmdCli",
                            "check", "-d", src.toString(), "-R", settings.pmdRuleset().toString(), "-f", "xml",
                            "-r", pmdReport.toString(), "--no-cache", "--no-progress"), out, out, pmdReport,
                    Set.of(0, 4, 5), root -> parsePmd(root, src, code, issues, complexity)));

            tools.add(run("CPD", "7.30.0", List.of(java, "-Xmx1g", "-cp", pmdClasspath, "net.sourceforge.pmd.cli.PmdCli",
                            "cpd", "--minimum-tokens", "50", "-d", src.toString(), "-l", "java", "-f", "xml"), out, out, null,
                    Set.of(0, 4, 5), root -> parseCpd("CPD", root, src, code, issues, duplications)));

            Path csReport = out.resolve("checkstyle.xml");
            tools.add(run("CHECKSTYLE", "14.5.0", List.of(java, "-Xmx1g", "-jar", settings.checkstyleJar().toString(),
                    "-c", settings.checkstyleConfig().toString(), "-f", "xml", "-o", csReport.toString(),
                    src.toString()), out, out, csReport, null, root -> parseCheckstyle(root, src, code, issues)));
        }
        if (code.keySet().stream().anyMatch(f -> f.endsWith(".js"))) {
            Path report = out.resolve("eslint.xml");
            tools.add(run("ESLINT", "10.17.0", List.of(settings.node(), "--max-old-space-size=1024",
                    settings.eslintDir().resolve("node_modules/eslint/bin/eslint.js").toString(),
                    "--no-config-lookup", "--config", settings.eslintDir().resolve("eslint.config.mjs").toString(),
                    // report every function's complexity so it can be measured; the parser applies the limit
                    "--rule", "complexity: [1, 0]",
                    "--format", settings.eslintFormatter().toString(),
                    "--output-file", report.toString(), "."), src, out, report,
                    Set.of(0, 1), root -> parseEslint(root, src, code, issues, complexity)));
            tools.add(run("CPD_JS", "7.30.0", List.of(java, "-Xmx1g", "-cp", pmdClasspath,
                            "net.sourceforge.pmd.cli.PmdCli", "cpd", "--minimum-tokens", "50", "-d", src.toString(),
                            "-l", "ecmascript", "-f", "xml"), out, out, null, Set.of(0, 4, 5),
                    root -> parseCpd("CPD_JS", root, src, code, issues, duplications)));
        }

        return summarize(tools, issues, duplications, code, complexity);
    }

    private interface Parser {
        int parse(Element root);
    }

    private ToolRun run(String tool, String version, List<String> command, Path directory,
                        Path out, Path report,
                        Set<Integer> okExits, Parser parser) {
        long start = System.currentTimeMillis();
        Integer exit = null;
        String error;
        Path stdout = out.resolve(tool + ".out");
        Path stderr = out.resolve(tool + ".err");
        try {
            ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile())
                    .redirectOutput(stdout.toFile()).redirectError(stderr.toFile());
            // analyzers never need the application's secrets
            builder.environment().keySet().removeIf(k -> k.matches("(?i).*(KEY|SECRET|TOKEN|PASSWORD).*"));
            Process process = builder.start();
            long deadline = start + settings.timeoutSeconds() * 1000;
            while (!process.waitFor(200, TimeUnit.MILLISECONDS)) {
                if (System.currentTimeMillis() > deadline || size(stdout) + size(stderr) + (report == null ? 0 : size(report)) > MAX_REPORT_BYTES) {
                    process.descendants().forEach(ProcessHandle::destroyForcibly);
                    process.destroyForcibly().waitFor();
                    throw new IOException("Analyzer exceeded the time or output limit");
                }
            }
            exit = process.exitValue();
            Path result = report == null ? stdout : report;
            if (okExits != null && !okExits.contains(exit)) {
                throw new IOException("Analyzer exit code " + exit);
            }
            if (size(result) == 0 || size(result) > MAX_REPORT_BYTES) {
                throw new IOException("Report is missing or too large (exit code " + exit + ")");
            }
            // Checkstyle exit codes are not reliable: the XML report decides
            int findings = parser.parse(xml(result));
            // Checkstyle reports a file it could not parse as an entry from the Checker itself
            boolean partial = "CHECKSTYLE".equals(tool)
                    ? children(xml(result), "error").stream().anyMatch(AnalysisEngine::unparsed)
                    : "ESLINT".equals(tool)
                    ? children(xml(result), "problem").stream().anyMatch(p -> "true".equals(p.getAttribute("fatal")))
                    : exit == 5;
            return new ToolRun(tool, version, partial ? "PARTIAL" : "SUCCESS", exit,
                    System.currentTimeMillis() - start, findings,
                    partial ? "Some files could not be processed" : null);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            error = "Analysis was interrupted";
        } catch (Exception ex) {
            error = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
        }
        return new ToolRun(tool, version, "FAILED", exit, System.currentTimeMillis() - start, 0, error);
    }

    private static long size(Path file) throws IOException {
        return Files.exists(file) ? Files.size(file) : 0;
    }

    private static Element xml(Path file) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder().parse(file.toFile()).getDocumentElement();
    }

    private static List<Element> children(Element parent, String tag) {
        NodeList nodes = parent.getElementsByTagName(tag);
        List<Element> list = new ArrayList<>(nodes.getLength());
        for (int i = 0; i < nodes.getLength(); i++) {
            list.add((Element) nodes.item(i));
        }
        return list;
    }

    private static int number(Element element, String attribute) {
        String value = element.getAttribute(attribute);
        return value.isEmpty() ? 0 : Integer.parseInt(value);
    }

    private static String relative(Path src, String name) {
        Path path = Path.of(name);
        return (path.isAbsolute() ? src.relativize(path) : path).toString().replace('\\', '/');
    }

    private int parsePmd(Element root, Path src, Map<String, List<String>> code, List<Issue> issues,
                         Map<String, List<Integer>> complexity) {
        int count = 0;
        for (Element file : children(root, "file")) {
            String path = relative(src, file.getAttribute("name"));
            for (Element v : children(file, "violation")) {
                String rule = v.getAttribute("rule");
                String message = v.getTextContent().trim();
                int priority = number(v, "priority");
                String severity = priority == 1 ? "CRITICAL" : priority == 2 ? "HIGH"
                        : priority == 3 ? "MEDIUM" : "LOW";
                String category = rule.startsWith("Unused") ? "UNUSED_CODE"
                        : "Error Prone".equals(v.getAttribute("ruleset")) ? "BUG" : "CODE_SMELL";
                if ("CyclomaticComplexity".equals(rule)) {
                    Matcher matcher = COMPLEXITY.matcher(message);
                    if (!matcher.find()) {
                        continue;
                    }
                    int value = Integer.parseInt(matcher.group(1));
                    complexity.computeIfAbsent(path, k -> new ArrayList<>()).add(value);
                    if (value <= COMPLEXITY_LIMIT) {
                        continue;
                    }
                    category = "COMPLEXITY";
                    severity = value > 20 ? "HIGH" : "MEDIUM";
                }
                issues.add(issue(code, path, "PMD", rule, category, severity, message,
                        number(v, "beginline"), number(v, "endline"), number(v, "begincolumn")));
                count++;
            }
        }
        return count;
    }

    private int parseCpd(String tool, Element root, Path src, Map<String, List<String>> code, List<Issue> issues,
                         List<Duplication> duplications) {
        int found = 0;
        for (Element block : children(root, "duplication")) {
            found++;
            int lines = number(block, "lines");
            List<Occurrence> places = new ArrayList<>();
            for (Element f : children(block, "file")) {
                places.add(new Occurrence(relative(src, f.getAttribute("path")),
                        number(f, "line"), number(f, "endline")));
            }
            List<Element> fragment = children(block, "codefragment");
            String text = fragment.isEmpty() ? "" : fragment.get(0).getTextContent();
            duplications.add(new Duplication(lines, number(block, "tokens"), text, places));
            for (Occurrence o : places) {
                issues.add(issue(code, o.file(), tool, "DuplicatedCode", "DUPLICATION", "MEDIUM",
                        lines + " duplicated lines found in " + places.size() + " places",
                        o.startLine(), o.endLine(), 0));
            }
        }
        return found;
    }

    private int parseEslint(Element root, Path src, Map<String, List<String>> code, List<Issue> issues,
                            Map<String, List<Integer>> complexity) {
        int count = 0;
        for (Element file : children(root, "file")) {
            String path = relative(src, file.getAttribute("name"));
            for (Element p : children(file, "problem")) {
                String rule = p.getAttribute("rule").isEmpty() ? "ParseError" : p.getAttribute("rule");
                String message = p.getAttribute("message");
                String severity = "2".equals(p.getAttribute("severity")) ? "HIGH" : "MEDIUM";
                String category = switch (rule) {
                    case "no-unused-vars" -> "UNUSED_CODE";
                    case "no-undef", "no-unreachable", "no-dupe-keys", "no-cond-assign", "ParseError" -> "BUG";
                    case "eqeqeq" -> "CODING_STANDARD";
                    default -> "CODE_SMELL";
                };
                if ("complexity".equals(rule)) {
                    Matcher matcher = COMPLEXITY.matcher(message);
                    if (!matcher.find()) {
                        continue;
                    }
                    int value = Integer.parseInt(matcher.group(1));
                    complexity.computeIfAbsent(path, k -> new ArrayList<>()).add(value);
                    if (value <= COMPLEXITY_LIMIT) {
                        continue;
                    }
                    category = "COMPLEXITY";
                    severity = value > 20 ? "HIGH" : "MEDIUM";
                }
                issues.add(issue(code, path, "ESLINT", rule, category, severity, message,
                        number(p, "line"), number(p, "endline"), number(p, "column")));
                count++;
            }
        }
        return count;
    }

    private int parseCheckstyle(Element root, Path src, Map<String, List<String>> code, List<Issue> issues) {
        int count = 0;
        for (Element file : children(root, "file")) {
            String path = relative(src, file.getAttribute("name"));
            for (Element e : children(file, "error")) {
                if (unparsed(e)) {
                    continue; // not a code issue, and its text contains server paths
                }
                String source = e.getAttribute("source");
                String rule = source.substring(source.lastIndexOf('.') + 1).replaceAll("Check$", "");
                String severity = "error".equals(e.getAttribute("severity")) ? "HIGH" : "LOW";
                issues.add(issue(code, path, "CHECKSTYLE", rule, "CODING_STANDARD", severity,
                        e.getAttribute("message"), number(e, "line"), number(e, "line"), number(e, "column")));
                count++;
            }
        }
        return count;
    }

    private static boolean unparsed(Element error) {
        return "com.puppycrawl.tools.checkstyle.Checker".equals(error.getAttribute("source"));
    }

    private static Issue issue(Map<String, List<String>> code, String path, String tool, String rule,
                               String category, String severity, String message, int start, int end, int column) {
        List<String> lines = code.getOrDefault(path, List.of());
        int from = Math.max(0, Math.min(start - 1, lines.size()));
        int to = Math.max(from, Math.min(Math.min(end, start + 9), lines.size()));
        String snippet = String.join("\n", lines.subList(from, to));
        if (snippet.length() > 2000) {
            snippet = snippet.substring(0, 2000);
        }
        int minutes = "COMPLEXITY".equals(category) ? 30 : switch (severity) {
            case "CRITICAL" -> 60;
            case "HIGH" -> 30;
            case "MEDIUM" -> 15;
            default -> 5;
        };
        // Line numbers are left out, so an issue that merely moves is still the same issue
        String anchor = from < lines.size() ? lines.get(from).strip() : "";
        String key = String.join("|", tool, rule, path, anchor);
        return new Issue(path, tool, rule, category, severity,
                message.length() > 2000 ? message.substring(0, 2000) : message,
                start, Math.max(start, end), column > 0 ? column : null, snippet, minutes, hash(key));
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /** Non-blank lines that are not comments. */
    private static int linesOfCode(List<String> lines) {
        int count = 0;
        boolean block = false;
        for (String line : lines) {
            String text = line.strip();
            if (block) {
                block = !text.contains("*/");
            } else if (text.startsWith("/*")) {
                block = !text.contains("*/");
            } else if (!text.isEmpty() && !text.startsWith("//")) {
                count++;
            }
        }
        return count;
    }

    private Result summarize(List<ToolRun> tools, List<Issue> issues, List<Duplication> duplications,
                             Map<String, List<String>> code, Map<String, List<Integer>> complexity) {
        Map<String, Set<Integer>> duplicated = new HashMap<>();
        for (Duplication d : duplications) {
            for (Occurrence o : d.occurrences()) {
                Set<Integer> set = duplicated.computeIfAbsent(o.file(), k -> new HashSet<>());
                for (int line = o.startLine(); line <= o.endLine(); line++) {
                    set.add(line);
                }
            }
        }
        List<FileMetric> files = new ArrayList<>();
        int loc = 0;
        int duplicatedLines = 0;
        int physical = 0;
        for (Map.Entry<String, List<String>> entry : code.entrySet()) {
            String path = entry.getKey();
            List<Issue> own = issues.stream().filter(i -> i.file().equals(path)).toList();
            int fileLoc = linesOfCode(entry.getValue());
            int dup = duplicated.getOrDefault(path, Set.of()).size();
            Integer max = complexity.getOrDefault(path, List.of()).stream().max(Integer::compare).orElse(null);
            files.add(new FileMetric(path, fileLoc, own.size(), dup, max,
                    own.stream().mapToInt(Issue::minutes).sum()));
            loc += fileLoc;
            duplicatedLines += dup;
            physical += entry.getValue().size();
        }
        files.sort(Comparator.comparingInt(FileMetric::debtMinutes).reversed().thenComparing(FileMetric::file));

        int debt = issues.stream().mapToInt(Issue::minutes).sum();
        double duplication = physical == 0 ? 0 : round(100.0 * duplicatedLines / physical);
        List<Integer> all = complexity.values().stream().flatMap(List::stream).toList();
        Double average = all.isEmpty() ? null : round(all.stream().mapToInt(Integer::intValue).average().orElse(0));
        Integer max = all.stream().max(Integer::compare).orElse(null);
        // Debt, rating and score are only meaningful when every analyzer finished
        boolean complete = tools.stream().allMatch(t -> "SUCCESS".equals(t.status()));
        Double ratio = !complete || loc == 0 ? null : round(100.0 * debt / (loc * 30.0));
        String rating = ratio == null ? null
                : ratio <= 5 ? "A" : ratio <= 10 ? "B" : ratio <= 20 ? "C" : ratio <= 50 ? "D" : "E";
        Double score = ratio == null ? null
                : round(Math.max(0, 100 - Math.min(100, 2 * ratio) - 0.5 * duplication));
        return new Result(tools, issues, duplications, files, loc, duplicatedLines, duplication, average, max,
                complete ? debt : null, ratio, rating, score);
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }
}
