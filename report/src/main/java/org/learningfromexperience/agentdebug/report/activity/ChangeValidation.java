package org.learningfromexperience.agentdebug.report.activity;

import org.learningfromexperience.agentdebug.report.format.ReportFormat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * REC-154 (fv-2b; Ayan 7 Dec, mockups M8 v3 and M9 v2): the Overview and the Changes & validation tab for the Markdown
 * report: what the agent changed, which checks it ran after the change, and the result decided from the recorded test
 * results. The page draws the same from the same steps ({@code activity-app.js}, {@code cvState}), at any moment of a
 * replay; this is the finished recording. Only for recordings of the IntelliJ plugin, and only when code changed.
 */
final class ChangeValidation {

    private static final Pattern TEST_RUN = Pattern.compile("^IntelliJ test run: (.*) \\(([^()]*)\\)$");
    private static final Pattern SHELL_TEST = Pattern.compile(
            // REC-293: with any folder in front ("../mvnw"), at the start of a command
            "(?:(?:^|[\\s;&|(])(?:\\./|\\.\\\\)?|(?:^|[\\n;&|({])\\s*(?:(?:\\w+=\\S*|time)\\s+)*[\"']?[^\\s;&|(){}\"'=<>]*[\\\\/])(mvnw?|gradlew?)(\\.cmd|\\.bat)?\\b[^|;&]*\\b(test|verify|check)\\b");
    private static final Pattern REQUEST = Pattern.compile(
            "(^|[\\s;&|(])(curl|wget|http|Invoke-WebRequest|Invoke-RestMethod|iwr|irm)(\\.exe)?\\s", Pattern.CASE_INSENSITIVE);
    private static final Pattern URL = Pattern.compile("https?://[^\\s'\"`()|;&]+");
    private static final Pattern METHOD = Pattern.compile("(?:-X|--request|-Method)\\s+['\"]?(\\w+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern FAILED_TEST = Pattern.compile("^Failed: (.+?)(: |$)");
    private static final Pattern PASSED_TEST = Pattern.compile("^Passed: (.+?)( \\(|$)");
    // REC-223: a test run with the fix taken out and put back in the same command (git stash … git stash pop); the
    // command is recorded cut at 400 characters, so the pop is also seen in git's own output
    private static final Pattern STASH = Pattern.compile("\\bgit\\s+stash(\\s+(push|save)\\b|\\s*(&&|;|\\|\\||\\n|$))");
    private static final Pattern POP = Pattern.compile("\\bgit\\s+stash\\s+pop\\b");
    // REC-229 (0.5.13): or taken out with git checkout -- / git restore and copied back after the test, in one command
    private static final Pattern REVERT = Pattern.compile("\\bgit\\s+(checkout\\s+(?:[^\\s;&|]+\\s+)?--\\s+[^\\s;&|]|restore\\s+(?:--?[\\w=-]+\\s+)*[^\\s;&|-])");
    private static final Pattern PUT_BACK = Pattern.compile("(^|[;&|(]\\s*|\\n\\s*)(cp|copy|Copy-Item|mv|move)\\s");
    private static final Pattern ONE_TEST = Pattern.compile("(-Dtest=|--tests[ =]|-Dit\\.test=)");
    private static final Pattern SHELL_RUN = Pattern.compile("(spring-boot:run|\\bbootRun\\b|\\bjava\\s+(-\\S+\\s+)*-jar\\s"
            // REC-255: also a class started from the shell: java -cp target/classes org.example.Main
            + "|\\bjava\\s+(?:(?:-cp|-classpath|--class-path)\\s+(?:\"[^\"]*\"|'[^']*'|\\S+)\\s+|-[\\w:.=/\\\\-]+\\s+)*(?:[a-z_]\\w*\\.)+[A-Z][\\w$]*)");
    /** REC-272: the class a command starts: java -cp … org.example.Main, or exec:java -Dexec.mainClass=org.example.Main. */
    private static final Pattern MAIN = Pattern.compile("\\bjava\\s+(?:(?:-cp|-classpath|--class-path)\\s+(?:\"[^\"]*\"|'[^']*'|\\S+)\\s+|-[\\w:.=/\\\\-]+\\s+)*(?:[a-z_]\\w*\\.)+([A-Z][\\w$]*)"
            + "|\\bexec:java\\b[^|;&]*-Dexec\\.mainClass=[\"']?(?:[a-z_]\\w*\\.)*([A-Z][\\w$]*)");
    /** REC-274: what an output says when tests really ran and failed; an exit code alone does not. */
    private static final Pattern TESTS_FAILED = Pattern.compile("(?i)\\b(FAIL|FAILED|FAILURE|failures?|expected|AssertionError)\\b");
    private static final Pattern EXIT = Pattern.compile("exit=(\\d+)");
    /** REC-273: nothing answered at the port (curl writes 000). */
    private static final Pattern NO_ANSWER = Pattern.compile("^\\s*(\\D{0,20}\\b)?0*000(?=\\D|\\d{4}\\b|$)");
    /** REC-252: a line that says the build itself failed, so no test ran. */
    private static final Pattern NOT_RUN = Pattern.compile("(?m)^.*(COMPILATION ERROR|BUILD FAILED|Could not find|cannot find symbol|does not exist|\\[ERROR]).*$");
    /** REC-253: tests run in another working tree see the code without the change. */
    private static final Pattern WORKTREE = Pattern.compile("\\bgit\\s+worktree\\s+add\\b");
    private static final Pattern HTTP_STATUS = Pattern.compile("\\bHTTP(?:/[\\d.]+)?\\s+(\\d{3})\\b");   // REC-231: also "HTTP 409"

    /**
     * One check: its step number (1 = first recorded step), kind, what was checked, passed or not (null: no verdict).
     * REC-223: a test run also has the tests that passed and failed by name (from the JUnit reports), whether it ran
     * the whole suite, whether it ran without the fix ({@code ctrl}) and whether it then passed ({@code ctrlWarn}).
     */
    record Check(int n, String kind, String name, Boolean ok, String out, List<String> passedNames, List<String> failedNames,
                 boolean suite, boolean ctrl, boolean ctrlWarn) {
        Check(int n, String kind, String name, Boolean ok, String out) {
            this(n, kind, name, ok, out, List.of(), List.of(), false, false, false);
        }
    }

    /** The result: the label shown and why. */
    record Result(String label, String why) {
    }

    private ChangeValidation() {
    }

    static boolean isTestFile(String path) {
        return path != null && (path.matches("(?s).*[\\\\/]src[\\\\/]test[\\\\/].*") || path.matches("(?s).*(Test|Tests|IT)\\.(java|kt)$"));
    }

    /** A shell step's command: the recorded argument (all its lines), else the title. */
    static String command(ActivityStore.Step s) {
        String t = s.title() == null ? "" : s.title();
        return first(ActivityKinds.block(ReportFormat.split(s.details()).reader(), "command"), t.replaceFirst("^(Shell|PowerShell|Monitor)(: | command$)", ""));
    }

    /** REC-233: the same check as a run without the fix (a test that fails then is what a regression test should do). */
    static Check withoutTheFix(Check c) {
        if (c.ctrl() || !"test".equals(c.kind())) return c;
        boolean passed = Boolean.TRUE.equals(c.ok());
        String out = "without the fix: " + c.out().replaceFirst(" \u00b7 failed: .*$", "")
                + (passed ? " \u00b7 it passes without the fix, so it may not catch the problem" : " \u00b7 as a regression test should");
        return new Check(c.n(), c.kind(), c.name(), !passed, out, c.passedNames(), c.failedNames(), c.suite(), true, passed);
    }

    /**
     * REC-233: pairs of edits that took the fix out and put it back exactly (an Edit undoing an earlier Edit, then one
     * undoing that), as {undo step, redo step}. An undo that is never put back is a real change, so it is not listed.
     */
    static List<int[]> undone(List<String[]> edits) {   // each {file, old_string, new_string, step}
        List<int[]> out = new ArrayList<>();
        Set<String> used = new java.util.HashSet<>();
        for (int i = 0; i < edits.size(); i++) {
            String[] x = edits.get(i);
            if (used.contains(x[3])) continue;
            boolean undoes = false;
            for (int j = 0; j < i && !undoes; j++) {
                String[] y = edits.get(j);
                undoes = !used.contains(y[3]) && y[0].equals(x[0]) && x[1].equals(y[2]) && x[2].equals(y[1]);
            }
            if (!undoes) continue;
            for (int k = i + 1; k < edits.size(); k++) {
                String[] z = edits.get(k);
                if (!used.contains(z[3]) && z[0].equals(x[0]) && z[1].equals(x[2]) && z[2].equals(x[1])) {
                    used.add(x[3]);
                    used.add(z[3]);
                    out.add(new int[]{Integer.parseInt(x[3]), Integer.parseInt(z[3])});
                    break;
                }
            }
        }
        return out;
    }

    /** The check a step is, or null. {@code ijTests}: the recording has IntelliJ's own test results (REC-152). */
    static Check check(int n, ActivityStore.Step s, boolean ijTests) {
        if (s.running()) return null;
        String t = s.title() == null ? "" : s.title();
        ReportFormat.Details d = ReportFormat.split(s.details());
        String tool = ActivityKinds.line(d.technical(), "Tool: ");
        Matcher m = TEST_RUN.matcher(t);
        if (m.matches()) {
            String counts = ActivityKinds.line(d.technical(), "Tests: ");
            if (counts != null && counts.contains("passed=0") && counts.contains("failed=0"))   // REC-286: also a run in IntelliJ
                return new Check(n, "notest", m.group(1), null, "no test ran");
            boolean failed = counts != null && !counts.contains("failed=0");
            List<String> names = new ArrayList<>();
            for (String l : d.reader()) {
                Matcher f = FAILED_TEST.matcher(l == null ? "" : l);
                if (f.find()) names.add(f.group(1));
            }
            List<String> passedNames = new ArrayList<>();
            for (String l : d.reader()) {
                Matcher p = PASSED_TEST.matcher(l == null ? "" : l);
                if (p.find()) passedNames.add(p.group(1));
            }
            return new Check(n, "test", m.group(1), "OK".equals(s.status()) && !failed,
                    m.group(2) + (names.isEmpty() ? "" : " \u00b7 failed: " + String.join(", ", names)), passedNames, names, false, false, false);
        }
        if ("execute_run_configuration".equals(tool) && !ijTests) {
            String target = first(ActivityKinds.block(d.reader(), "configurationName"), ActivityKinds.block(d.reader(), "filePath"), t);
            String exit = ActivityKinds.block(d.reader(), "exitCode");
            if (exit == null || !isTestTarget(target)) return null;
            String name = target.replaceAll("^.*[\\\\/]", "").replaceAll("\\.java$", "");
            boolean ok = "0".equals(exit.strip());
            return new Check(n, "test", name, ok, ok ? "passed (exit code 0)" : "failed (exit code " + exit.strip() + ")");
        }
        if (ActivityKinds.COMMAND.equals(ActivityKinds.kind(s))) {
            String cmd = command(s);
            if (SHELL_TEST.matcher(cmd).find()) {
                // REC-223: the counts from the JUnit reports when the recorder read them, as the page does
                Matcher tp = Pattern.compile("passed=(\\d+)").matcher(first(ActivityKinds.line(d.technical(), "Tests: "), ""));
                Matcher tf = Pattern.compile("failed=(\\d+)").matcher(first(ActivityKinds.line(d.technical(), "Tests: "), ""));
                boolean counted = tp.find() & tf.find();
                Matcher ex = EXIT.matcher(first(ActivityKinds.block(d.reader(), "stdout"), ""));
                if (!counted && ex.find() && !"0".equals(ex.group(1)) && !TESTS_FAILED.matcher(first(ActivityKinds.block(d.reader(), "stdout"), "")).find())
                    return new Check(n, "notest", cut(cmd, 80), null, "no test result recorded (exit code " + ex.group(1) + ")");
                if (counted && "0".equals(tf.group(1)) && "0".equals(tp.group(1)))   // REC-280: every test excluded or skipped
                    return new Check(n, "notest", cut(cmd, 80), null, "no test ran");
                boolean ok = counted ? Integer.parseInt(tf.group(1)) == 0 && Integer.parseInt(tp.group(1)) > 0 : "OK".equals(s.status());
                String stdout = first(ActivityKinds.block(d.reader(), "stdout"), "");
                if (!counted && !stdout.contains("Tests run:") && !stdout.contains("exit=")) {
                    // REC-252: nothing says how the tests ended; behind a pipe the command's status is not Maven's
                    Matcher er = NOT_RUN.matcher(stdout);
                    Matcher at = SHELL_TEST.matcher(cmd);
                    String rest = at.find() ? cmd.substring(at.end()).replaceAll("\"[^\"]*\"|'[^']*'", "x").replaceAll("\\d?>&\\d|&>", "")
                            .replaceAll("\\|\\|.*$", "") : "";
                    boolean failed = er.find();
                    if (failed || "OK".equals(s.status()) && (rest.contains("|") || rest.contains(";")))
                        return new Check(n, "notest", cut(cmd, 80), null, failed ? "did not run: "
                                + cut(er.group().replaceFirst("^(\\s*\\[ERROR]\\s*)+", ""), 110) : "no test result recorded");
                }
                String out = counted ? tp.group(1) + " passed, " + tf.group(1) + " failed" : ok ? "passed" : "failed";
                List<String> pn = new ArrayList<>(), fn = new ArrayList<>();
                for (String l : d.reader()) {
                    Matcher pm = PASSED_TEST.matcher(l == null ? "" : l), fm = FAILED_TEST.matcher(l == null ? "" : l);
                    if (pm.find()) pn.add(pm.group(1));
                    else if (fm.find()) fn.add(fm.group(1));
                }
                Matcher tree = WORKTREE.matcher(cmd), run = SHELL_TEST.matcher(cmd);
                if (tree.find() && run.find() && run.start() > tree.start())
                    return new Check(n, "test", cut(cmd, 80), ok, "in a clean copy without the change: " + out
                            + (fn.isEmpty() ? "" : " \u00b7 failed: " + String.join(", ", fn)), pn, fn, false, true, false);
                boolean ctrl = withoutFix(cmd, String.join("\n", d.reader()));
                if (ctrl) out = "without the fix: " + out + (ok ? " \u00b7 it passes without the fix, so it may not catch the problem"
                        : " \u00b7 as a regression test should");
                else if (!fn.isEmpty()) out += " \u00b7 failed: " + String.join(", ", fn);
                return new Check(n, "test", cut(cmd, 80), ctrl ? !ok : ok, out, pn, fn, !ONE_TEST.matcher(cmd).find(), ctrl, ctrl && ok);
            }
            if (SHELL_RUN.matcher(cmd).find() && !REQUEST.matcher(cmd).find())
                return new Check(n, "launch", cut(cmd, 70), "OK".equals(s.status()), !"OK".equals(s.status()) ? "failed"
                        : ActivityKinds.block(d.reader(), "backgroundTaskId") != null ? "started in the background" : "started");
            if (STOPS.matcher(cmd).find()) return null;   // REC-231: stopping a process is clean-up, not a check
            if (REQUEST.matcher(cmd).find() && probe(t, cmd, first(ActivityKinds.block(d.reader(), "stdout"), ""))) return null;
            if (REQUEST.matcher(cmd).find()) {
                String[] pick = pickRequest(cmd);
                Matcher u = URL.matcher(pick != null ? pick[1] : cmd), mm = METHOD.matcher(cmd);
                String method = pick != null ? pick[0] : mm.find() ? mm.group(1).toUpperCase(java.util.Locale.ROOT)
                        : cmd.matches("(?s).*\\s(-d|--data|--data-raw|-Body)\\b.*") ? "POST" : "GET";
                String stdout = first(ActivityKinds.block(d.reader(), "stdout"), "");
                Matcher hs = HTTP_STATUS.matcher(stdout);
                String firstLine = stdout.lines().map(String::strip).filter(l -> !l.isEmpty() && !GREP_LINE.matcher(l).find()).findFirst().orElse("");
                String out = !"OK".equals(s.status()) ? "failed" : ActivityKinds.block(d.reader(), "backgroundTaskId") != null
                        ? "sent in the background" : hs.find() ? "HTTP " + hs.group(1) : firstLine.isEmpty() ? "no output" : cut(firstLine, 60);
                String name = (u.find() ? method + " " + u.group().replaceFirst("^https?://(localhost|127\\.0\\.0\\.1)", "") : cut(cmd, 80))
                        + (pick != null && !"0".equals(pick[2]) ? " + " + pick[2] + " more" : "");
                if ("OK".equals(s.status()) && unanswered(cmd, firstLine, stdout)) return new Check(n, "req", name, false, cut(firstLine, 60) + " (no answer)");
                return new Check(n, "req", name, "OK".equals(s.status()) ? null : false, out);
            }
            return null;
        }
        if (ActivityKinds.PAUSE.equals(ActivityKinds.kind(s))) return new Check(n, "dbg", t, null, "paused");
        if ("xdebug_evaluate_expression".equals(tool)) {
            String e = first(ActivityKinds.block(d.reader(), "expression"), "").replaceAll("\\s+", " ");
            return new Check(n, "dbg", "Value of " + cut(e, 70), "OK".equals(s.status()) ? null : false,
                    "OK".equals(s.status()) ? "read" : "refused");
        }
        if (t.startsWith("Project build"))
            return new Check(n, "build", "Build", "OK".equals(s.status()),
                    d.reader().isEmpty() ? "" : d.reader().get(0).replaceFirst("^Build ", "").replaceFirst("\\.$", ""));
        if ("LAUNCH".equals(s.kind()) && t.startsWith("Debug session started"))
            return new Check(n, "launch", t.replaceFirst("^Debug session started:\\s*", ""), true, "started in the debugger");
        Matcher l = Pattern.compile("^IntelliJ launch: (.*) \\(Run\\)").matcher(t);
        if (l.find() && !l.group(1).matches("(?i).*tests?$") && !isTestTarget(l.group(1)))
            return new Check(n, "launch", l.group(1), "OK".equals(s.status()), "started (Run)");
        return null;
    }

    /** REC-233: a line of grep -n's output ("3:import …", "File.java:12:…"), not a request's answer. */
    private static final Pattern GREP_LINE = Pattern.compile("^([\\w./\\\\-]+:)?\\d+:");
    private static final Pattern STOPS = Pattern.compile("(^|[;&|(]\\s*|\\n\\s*|\\$\\(\\s*)(taskkill|Stop-Process|pkill|kill)\\s");
    private static final Pattern REQ_START = Pattern.compile("\\b(curl|wget|Invoke-WebRequest|Invoke-RestMethod|iwr|irm)\\b");
    /** REC-231, REC-233: a readiness check, a reset of the demo data or a login: preparation, not the request that checks the problem. */
    private static final Pattern HEALTH = Pattern.compile("(?i)/(ready|health|actuator|ping|status|reset|seed|login|auth|token)\\b");

    /**
     * REC-231: of the requests in one command, the one that says most: one that changes something, else one that is
     * not a readiness or health check, else the first. {method, url, how many others}; null when no request names a URL.
     */
    static String[] pickRequest(String cmd) {
        List<Integer> at = new ArrayList<>();
        Matcher m = REQ_START.matcher(cmd);
        while (m.find()) at.add(m.start());
        List<String[]> found = new ArrayList<>();
        for (int i = 0; i < at.size(); i++) {
            String seg = cmd.substring(at.get(i), i + 1 < at.size() ? at.get(i + 1) : cmd.length()).split("[;\\n]|&&|\\|\\|")[0];
            Matcher u = URL.matcher(seg);
            if (!u.find()) continue;
            Matcher me = METHOD.matcher(seg);
            String method = me.find() ? me.group(1).toUpperCase(java.util.Locale.ROOT)
                    : seg.matches("(?s).*\\s(-d|--data|--data-raw|-Body)\\b.*") ? "POST" : "GET";
            found.add(new String[]{method, u.group()});
        }
        if (found.isEmpty()) return null;
        String[] best = found.stream().filter(r -> !"GET".equals(r[0]) && !HEALTH.matcher(r[1]).find()).findFirst()
                .orElse(found.stream().filter(r -> !"GET".equals(r[0])).findFirst()
                .orElse(found.stream().filter(r -> !HEALTH.matcher(r[1]).find()).findFirst().orElse(found.get(0))));
        return new String[]{best[0], best[1], Integer.toString(found.size() - 1)};
    }

    /** REC-273: waiting until a port answers, or looking whether it is closed again, is not a check of the problem. */
    static boolean probe(String title, String cmd, String stdout) {
        String[] pick = pickRequest(cmd);
        if (pick == null || !"GET".equals(pick[0])) return false;
        return title.matches("(?s)\\w+: wait until .+ answers.*") || cmd.contains("http_code") && NO_ANSWER.matcher(stdout).find()
                && !HTTP_STATUS.matcher(stdout).find();
    }

    /** REC-287: curl's status code 000 first, and nothing in the whole output that an answer would leave (a status code, JSON). */
    static boolean unanswered(String cmd, String firstLine, String stdout) {
        return cmd.contains("http_code") && ENDS_000.matcher(firstLine).find() && !ANSWERED.matcher(stdout).find();
    }

    private static final Pattern ENDS_000 = Pattern.compile("(^|[\\s:=])000$");
    private static final Pattern ANSWERED = Pattern.compile("\\b[1-5]\\d\\d\\b|[{\\[]\\s*[\"{]");

    /** REC-272: the class the command starts, or null. */
    static String mainOf(String cmd) {
        Matcher m = MAIN.matcher(cmd);
        return m.find() ? m.group(1) != null ? m.group(1) : m.group(2) : null;
    }

    /** REC-223, REC-229: a test run with the fix taken out and put back in the same command. */
    static boolean withoutFix(String cmd, String output) {
        if (STASH.matcher(cmd).find() && (POP.matcher(cmd).find() || output.contains("Dropped refs/stash"))) return true;
        Matcher r = REVERT.matcher(cmd), t = SHELL_TEST.matcher(cmd);
        if (!r.find() || !t.find() || t.start() < r.start()) return false;
        Matcher p = PUT_BACK.matcher(cmd);
        while (p.find()) if (p.start() > t.start()) return true;
        return false;
    }

    private static final Pattern COPY_TO = Pattern.compile("(?:^|[;&|(]\\s*|\\n\\s*)(?:cp|copy|Copy-Item|mv|move)\\s([^;&|\\n]*)");

    /** REC-296: where a command copies something onto one of these files, or -1. */
    static int copiesTo(String cmd, java.util.Collection<String> files) {
        Matcher m = COPY_TO.matcher(cmd);
        while (m.find()) {
            List<String> w = Pattern.compile("\\s+").splitAsStream(m.group(1).strip()).filter(x -> !x.matches("\\d?>.*")).toList();
            String to = w.get(w.size() - 1);
            if (w.size() > 1 && files.contains(fileName(to)) && !to.matches("[\"']?(/tmp/|\\$).*")) return m.start();
        }
        return -1;
    }

    private static String fileName(String path) {
        return path.replaceAll("[\"']", "").replaceAll("^.*[\\\\/]", "");
    }

    /**
     * REC-296: the fix taken out with git checkout -- / git restore in one command and copied back in a later one, as
     * {step, step, where taken out, where put back}. Only when both name a changed file and it was not edited between.
     * {@code commands}: step to command, in order; {@code files}: changed file to the steps that changed it.
     */
    static List<int[]> parked(Map<Integer, String> commands, Map<String, List<Integer>> files) {
        List<int[]> out = new ArrayList<>();
        commands.forEach((n, cmd) -> {
            Matcher m = REVERT.matcher(cmd);
            if (!m.find()) return;
            Set<String> words = new java.util.HashSet<>();
            for (String w : cmd.substring(m.start()).split("[;|\\n]|&&")[0].split("\\s+")) words.add(fileName(w));
            List<String> f = files.keySet().stream().filter(x -> words.contains(x) && files.get(x).stream().anyMatch(e -> e < n)).toList();
            if (f.isEmpty() || copiesTo(cmd.substring(m.start()), f) >= 0) return;
            commands.entrySet().stream().filter(e -> e.getKey() > n && copiesTo(e.getValue(), f) >= 0).findFirst().ifPresent(e -> {
                if (f.stream().noneMatch(x -> files.get(x).stream().anyMatch(k -> k > n && k < e.getKey())))
                    out.add(new int[]{n, e.getKey(), m.start(), copiesTo(e.getValue(), f)});
            });
        });
        return out;
    }

    /** Whether a test of step {@code n} ran while the fix was taken out. */
    static boolean whileParked(List<int[]> parked, int n, String cmd) {
        return parked.stream().anyMatch(p -> {
            if (n > p[0] && n < p[1]) return true;
            Matcher t = SHELL_TEST.matcher(cmd);
            return (n == p[0] || n == p[1]) && t.find() && (n == p[0] ? t.start() > p[2] : t.start() < p[3]);
        });
    }

    private static boolean isTestTarget(String target) {
        String name = target.replaceAll("^.*[\\\\/]", "");
        return name.toLowerCase(java.util.Locale.ROOT).contains("test") || target.matches("(?s).*[\\\\/]src[\\\\/]test[\\\\/].*");
    }

    /** The changed files' step numbers, the code changes (test files only when nothing else changed) and the checks. */
    record State(Map<String, List<Integer>> files, int first, int last, List<Check> before, List<Check> after,
                 List<Check> sinceFirst, Result result) {
    }

    static State state(ActivityStore.Investigation inv) {
        if (!ActivityKinds.applies(inv)) return null;
        List<ActivityStore.Step> steps = inv.steps();
        boolean ijTests = steps.stream().anyMatch(s -> s.title() != null && TEST_RUN.matcher(s.title()).matches());
        int base = inv.droppedSteps();
        Map<String, List<Integer>> files = new LinkedHashMap<>();
        List<Integer> code = new ArrayList<>(), all = new ArrayList<>();
        List<Check> checks = new ArrayList<>();
        Set<Integer> together = new java.util.HashSet<>();   // REC-292: one command that wrote a file and then ran the tests
        List<String[]> edits = new ArrayList<>();   // REC-233: {file, old_string, new_string, step} of each Edit
        for (int i = 0; i < steps.size(); i++) {
            ActivityStore.Step s = steps.get(i);
            int n = base + i + 1;
            if (ActivityKinds.EDIT.equals(ActivityKinds.kind(s)) && "OK".equals(s.status())) {
                ReportFormat.Details d = ReportFormat.split(s.details());
                String path = first(ActivityKinds.block(d.reader(), "file_path"), ActivityKinds.line(d.technical(), "Changed: "), s.title());
                files.computeIfAbsent(path.replaceAll("^.*[\\\\/]", ""), k -> new ArrayList<>()).add(n);
                all.add(n);
                if (!isTestFile(path)) code.add(n);
                String old = ActivityKinds.block(d.reader(), "old_string"), neu = ActivityKinds.block(d.reader(), "new_string");
                if ("Edit".equals(ActivityKinds.line(d.technical(), "Tool: ")) && old != null && neu != null && !old.equals(neu))
                    edits.add(new String[]{path, old, neu, Integer.toString(n)});
                if (!testsAfterWriting(command(s), path)) continue;
                together.add(n);
            }
            Check c = check(n, s, ijTests);
            if (c == null) continue;
            // REC-233: one command that starts the program and then sends requests to it is both
            if ("req".equals(c.kind()) && SHELL_RUN.matcher(command(s)).find())
                checks.add(new Check(n, "launch", cut(command(s).lines().findFirst().orElse(""), 70), "OK".equals(s.status()),
                        "OK".equals(s.status()) ? "started" : "failed"));
            checks.add(c);
            // REC-272: one command that runs the tests and then the program is both
            String main = ActivityKinds.COMMAND.equals(ActivityKinds.kind(s)) && !c.ctrl()
                    && ("test".equals(c.kind()) || "notest".equals(c.kind())) ? mainOf(command(s)) : null;
            if (main != null) checks.add(new Check(n, "launch", main, true, "started in the same command"));
        }
        if (all.isEmpty()) return null;
        // the change under validation is the change to the code; a test written first is how the agent checks it
        List<Integer> ce = code.isEmpty() ? all : code;
        List<int[]> windows = undone(edits);
        Set<Integer> undoRedo = new java.util.HashSet<>();
        windows.forEach(w -> { undoRedo.add(w[0]); undoRedo.add(w[1]); });
        checks.replaceAll(c -> windows.stream().anyMatch(w -> c.n() > w[0] && c.n() < w[1]) ? withoutTheFix(c) : c);
        Map<Integer, String> commands = new java.util.TreeMap<>();   // REC-296
        for (int i = 0; i < steps.size(); i++)
            if (ActivityKinds.COMMAND.equals(ActivityKinds.kind(steps.get(i))) && "OK".equals(steps.get(i).status())) commands.put(base + i + 1, command(steps.get(i)));
        List<int[]> parked = parked(commands, files);
        if (!parked.isEmpty()) checks.replaceAll(c -> whileParked(parked, c.n(), commands.getOrDefault(c.n(), "")) ? withoutTheFix(c) : c);
        int first = ce.get(0), last = ce.get(ce.size() - 1);
        List<Check> before = checks.stream().filter(c -> c.n() < first).toList();
        List<Check> after = checks.stream().filter(c -> c.n() > last || c.n() == last && together.contains(last)).toList();
        List<Check> sinceFirst = checks.stream().filter(c -> c.n() > first || c.n() == first && together.contains(first)).toList();
        Result r = result(before, after, sinceFirst,
                attempts(ce.stream().filter(e -> !undoRedo.contains(e)).toList(), sinceFirst.stream().filter(c -> !c.ctrl() && !"notest".equals(c.kind())).toList()), inv.request());
        // REC-294: "nothing was run" only when that is so
        boolean none = "NOT VALIDATED".equals(r.label());
        if (none || r.label().startsWith("CHANGED AGAIN")) {
            List<Integer> other = new ArrayList<>();
            for (int i = 0; i < steps.size(); i++) {
                int n = base + i + 1;
                if (n > (none ? first : last) && unknown(steps.get(i), check(n, steps.get(i), ijTests))) other.add(n);
            }
            String where = (other.size() == 1 ? "step " : "steps ") + join(other);
            if (!other.isEmpty()) r = none
                    ? new Result("NO TEST RESULT RECOGNIZED", "the agent ran commands after the change (" + where + "), but this report found no test result in them")
                    : new Result(r.label(), "the code changed after the last check this report recognized; commands ran after it (" + where + "), but no test result was found in them");
        }
        return new State(files, first, last, before, after, sinceFirst, r);
    }

    /** REC-292: a shell command that wrote this file and, after it, ran the tests. */
    static boolean testsAfterWriting(String command, String file) {
        int at = command == null ? -1 : command.indexOf(file);
        Matcher m = SHELL_TEST.matcher(command == null ? "" : command);
        return at >= 0 && m.find(at);
    }

    private static final Pattern LOOKS = Pattern.compile("(?i)(?:cd|pushd|popd|ls|dir|cat|type|bat|less|more|head|tail|grep|egrep|rg|find|findstr|sed|awk|cut|tr|sort|uniq|wc|diff|cmp|jq|xargs|tee|echo|printf|git|rm|rmdir|del|mkdir|cp|copy|mv|move|touch|chmod|pwd|sleep|wait|timeout|which|where|command|stat|file|du|ps|netstat|lsof|tasklist|jps|sha256sum|md5sum|date|env|export|set|unset|read|true|false|exit|break|continue|test|Get-[A-Za-z]+|Select-[A-Za-z]+|Where-Object|ForEach-Object|Sort-Object|Format-[A-Za-z]+|Out-[A-Za-z]+|Write-[A-Za-z]+|Set-Location|Start-Sleep|Remove-Item|Copy-Item|Move-Item|New-Item|Test-Path|Test-NetConnection|Stop-Process)");
    private static final Pattern SHELL_WORD = Pattern.compile("^(?:while|until|if|then|elif|else|do|!|time|sudo)\\s+");

    /** REC-294: a shell command that is no known check and does more than look at files, wait or tidy up; as the page's cvUnknown. */
    static boolean unknown(ActivityStore.Step s, Check c) {
        if (s.running() || !ActivityKinds.COMMAND.equals(ActivityKinds.kind(s))) return false;
        if (c != null) return "notest".equals(c.kind()) && c.out().startsWith("no test result recorded");
        String cmd = command(s);
        if (STOPS.matcher(cmd).find() || REQUEST.matcher(cmd).find()) return false;
        cmd = cmd.replaceAll("(?s)<<-?\\s*['\"]?(\\w+)['\"]?([^\\n]*)\\n.*?\\n\\s*\\1(?=\\s|$)", "$2").replaceAll("\"(?:[^\"\\\\]|\\\\.)*\"|'[^']*'", "x");
        for (String part : cmd.split("&&|\\|\\||[;|&\\n]")) {
            String p = part.replaceFirst("^[\\s({]+", "");
            while (SHELL_WORD.matcher(p).find()) p = SHELL_WORD.matcher(p).replaceFirst("").strip();
            Matcher w = Pattern.compile("^[^\\s(){}<>]+").matcher(p.replaceFirst("^(?:\\w+=\\S*\\s*)+", ""));
            if (!w.find() || !w.group().matches("[\\w.~$/\\\\:-]*[A-Za-z].*") || w.group().matches("\\d.*|for|while|until|if|then|elif|else|fi|do|done|in|case|esac|x")) continue;
            if (!LOOKS.matcher(w.group().replaceFirst("^.*[\\\\/]", "").replaceFirst("(?i)\\.exe$", "")).matches()) return true;
        }
        return false;
    }

    /** REC-223: how many times the code was changed and then checked: a new attempt starts with a change after a check. */
    static int attempts(List<Integer> codeEdits, List<Check> sinceFirst) {
        int n = 0, last = -1;
        for (int e : codeEdits) {
            final int from = last;
            if (n == 0 || sinceFirst.stream().anyMatch(c -> !"build".equals(c.kind()) && c.n() > from && c.n() < e)) n++;
            last = e;
        }
        return n;
    }

    /** REC-223: each test's latest result: by the test's own name when the run listed it, else by the run; a whole-suite run that passed counts for every test before it. */
    static Map<String, Boolean> cases(List<Check> tests) {
        Map<String, Boolean> m = new LinkedHashMap<>();
        Map<String, Set<String>> byRun = new LinkedHashMap<>();   // the tests each run listed, by the run's name
        for (Check c : tests) {
            if (c.suite() && Boolean.TRUE.equals(c.ok()) && c.failedNames().isEmpty()) m.replaceAll((k, v) -> true);
            Set<String> keys = byRun.computeIfAbsent(c.name(), k -> new LinkedHashSet<>());
            if (c.passedNames().isEmpty() && c.failedNames().isEmpty()) {
                // a run without names counts for the tests an earlier run of the same name listed
                for (String k : keys) m.put(k, Boolean.TRUE.equals(c.ok()));
                m.put(c.name(), Boolean.TRUE.equals(c.ok()));
                keys.add(c.name());
            }
            for (String p : c.passedNames()) {
                m.put(p.replaceAll("\\(\\)$", ""), true);
                keys.add(p.replaceAll("\\(\\)$", ""));
            }
            for (String f : c.failedNames()) {
                m.put(f.replaceAll("\\(\\)$", ""), false);
                keys.add(f.replaceAll("\\(\\)$", ""));
            }
        }
        return m;
    }

    static Result result(List<Check> before, List<Check> after, List<Check> sinceFirst) {
        return result(before, after, sinceFirst, 1);
    }

    /** The result rule agreed on 7 Dec (claude/fix-and-verify-t4-findings.md), as the page applies it; REC-223 adds per-test results and runs without the fix. */
    static Result result(List<Check> before, List<Check> after, List<Check> sinceFirst, int attempts) {
        return result(before, after, sinceFirst, attempts, null);
    }

    /** REC-253: {@code request}: the prompt; the tests it names decide, another test that fails is named after them. */
    static Result result(List<Check> before, List<Check> after, List<Check> sinceFirst, int attempts, String request) {
        if (sinceFirst.stream().allMatch(c -> "build".equals(c.kind()) || "notest".equals(c.kind())))
            return new Result("NOT VALIDATED", "nothing was run or checked after the change");
        if (after.stream().allMatch(c -> "build".equals(c.kind()) || "notest".equals(c.kind())))
            return new Result("CHANGED AGAIN AFTER THE LAST CHECK", "the code changed after the last check, so nothing checked the final code");
        Map<String, Boolean> latest = cases(after.stream().filter(c -> "test".equals(c.kind()) && !c.ctrl()).toList());
        boolean warnCtrl = sinceFirst.stream().anyMatch(Check::ctrlWarn);
        Set<String> failedBefore = new LinkedHashSet<>();
        for (Check c : before)
            if ("test".equals(c.kind()) && !Boolean.TRUE.equals(c.ok())) {
                failedBefore.add(c.name());
                for (String f : c.failedNames()) failedBefore.add(f.replaceAll("\\(\\)$", ""));
            }
        Set<String> failedWithout = new LinkedHashSet<>();   // REC-274: fails without the change too
        for (Check c : sinceFirst) if (c.ctrl()) for (String f : c.failedNames()) failedWithout.add(f.replaceAll("\\(\\)$", ""));
        if (!latest.isEmpty()) {
            List<String> pass = latest.entrySet().stream().filter(Map.Entry::getValue).map(Map.Entry::getKey).toList();
            List<String> fail = latest.entrySet().stream().filter(e -> !e.getValue()).map(Map.Entry::getKey).toList();
            List<String> still = fail.stream().filter(failedBefore::contains).toList();
            List<String> asked = latest.keySet().stream().filter(t -> named(request, t)).toList();
            List<String> askedBad = asked.stream().filter(fail::contains).toList();
            if (!asked.isEmpty() && askedBad.isEmpty() && !fail.isEmpty())
                return new Result("REPORTED TESTS PASSED", String.join(", ", asked) + " passed in the latest run; also failed: " + String.join(", ", fail)
                        + (still.containsAll(fail) ? ", as before the change" : fail.stream().allMatch(f -> still.contains(f) || failedWithout.contains(f))
                        ? ", without the change too" : ""));
            if (!askedBad.isEmpty() && still.isEmpty()) return new Result("FAILED", String.join(", ", askedBad) + " fails after the change");
            if (!still.isEmpty()) return new Result("FAILED", String.join(", ", still) + " still fails after the change");
            if (pass.isEmpty()) return new Result("FAILED", "every test run after the change failed");
            if (fail.isEmpty()) return new Result("PASSED", (attempts > 1 ? "every test passed in its latest run after the last change, after "
                    + attempts + " attempts at a fix" : "every test run after the last change passed")
                    + (warnCtrl ? "; a test also passed without the fix, so it may not catch the problem" : ""));
            return new Result("MIXED", pass.size() + " of " + latest.size()
                    + " tests passed in their latest run after the change; failed: " + String.join(", ", fail));
        }
        boolean launchedBefore = before.stream().anyMatch(c -> "launch".equals(c.kind()));
        boolean launchedAfter = after.stream().anyMatch(c -> "launch".equals(c.kind()));
        boolean requests = after.stream().anyMatch(c -> "req".equals(c.kind()));
        boolean answered = after.stream().anyMatch(c -> "req".equals(c.kind()) && !Boolean.FALSE.equals(c.ok()));
        boolean debugger = after.stream().anyMatch(c -> "dbg".equals(c.kind()));
        if (launchedBefore && !launchedAfter && requests)
            return new Result("CHECKED THE OLD PROGRAM", "requests went to the program started before the change; it was not started again");
        List<String> how = new ArrayList<>();
        if (requests) how.add(answered ? "requests" : "requests that failed");
        if (launchedAfter) how.add("the program started again");
        if (debugger) how.add("the debugger");
        return new Result("CHECKED WITH NO TEST RESULT", "checked with " + (how.isEmpty() ? "a command without a test result" : String.join(" and ", how))
                + ", no test was run");
    }

    /** Whether the prompt names this test ({@code Class.method}) by its method. */
    private static boolean named(String request, String test) {
        Matcher m = Pattern.compile("^[\\w$]+\\.([A-Za-z_$][\\w$]{5,})$").matcher(test);
        return request != null && m.matches() && Pattern.compile("(^|[^\\w$])" + Pattern.quote(m.group(1)) + "(?![\\w$])").matcher(request).find();
    }

    /** The Markdown section, or "" without a change. */
    static String markdown(ActivityStore.Investigation inv) {
        State st = state(inv);
        if (st == null) return "";
        StringBuilder out = new StringBuilder("\n## Changes and validation (recorded)\n\n");
        out.append("**Result:** ").append(st.result().label()).append(" (").append(st.result().why())
                .append(")").append(also(st)).append(". Decided from the recorded test results, not from the agent's words.\n\n");
        out.append("- **Reproduce:** ").append(list(st.before().stream().filter(c -> "test".equals(c.kind()) || "req".equals(c.kind())).toList(),
                "nothing ran before the change")).append('\n');
        out.append("- **Find the cause:** ").append(list(st.before().stream().filter(c -> "dbg".equals(c.kind())).toList(),
                "no debugger use in this recording before the change")).append('\n');
        out.append("- **Change the code:** ");
        List<String> f = new ArrayList<>();
        st.files().forEach((file, ns) -> f.add("`" + file + "` " + (isTestFile(file) ? "TEST" : "CODE") + ", "
                + ns.size() + (ns.size() == 1 ? " edit" : " edits") + " (step" + (ns.size() == 1 ? " " : "s ") + join(ns) + ")"));
        out.append(String.join("; ", f)).append('\n');
        out.append("- **Validate:** ").append(list(st.sinceFirst(), "nothing checked after the change")).append('\n');
        return out.toString();
    }

    /** REC-223: the requests to the program after the last change, when tests decided the result. */
    private static String also(State st) {
        if (st.after().stream().noneMatch(c -> "test".equals(c.kind()))) return "";
        List<Integer> q = st.after().stream().filter(c -> "req".equals(c.kind()) && !Boolean.FALSE.equals(c.ok())).map(Check::n).toList();
        return q.isEmpty() ? "" : "; also checked with " + q.size() + (q.size() == 1 ? " request" : " requests")
                + " to the program after the change (step" + (q.size() == 1 ? " " : "s ") + join(q) + ")";
    }

    private static String list(List<Check> checks, String none) {
        if (checks.isEmpty()) return none;
        StringBuilder out = new StringBuilder();
        for (Check c : checks) out.append("\n  - ").append(c.name()).append(": ").append(c.out()).append(" (step ").append(c.n()).append(')');
        return out.toString();
    }

    private static String join(List<Integer> ns) {
        List<String> s = new ArrayList<>();
        for (Integer n : ns) s.add(String.valueOf(n));
        return String.join(", ", s);
    }

    private static String first(String... values) {
        for (String v : values) if (v != null && !v.isBlank() && !"null".equals(v.strip())) return v;
        return "";
    }

    private static String cut(String text, int max) {
        String one = text.replaceAll("\\s+", " ").strip();
        return one.length() <= max ? one : one.substring(0, max) + "...";
    }
}
