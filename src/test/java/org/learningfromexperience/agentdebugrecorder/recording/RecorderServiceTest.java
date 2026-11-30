package org.learningfromexperience.agentdebugrecorder.recording;

import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvents;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * The recorder inside a light test project: debugger and hook input become one investigation, which the live view's
 * store shows and the report writer writes as HTML.
 */
public class RecorderServiceTest extends BasePlatformTestCase {

    public void testDebuggerAndHookEventsBecomeOneInvestigationWithReport() throws Exception {
        Path folder = Files.createTempDirectory("agent-debug-recorder-test");
        RecorderService recorder = RecorderService.getInstance(getProject());
        recorder.useReportFolder(folder);

        String prompt = "{\"hook_event_name\":\"UserPromptSubmit\",\"prompt\":\"Why is the total wrong?\"}";
        recorder.hook(prompt, HookEvents.parse(prompt));
        recorder.sessionStarted("OrdersApplication");
        recorder.paused("OrdersApplication", "OrderService.java", 24,
                "quote:24, OrderService (com.example.orders)", "\"main\"@1");
        String call = "{\"hook_event_name\":\"PostToolUse\",\"tool_name\":\"mcp__idea__xdebug_resume\","
                + "\"tool_input\":{},\"tool_response\":\"resumed\"}";
        recorder.hook(call, HookEvents.parse(call));
        recorder.sessionStopped("OrdersApplication");
        recorder.finishByUser();
        recorder.awaitRecorded();

        ActivityStore.Investigation investigation = recorder.store().current();
        assertNotNull(investigation);
        assertTrue(investigation.finished());
        assertEquals("Why is the total wrong?", investigation.request());
        assertTrue(investigation.steps().stream().anyMatch(s -> s.title().equals("Paused at OrderService.quote:24")));
        assertTrue(investigation.steps().stream().anyMatch(s -> s.title().startsWith("xdebug_resume")));

        try (Stream<Path> files = Files.list(folder)) {
            assertTrue(files.anyMatch(f -> f.getFileName().toString().startsWith("OrdersApplication-v")));
        }
        try (Stream<Path> files = Files.list(folder.resolve("capture"))) {
            assertEquals(1, files.count());
        }
    }
}
