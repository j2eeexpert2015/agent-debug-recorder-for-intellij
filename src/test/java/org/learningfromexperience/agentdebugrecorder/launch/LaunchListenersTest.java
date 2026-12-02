package org.learningfromexperience.agentdebugrecorder.launch;

import com.intellij.task.ProjectTask;
import com.intellij.task.ProjectTaskContext;
import com.intellij.task.ProjectTaskListener;
import com.intellij.task.ProjectTaskManager;
import com.intellij.task.ProjectTaskState;
import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebug.report.activity.ActivityStore;
import org.learningfromexperience.agentdebugrecorder.hooks.HookEvents;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;

import java.nio.file.Files;
import java.util.function.BiPredicate;

/**
 * R-25 (v0.3-31): the listeners in plugin.xml reach the recorder through IntelliJ's real message bus. A build is
 * published on {@code ProjectTaskListener.TOPIC} the way IntelliJ's project task manager does; with no launch waiting it
 * is a "Project build". (A real Before launch build needs a run configuration and IntelliJ's compile step, which the
 * test framework skips; its linking is covered by LaunchActivityTrackerTest and RecorderServiceTest R-23.)
 */
public class LaunchListenersTest extends BasePlatformTestCase {

    public void testBuildEventsFromTheMessageBus() throws Exception {
        RecorderService recorder = RecorderService.getInstance(getProject());
        recorder.resetForTest();
        recorder.useReportFolder(Files.createTempDirectory("agent-debug-recorder-test"));
        String prompt = "{\"hook_event_name\":\"UserPromptSubmit\",\"session_id\":\"s1\",\"prompt\":\"Build it.\"}";
        recorder.hook(prompt, HookEvents.parse(prompt));

        ProjectTaskContext context = new ProjectTaskContext();
        ProjectTaskListener publisher = getProject().getMessageBus().syncPublisher(ProjectTaskListener.TOPIC);
        publisher.started(context);
        publisher.finished(new ProjectTaskManager.Result() {
            @Override
            public @NotNull ProjectTaskContext getContext() {
                return context;
            }

            @Override
            public boolean isAborted() {
                return false;
            }

            @Override
            public boolean hasErrors() {
                return true;
            }

            @Override
            public boolean anyTaskMatches(@NotNull BiPredicate<? super ProjectTask, ? super ProjectTaskState> predicate) {
                return false;
            }
        });
        recorder.awaitRecorded();

        ActivityStore.Investigation investigation = recorder.store().current();
        assertNotNull(investigation);
        ActivityStore.Step build = investigation.steps().stream().filter(s -> s.title().equals("Project build")).findFirst().orElseThrow();
        assertEquals("FAILED", build.status());
        assertTrue(build.details().get(0), build.details().get(0).startsWith("Build finished with errors."));
        recorder.resetForTest();
    }
}
