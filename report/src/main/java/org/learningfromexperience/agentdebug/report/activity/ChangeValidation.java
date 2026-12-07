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
            "(^|[\\s;&|(])(\\./|\\.\\\\)?(mvnw?|gradlew?)(\\.cmd|\\.bat)?\\b[^|;&]*\\b(test|verify|check)\\b");
    private static final Pattern REQUEST = Pattern.compile(
            "(^|[\\s;&|(])(curl|wget|http|Invoke-WebRequest|Invoke-RestMethod|iwr|irm)(\\.exe)?\\s", Pattern.CASE_INSENSITIVE);
    private static final Pattern URL = Pattern.compile("https?://[^\\s'\"`()|;&]+");
    private static final Pattern METHOD = Pattern.compile("(?:-X|--request|-Method)\\s+['\"]?(\\w+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern FAILED_TEST = Pattern.compile("^Failed: (.+?)(: |$)");
    private static final Pattern HTTP_STATUS = Pattern.compile("HTTP/[\\d.]+\\s+(\\d{3})");

    /** One check: its step number (1 = first recorded step), kind, what was checked, passed or not (null: no verdict). */
    record Check(int n, String kind, String name, Boolean ok, String out) {
    }

    /** The result: the label shown and why. */
    record Result(String label, String why) {
    }

    private ChangeValidation() {
    }

    static boolean isTestFile(String path) {
        return path != null && (path.matches("(?s).*[\\\\/]src[\\\\/]test[\\\\/].*") || path.matches("(?s).*(Test|Tests|IT)\\.(java|kt)$"));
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
            boolean failed = counts != null && !counts.contains("failed=0");
            List<String> names = new ArrayList<>();
            for (String l : d.reader()) {
                Matcher f = FAILED_TEST.matcher(l == null ? "" : l);
                if (f.find()) names.add(f.group(1));
            }
            return new Check(n, "test", m.group(1), "OK".equals(s.status()) && !failed,
                    m.group(2) + (names.isEmpty() ? "" : " \u00b7 failed: " + String.join(", ", names)));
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
            String cmd = first(ActivityKinds.block(d.reader(), "command"), t.replaceFirst("^(Shell|PowerShell|Monitor)(: | command$)", ""));
            if (SHELL_TEST.matcher(cmd).find())
                return new Check(n, "test", cut(cmd, 80), "OK".equals(s.status()), "OK".equals(s.status()) ? "passed" : "failed");
            if (REQUEST.matcher(cmd).find()) {
                Matcher u = URL.matcher(cmd), mm = METHOD.matcher(cmd);
                String method = mm.find() ? mm.group(1).toUpperCase(java.util.Locale.ROOT)
                        : cmd.matches("(?s).*\\s(-d|--data|--data-raw|-Body)\\b.*") ? "POST" : "GET";
                String stdout = first(ActivityKinds.block(d.reader(), "stdout"), "");
                Matcher hs = HTTP_STATUS.matcher(stdout);
                String firstLine = stdout.lines().map(String::strip).filter(l -> !l.isEmpty()).findFirst().orElse("");
                String out = !"OK".equals(s.status()) ? "failed" : ActivityKinds.block(d.reader(), "backgroundTaskId") != null
                        ? "sent in the background" : hs.find() ? "HTTP " + hs.group(1) : firstLine.isEmpty() ? "no output" : cut(firstLine, 60);
                String name = u.find() ? method + " " + u.group().replaceFirst("^https?://(localhost|127\\.0\\.0\\.1)", "") : cut(cmd, 80);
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
        for (int i = 0; i < steps.size(); i++) {
            ActivityStore.Step s = steps.get(i);
            int n = base + i + 1;
            if (ActivityKinds.EDIT.equals(ActivityKinds.kind(s)) && "OK".equals(s.status())) {
                ReportFormat.Details d = ReportFormat.split(s.details());
                String path = first(ActivityKinds.block(d.reader(), "file_path"), ActivityKinds.line(d.technical(), "Changed: "), s.title());
                files.computeIfAbsent(path.replaceAll("^.*[\\\\/]", ""), k -> new ArrayList<>()).add(n);
                all.add(n);
                if (!isTestFile(path)) code.add(n);
                continue;
            }
            Check c = check(n, s, ijTests);
            if (c != null) checks.add(c);
        }
        if (all.isEmpty()) return null;
        // the change under validation is the change to the code; a test written first is how the agent checks it
        List<Integer> ce = code.isEmpty() ? all : code;
        int first = ce.get(0), last = ce.get(ce.size() - 1);
        List<Check> before = checks.stream().filter(c -> c.n() < first).toList();
        List<Check> after = checks.stream().filter(c -> c.n() > last).toList();
        List<Check> sinceFirst = checks.stream().filter(c -> c.n() > first).toList();
        return new State(files, first, last, before, after, sinceFirst, result(before, after, sinceFirst));
    }

    /** The result rule agreed on 7 Dec (claude/fix-and-verify-t4-findings.md), as the page applies it. */
    static Result result(List<Check> before, List<Check> after, List<Check> sinceFirst) {
        if (sinceFirst.stream().allMatch(c -> "build".equals(c.kind())))
            return new Result("NOT VALIDATED", "nothing was run or checked after the change");
        if (after.stream().allMatch(c -> "build".equals(c.kind())))
            return new Result("CHANGED AGAIN AFTER THE LAST CHECK", "the code changed after the last check, so nothing checked the final code");
        Map<String, Check> latest = new LinkedHashMap<>();
        for (Check c : after) if ("test".equals(c.kind())) latest.put(c.name(), c);
        Set<String> failedBefore = new LinkedHashSet<>();
        for (Check c : before) if ("test".equals(c.kind()) && !Boolean.TRUE.equals(c.ok())) failedBefore.add(c.name());
        if (!latest.isEmpty()) {
            List<Check> tests = new ArrayList<>(latest.values());
            List<String> pass = tests.stream().filter(c -> Boolean.TRUE.equals(c.ok())).map(Check::name).toList();
            List<String> fail = tests.stream().filter(c -> !Boolean.TRUE.equals(c.ok())).map(Check::name).toList();
            List<String> still = fail.stream().filter(failedBefore::contains).toList();
            if (!still.isEmpty()) return new Result("FAILED", String.join(", ", still) + " still fails after the change");
            if (pass.isEmpty()) return new Result("FAILED", "every test run after the change failed");
            if (fail.isEmpty()) return new Result("PASSED", "every test run after the last change passed");
            return new Result("MIXED", pass.size() + " of " + tests.size()
                    + " tests passed in their latest run after the change; failed: " + String.join(", ", fail));
        }
        boolean launchedBefore = before.stream().anyMatch(c -> "launch".equals(c.kind()));
        boolean launchedAfter = after.stream().anyMatch(c -> "launch".equals(c.kind()));
        boolean requests = after.stream().anyMatch(c -> "req".equals(c.kind()));
        boolean debugger = after.stream().anyMatch(c -> "dbg".equals(c.kind()));
        if (launchedBefore && !launchedAfter && requests)
            return new Result("CHECKED THE OLD PROGRAM", "requests went to the program started before the change; it was not started again");
        return new Result("CHECKED WITH NO TEST RESULT", "checked with " + (requests ? "requests" : "") + (requests && debugger ? " and " : "")
                + (debugger ? "the debugger" : "") + ", no test was run");
    }

    /** The Markdown section, or "" without a change. */
    static String markdown(ActivityStore.Investigation inv) {
        State st = state(inv);
        if (st == null) return "";
        StringBuilder out = new StringBuilder("\n## Changes and validation (recorded)\n\n");
        out.append("**Result:** ").append(st.result().label()).append(" (").append(st.result().why())
                .append("). Decided from the recorded test results, not from the agent's words.\n\n");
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
