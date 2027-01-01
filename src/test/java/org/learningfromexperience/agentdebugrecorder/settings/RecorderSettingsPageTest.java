package org.learningfromexperience.agentdebugrecorder.settings;

import com.intellij.testFramework.fixtures.BasePlatformTestCase;
import com.intellij.util.ui.UIUtil;
import com.intellij.ui.components.JBLabel;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;

import javax.swing.JComponent;
import java.util.List;

/** SP-01 (REC-305): the settings page opens, every hint is on it, and a long hint has a width at which it wraps. */
public class RecorderSettingsPageTest extends BasePlatformTestCase {

    public void testEveryHintIsThereAndLongOnesWrap() {
        RecorderSettingsConfigurable page = new RecorderSettingsConfigurable(getProject());
        try {
            JComponent component = page.createComponent();
            assertNotNull(component);
            List<JBLabel> hints = UIUtil.findComponentsOfType(component, JBLabel.class).stream()
                    .filter(l -> l.getText() != null && l.getText().startsWith("<html><body><div")).toList();
            assertEquals(7, hints.size());
            for (JBLabel hint : hints) {
                String text = hint.getText().replaceAll("<[^>]+>", "");
                assertFalse(text, text.isBlank() || text.startsWith("!"));   // "!key!" is a missing text
                assertEquals(text, text.length() > 70, hint.getText().contains(" width="));
            }
            assertTrue(hints.get(0).getText().contains(
                    AgentDebugRecorderBundle.message("settings.recording.hint").substring(0, 30)));
        } finally {
            page.disposeUIResources();
        }
    }
}
