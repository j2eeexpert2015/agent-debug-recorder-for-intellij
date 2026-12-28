package org.learningfromexperience.agentdebugrecorder.recording;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Source files a shell command writes")
class ShellWritesTest {

    private static final String REGISTRY = "cd /c/work/shop/src/main/java/demo && cat > Registry.java <<'EOF'\n"
            + "class Registry {\n    Map<String, Long> ids; // \"a > Other.java\n    // tee Fake.java\n}\nEOF\ngit diff --stat";

    @Test
    @DisplayName("SW-1 (REC-292): redirection with a here-document, tee, sed -i, perl -i and PowerShell's cmdlets name the file they write")
    void written() {
        assertEquals(List.of("Registry.java"), ShellWrites.files(REGISTRY));
        assertEquals(List.of("A.java", "B.java"), ShellWrites.files("cat > src/A.java <<EOF\nx\nEOF\ncat >> \"src/my dir/B.java\" <<-'END'\ny\n  END\n"));
        assertEquals(List.of("Order.java"), ShellWrites.files("sed -i 's/a > b/c/g' shop/Order.java && ./mvnw -q test"));
        assertEquals(List.of("Order.java"), ShellWrites.files("perl -0pi -e 's/a/b/' Order.java"));
        assertEquals(List.of("application.yml"), ShellWrites.files("echo 'a: 1' | tee -a src/main/resources/application.yml"));
        assertEquals(List.of("A.kt"), ShellWrites.files("$t | Set-Content -Path src\\A.kt -Encoding utf8"));
    }

    @Test
    @DisplayName("SW-2 (REC-292): output to a log, a temp or build folder or a variable, text in quotes, reading, and putting an older version back are no change")
    void notWritten() {
        for (String c : List.of("./mvnw test > build.log 2>&1", "cat > /tmp/s/A.java <<EOF\nx\nEOF", "cd /tmp/x && cat > A.java <<EOF\nx\nEOF",
                "cat > ~/scratch/A.java <<'EOF'\nx\nEOF", "cat > $F/A.java <<EOF\nx\nEOF", "grep -n '<a>\\|> B.java' pom.xml | head", "sed -n 1,80p Order.java",
                "cat Order.java 2>/dev/null", "mvn help:effective-pom > target/pom.xml", "git show HEAD:A.java > A.java && mvn test", "curl -s localhost:8080 > r.json",
                "echo \"unclosed > A.java", "cat <<EOF", "", ">"))
            assertEquals(List.of(), ShellWrites.files(c), c);
    }

    @Test
    @DisplayName("SW-3 (REC-292): the step names the file as changed, only when the command succeeded, and Claude Code's own note comes first")
    void inTheStep() {
        ToolName bash = ToolName.of("Bash");
        Map<String, Object> in = Map.of("command", REGISTRY);
        List<String> ok = Steps.toolDetails(bash, in, Map.of("stdout", "1 file changed"), null, false, "Claude Code");
        assertTrue(ok.contains("Changed: Registry.java"), ok.toString());
        assertTrue(ok.contains("Changed files (written by the command, read from its text): Registry.java"), ok.toString());
        assertFalse(Steps.toolDetails(bash, in, null, "Exit code 1", false, "Claude Code").toString().contains("Changed: "));
        List<String> noted = Steps.toolDetails(bash, in, "[This command modified 1 file you've previously read: demo\\Registry.java. Call Read before editing.]",
                null, false, "Claude Code");
        assertEquals(1, noted.stream().filter(l -> l.startsWith("Changed files ")).count(), noted.toString());
        assertFalse(Steps.toolDetails(ToolName.of("Read"), Map.of("file_path", "A.java", "command", REGISTRY), "x", null, false, "Claude Code").toString().contains("Changed: "));
    }
}
