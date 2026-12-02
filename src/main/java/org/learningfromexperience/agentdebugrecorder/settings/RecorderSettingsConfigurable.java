package org.learningfromexperience.agentdebugrecorder.settings;

import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.ui.JBIntSpinner;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBLabel;
import com.intellij.util.ui.FormBuilder;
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
 * Settings | Tools | Agent Debug Recorder (v0.3-32, Ayan 2 Dec 11:04): the debugging skill's settings for this project,
 * with their defaults from {@link DebugSkill}. Saved in {@link ClaudeSetupState} (the project's workspace file). When
 * they change and this project has the recorder's unedited skill, Apply asks whether to update it now.
 */
public final class RecorderSettingsConfigurable implements Configurable {

    private final Project project;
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
        installSkill = new JBCheckBox(AgentDebugRecorderBundle.message("setup.dialog.skill"));
        minutes = new JBIntSpinner(DebugSkill.DEFAULT_MINUTES, DebugSkill.MIN_MINUTES, DebugSkill.MAX_MINUTES);
        buildFirst = new JBCheckBox(AgentDebugRecorderBundle.message("settings.build.first"));
        JButton defaults = new JButton(AgentDebugRecorderBundle.message("settings.defaults"));
        defaults.addActionListener(e -> {
            installSkill.setSelected(DebugSkill.DEFAULT_INSTALL);
            minutes.setNumber(DebugSkill.DEFAULT_MINUTES);
            buildFirst.setSelected(DebugSkill.DEFAULT_BUILD_FIRST);
        });
        reset();
        return FormBuilder.createFormBuilder()
                .addComponent(installSkill)
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.minutes"), minutes)
                .addComponent(wrapped(AgentDebugRecorderBundle.message("setup.dialog.minutes.hint")))
                .addComponent(buildFirst)
                .addComponent(wrapped(AgentDebugRecorderBundle.message("settings.note")))
                .addComponent(defaults)
                .addComponentFillVertically(new JPanel(), 0)
                .getPanel();
    }

    @Override
    public boolean isModified() {
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        return installSkill.isSelected() != state.installSkill() || minutes.getNumber() != state.launchWaitMinutes()
                || buildFirst.isSelected() != state.buildFirst();
    }

    @Override
    public void apply() {
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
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
        installSkill.setSelected(state.installSkill());
        minutes.setNumber(state.launchWaitMinutes());
        buildFirst.setSelected(state.buildFirst());
    }

    /** A small hint that wraps to the page's width (it ran past the edge, Ayan 2 Dec 12:47): the dialog's way. */
    private static JBLabel wrapped(String text) {
        return org.learningfromexperience.agentdebugrecorder.ui.WrappedLabel.of(text, true);
    }
}
