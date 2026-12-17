package com.codenexa.analysis;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

/** Runs the real PMD, CPD and Checkstyle. Skipped when they are not installed at the default paths. */
@EnabledIf("installed")
class AnalysisEngineTest {

    private static final Path PMD = Path.of("D:/CodeNexaTools/pmd/pmd-bin-7.30.0");
    private static final Path CHECKSTYLE =
            Path.of("D:/CodeNexaTools/checkstyle/checkstyle-14.5.0-all.jar");

    static boolean installed() {
        return Files.isDirectory(PMD) && Files.isRegularFile(CHECKSTYLE);
    }

    @Test
    void analyzesSample(@TempDir Path temp) throws Exception {
        Path src = Files.createDirectories(temp.resolve("src"));
        Path out = Files.createDirectories(temp.resolve("out"));
        String body = """
                  int total(int[] a) {
                    int unused = 5;
                    int sum = 0;
                    for (int i = 0; i < a.length; i++) {
                      if (a[i] > 0) { sum += a[i] * 2; } else { sum -= a[i] / 3; }
                    }
                    return sum;
                  }
                }
                """;
        Files.writeString(src.resolve("A.java"), "public class A {\n" + body);
        Files.writeString(src.resolve("B.java"), "public class B {\n" + body);
        Path rules = Path.of("src/main/resources/analysis").toAbsolutePath();
        AnalysisEngine.Result result = new AnalysisEngine(new AnalysisEngine.Settings(PMD, CHECKSTYLE,
                rules.resolve("pmd-ruleset.xml"), rules.resolve("checkstyle.xml"), 120)).analyze(src, out);

        result.tools().forEach(t -> assertEquals("SUCCESS", t.status(), t.tool() + ": " + t.error()));
        for (String tool : new String[] {"PMD", "CPD", "CHECKSTYLE"}) {
            assertTrue(result.issues().stream().anyMatch(i -> i.tool().equals(tool)), tool);
        }
        assertEquals(1, result.duplications().size());
        assertEquals(3, result.maxComplexity());
        assertTrue(result.duplicatedLines() > 0 && result.debtMinutes() > 0);
    }

    @Test
    void brokenFileDoesNotHideOtherFiles(@TempDir Path temp) throws Exception {
        Path src = Files.createDirectories(temp.resolve("src"));
        Path out = Files.createDirectories(temp.resolve("out"));
        Files.writeString(src.resolve("Bad.java"), "public class Bad {\n void x( {\n");
        Files.writeString(src.resolve("Good.java"), "public class Good {\n  int f() { return 42; }\n}\n");
        Path rules = Path.of("src/main/resources/analysis").toAbsolutePath();
        AnalysisEngine.Result result = new AnalysisEngine(new AnalysisEngine.Settings(PMD, CHECKSTYLE,
                rules.resolve("pmd-ruleset.xml"), rules.resolve("checkstyle.xml"), 120)).analyze(src, out);

        assertTrue(result.tools().stream()
                .anyMatch(t -> "CHECKSTYLE".equals(t.tool()) && "PARTIAL".equals(t.status())));
        assertTrue(result.issues().stream()
                .anyMatch(i -> "CHECKSTYLE".equals(i.tool()) && "Good.java".equals(i.file())));
        assertTrue(result.issues().stream().noneMatch(i -> i.message().startsWith("Got an exception")));
    }

    @Test
    void analyzesJavaScript(@TempDir Path temp) throws Exception {
        Path eslint = Path.of("D:/Projects/CodeNexa/analysis-config/eslint");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isDirectory(eslint.resolve("node_modules")));
        Path src = Files.createDirectories(temp.resolve("src"));
        Path out = Files.createDirectories(temp.resolve("out"));
        Files.writeString(src.resolve("a.js"), "export function f(a) {\n  const unused = 1;\n  return a == 2;\n}\n");
        Path rules = Path.of("src/main/resources/analysis").toAbsolutePath();
        AnalysisEngine.Result result = new AnalysisEngine(new AnalysisEngine.Settings(PMD, CHECKSTYLE,
                rules.resolve("pmd-ruleset.xml"), rules.resolve("checkstyle.xml"), 120, "node", eslint,
                rules.resolve("eslint-xml.mjs"))).analyze(src, out);

        result.tools().forEach(tool -> assertEquals("SUCCESS", tool.status(), tool.tool() + ": " + tool.error()));
        assertTrue(result.issues().stream().anyMatch(i -> "no-unused-vars".equals(i.rule())));
        assertEquals(1, result.maxComplexity());
    }
}
