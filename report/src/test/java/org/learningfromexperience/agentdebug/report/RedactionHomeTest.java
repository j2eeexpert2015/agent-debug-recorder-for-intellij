package org.learningfromexperience.agentdebug.report;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** REC-226: the user's home folder is not written into an IntelliJ recording's report. */
class RedactionHomeTest {

    @Test
    @DisplayName("RH-1: the home folder as %USERPROFILE% with backslashes, in a JSON string, with forward slashes; as ~ in Git Bash form and on Linux or macOS; a longer name kept")
    void hideHome() {
        String home = "C:\\Users\\alice";
        assertEquals("%USERPROFILE%\\AppData\\x.log", Redaction.hideHome("C:\\Users\\alice\\AppData\\x.log", home));
        assertEquals("\"%USERPROFILE%\\\\AppData\"", Redaction.hideHome("\"C:\\\\Users\\\\alice\\\\AppData\"", home), "inside the report's JSON");
        assertEquals("%USERPROFILE%/x", Redaction.hideHome("c:/users/ALICE/x", home), "case ignored");
        assertEquals("~/tmp", Redaction.hideHome("/c/Users/alice/tmp", home), "Git Bash");
        assertEquals("C:\\Users\\alice2\\x", Redaction.hideHome("C:\\Users\\alice2\\x", home), "another user's folder");
        assertEquals("~/x /home/ayanb", Redaction.hideHome("/home/ayan/x /home/ayanb", "/home/ayan/"));
        assertEquals("text", Redaction.hideHome("text", null));
    }
}
