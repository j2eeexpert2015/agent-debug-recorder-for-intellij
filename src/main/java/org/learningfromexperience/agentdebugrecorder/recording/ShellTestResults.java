package org.learningfromexperience.agentdebugrecorder.recording;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * REC-173 (Ayan, 7 Dec 23:04, "keep a fallback for Haiku or any model"): when the agent runs tests with Maven or Gradle in
 * the shell instead of through IntelliJ IDEA, the results are read from the build tool's own JUnit XML reports (Maven
 * Surefire and Failsafe: {@code target/surefire-reports}, {@code target/failsafe-reports}; Gradle:
 * {@code build/test-results}), only the files written while the command ran. They become the same lines as an IntelliJ
 * test run ({@link TestResults}), so the report shows each test and the counts whatever the agent's command printed
 * (the agent may filter its output with grep). Plain Java and the JDK's XML parser, external entities off.
 */
public final class ShellTestResults {

    /** Where the build tool is named: as before, or with any folder in front ({@code ../mvnw}), at the start of a command (REC-293). */
    private static final String START = "(?:(?:^|[\\s;&|(])(?:\\./|\\.\\\\)?|(?:^|[\\n;&|({])\\s*(?:(?:\\w+=\\S*|time)\\s+)*[\"']?[^\\s;&|(){}\"'=<>]*[\\\\/])";
    /** {@code mvn}, {@code mvnw} or {@code ./mvnw.cmd} with a goal that runs tests. */
    private static final Pattern MAVEN = Pattern.compile(START + "mvnw?(\\.cmd)?\\b[^|;&]*\\b(test|verify|install|package|integration-test)\\b");
    /** {@code gradle} or {@code gradlew} with a task that runs tests. */
    private static final Pattern GRADLE = Pattern.compile(START + "gradlew?(\\.bat)?\\b[^|;&]*\\b(test|check|build)\\b");
    private static final Pattern TEST_FILTER = Pattern.compile("(?:-Dtest=|--tests[ =])['\"]?([^\\s'\"]+)");
    private static final Pattern MODULE = Pattern.compile("(?:-pl|--projects)[ =]['\"]?([^\\s'\"]+)");
    private static final Set<String> SKIP = Set.of(".git", ".idea", ".gradle", "node_modules", "src", ".claude", "debug-reports");
    /** Files written up to this long before the command started still count (file times are coarse on some systems). */
    private static final long SLACK_MS = 2000;
    private static final int MAX_DEPTH = 8;

    public static final String SOURCE_MAVEN = "Source: Maven's JUnit reports (target/surefire-reports), read by Agent Debug Recorder";
    public static final String SOURCE_GRADLE = "Source: Gradle's JUnit reports (build/test-results), read by Agent Debug Recorder";

    private ShellTestResults() {
    }

    /** The build tool a shell command runs tests with: "Maven", "Gradle", or null when it runs none. */
    public static @Nullable String tool(@Nullable String command) {
        if (command == null) return null;
        if (MAVEN.matcher(command).find()) return "Maven";
        if (GRADLE.matcher(command).find()) return "Gradle";
        return null;
    }

    /** A short name for the run: "OrderServiceCheckoutTest", "all tests of shopflow" or "all tests". */
    public static @NotNull String runName(@NotNull String command) {
        Matcher t = TEST_FILTER.matcher(command);
        if (t.find()) return t.group(1);
        Matcher m = MODULE.matcher(command);
        return m.find() ? "all tests of " + m.group(1) : "all tests";
    }

    /**
     * The tests of the reports under {@code root} written since {@code since} (less a little slack), in the order of the
     * report files and the tests in them; empty when there are none.
     */
    public static @NotNull List<TestResults.Test> read(@NotNull Path root, @NotNull Instant since) {
        long from = since.toEpochMilli() - SLACK_MS;
        List<Path> files = new ArrayList<>();
        try {
            Files.walkFileTree(root, Set.of(), MAX_DEPTH, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    Path name = dir.getFileName();
                    return name != null && !dir.equals(root) && SKIP.contains(name.toString())
                            ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    String name = file.getFileName().toString();
                    String parent = String.valueOf(file.getParent());
                    if (name.startsWith("TEST-") && name.endsWith(".xml") && attrs.lastModifiedTime().toMillis() >= from
                            && (parent.contains("surefire-reports") || parent.contains("failsafe-reports") || parent.contains("test-results")))
                        files.add(file);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException unreadable) {
            return List.of();
        }
        files.sort(Comparator.comparing(Path::toString));
        List<TestResults.Test> tests = new ArrayList<>();
        for (Path f : files) tests.addAll(parse(f));
        return tests;
    }

    /** The test cases of one JUnit XML report; empty when it cannot be read. */
    static @NotNull List<TestResults.Test> parse(@NotNull Path file) {
        List<TestResults.Test> tests = new ArrayList<>();
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            DocumentBuilder b = f.newDocumentBuilder();
            Document doc = b.parse(file.toFile());
            NodeList cases = doc.getElementsByTagName("testcase");
            for (int i = 0; i < cases.getLength(); i++) {
                Element c = (Element) cases.item(i);
                String cls = c.getAttribute("classname");
                String simple = cls.isEmpty() ? "" : cls.substring(cls.lastIndexOf('.') + 1) + ".";
                Element problem = first(c, "failure");
                if (problem == null) problem = first(c, "error");
                boolean skipped = first(c, "skipped") != null;
                String message = problem == null ? null
                        : !problem.getAttribute("message").isBlank() ? problem.getAttribute("message") : problem.getAttribute("type");
                tests.add(new TestResults.Test(simple + c.getAttribute("name"), problem != null, skipped && problem == null,
                        message, millis(c.getAttribute("time"))));
            }
        } catch (Exception unreadable) {
            return List.of();
        }
        return tests;
    }

    /**
     * The lines for the shell step: what a reader needs (counts, failed tests with their message, passed ones with their
     * time), and the technical lines (the counts the report's checks read, the source). Null when no report was written.
     */
    /** The step's added lines: for the reader, and for after the technical-details line. */
    public record Lines(@NotNull List<String> reader, @NotNull List<String> technical) {
    }

    public static @Nullable Lines lines(@NotNull String tool, @NotNull String command, @NotNull List<TestResults.Test> tests,
                                                 @Nullable Long durationMs) {
        if (tests.isEmpty()) return null;
        List<String> all = TestResults.step(new TestResults.Run(runName(command), tests, durationMs, false)).details();
        int tech = all.indexOf(Steps.TECH);
        List<String> reader = new ArrayList<>();
        reader.add(tool + " test run, from its JUnit reports:");
        reader.addAll(all.subList(0, tech < 0 ? all.size() : tech));
        List<String> technical = new ArrayList<>();
        if (tech >= 0)
            for (String l : all.subList(tech + 1, all.size()))
                technical.add(l.equals(TestResults.SOURCE) ? ("Maven".equals(tool) ? SOURCE_MAVEN : SOURCE_GRADLE) : l);
        return new Lines(List.copyOf(reader), List.copyOf(technical));
    }

    private static @Nullable Element first(Element parent, String tag) {
        NodeList l = parent.getElementsByTagName(tag);
        return l.getLength() == 0 ? null : (Element) l.item(0);
    }

    private static @Nullable Long millis(String seconds) {
        try {
            return seconds == null || seconds.isBlank() ? null : Math.round(Double.parseDouble(seconds.replace(",", "")) * 1000);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
