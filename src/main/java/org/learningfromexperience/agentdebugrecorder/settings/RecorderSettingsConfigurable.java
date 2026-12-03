package org.learningfromexperience.agentdebugrecorder.settings;

import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.ui.JBIntSpinner;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import com.intellij.ui.components.JBLabel;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.ui.TitledSeparator;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupFlow;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupState;
import org.learningfromexperience.agentdebugrecorder.setup.DebugSkill;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Settings | Tools | Agent Debug Recorder (v0.3-32, Ayan 2 Dec 11:04): recording on or off for this project (v0.3-40,
 * REC-95), and the debugging skill's settings for this project,
 * with their defaults from {@link DebugSkill}. Saved in {@link ClaudeSetupState} (the project's workspace file). When
 * they change and this project has the recorder's unedited skill, Apply asks whether to update it now.
 */
public final class RecorderSettingsConfigurable implements Configurable {

    private final Project project;
    private JBCheckBox recording;
    private JBCheckBox installSkill;
    private JBIntSpinner minutes;
    private JBCheckBox buildFirst;

    public RecorderSettingsConfigurable(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public @Nls String getDisplayName() {
        return AgentDebugRecorderBundle.message("settings.title");
    }

    @Override
    public @Nullable JComponent createComponent() {
        recording = new JBCheckBox(AgentDebugRecorderBundle.message("settings.recording"));
        installSkill = new JBCheckBox(AgentDebugRecorderBundle.message("settings.skill"));
        minutes = new JBIntSpinner(DebugSkill.DEFAULT_MINUTES, DebugSkill.MIN_MINUTES, DebugSkill.MAX_MINUTES);
        buildFirst = new JBCheckBox(AgentDebugRecorderBundle.message("settings.build.first"));
        JButton defaults = new JButton(AgentDebugRecorderBundle.message("settings.defaults"));
        defaults.addActionListener(e -> {
            installSkill.setSelected(DebugSkill.DEFAULT_INSTALL);
            minutes.setNumber(DebugSkill.DEFAULT_MINUTES);
            buildFirst.setSelected(DebugSkill.DEFAULT_BUILD_FIRST);
        });
        reset();
        // Short comments under their controls that wrap to the page's width, and titled sections (v0.3-40, Ayan
        // 3 Dec 15:28: the hints were cut off at the page's edge and too long).
        return FormBuilder.createFormBuilder()
                .addComponent(new TitledSeparator(AgentDebugRecorderBundle.message("settings.section.recording")))
                .addComponent(recording)
                .addComponent(comment("settings.recording.hint"), 0)
                .addComponent(new TitledSeparator(AgentDebugRecorderBundle.message("settings.section.skill")))
                .addComponent(installSkill)
                .addComponent(comment("settings.skill.hint"), 0)
                .addLabeledComponent(AgentDebugRecorderBundle.message("settings.minutes"), minutes)
                .addComponent(comment("settings.minutes.hint"), 0)
                .addComponent(buildFirst)
                .addComponent(comment("settings.build.first.hint"), 0)
                .addComponent(defaults)
                .addComponentFillVertically(new JPanel(), 0)
                .getPanel();
    }

    @Override
    public boolean isModified() {
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        return recording.isSelected() != state.recording()
                || installSkill.isSelected() != state.installSkill() || minutes.getNumber() != state.launchWaitMinutes()
                || buildFirst.isSelected() != state.buildFirst();
    }

    @Override
    public void apply() {
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        if (recording.isSelected() != state.recording())
            org.learningfromexperience.agentdebugrecorder.recording.RecorderService.getInstance(project).recordingOn(recording.isSelected());
        boolean skillChanged = minutes.getNumber() != state.launchWaitMinutes() || buildFirst.isSelected() != state.buildFirst();
        state.installSkill(installSkill.isSelected());
        state.launchWaitMinutes(minutes.getNumber());
        state.buildFirst(buildFirst.isSelected());
        if (skillChanged && state.installSkill() && Messages.showYesNoDialog(project,
                AgentDebugRecorderBundle.message("settings.update.question"), AgentDebugRecorderBundle.message("settings.title"),
                Messages.getQuestionIcon()) == Messages.YES)
            ClaudeSetupFlow.refreshSkill(project);
    }

    @Override
    public void reset() {
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        recording.setSelected(state.recording());
        installSkill.setSelected(state.installSkill());
        minutes.setNumber(state.launchWaitMinutes());
        buildFirst.setSelected(state.buildFirst());
    }

    /**
     * A short comment under its control, in IntelliJ's comment look (small, context-help gray), wrapping to the page's
     * width ({@link JBLabel#setAllowAutoWrapping}): a fixed-width label ran past the edge of a narrow page.
     */
    private static JComponent comment(String key) {
        JBLabel label = new JBLabel("<html>" + StringUtil.escapeXmlEntities(AgentDebugRecorderBundle.message(key)) + "</html>");
        label.setAllowAutoWrapping(true);
        label.setComponentStyle(UIUtil.ComponentStyle.SMALL);
        label.setForeground(UIUtil.getContextHelpForeground());
        label.setBorder(JBUI.Borders.empty(0, 24, 6, 0));   // JBUI.Borders scales for HiDPI itself
        return label;
    }
}
