package org.learningfromexperience.agentdebugrecorder.settings;

import com.intellij.openapi.options.Configurable;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.Messages;
import com.intellij.ui.JBIntSpinner;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBLabel;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBFont;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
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
import javax.swing.SwingConstants;
import javax.swing.plaf.LabelUI;

/**
 * Settings | Tools | Agent Debug Recorder (v0.3-32, Ayan 2 Dec 11:04): recording on or off for this project (v0.3-40,
 * REC-95), and the debugging skill's settings for this project,
 * with their defaults from {@link DebugSkill}. Saved in {@link ClaudeSetupState} (the project's workspace file). When
 * they change and this project has the recorder's unedited skill, Apply asks whether to update it now.
 */
public final class RecorderSettingsConfigurable implements Configurable {

    /** Characters a line of a comment has at most (JetBrains' UI guidelines: about 70). */
    private static final int COMMENT_CHARS = 70;

    private final Project project;
    private JBCheckBox recording;
    private JBCheckBox installSkill;
    private JBIntSpinner minutes;
    private JBIntSpinner readyMinutes;
    private JBIntSpinner fixAttempts;
    private JBCheckBox buildFirst;
    private JBCheckBox picture;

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
        readyMinutes = new JBIntSpinner(DebugSkill.DEFAULT_READY_MINUTES, DebugSkill.MIN_READY_MINUTES, DebugSkill.MAX_READY_MINUTES);
        fixAttempts = new JBIntSpinner(DebugSkill.DEFAULT_FIX_ATTEMPTS, DebugSkill.MIN_FIX_ATTEMPTS, DebugSkill.MAX_FIX_ATTEMPTS);
        buildFirst = new JBCheckBox(AgentDebugRecorderBundle.message("settings.build.first"));
        picture = new JBCheckBox(AgentDebugRecorderBundle.message("settings.picture"));
        JButton defaults = new JButton(AgentDebugRecorderBundle.message("settings.defaults"));
        defaults.addActionListener(e -> {
            installSkill.setSelected(DebugSkill.DEFAULT_INSTALL);
            minutes.setNumber(DebugSkill.DEFAULT_MINUTES);
            readyMinutes.setNumber(DebugSkill.DEFAULT_READY_MINUTES);
            fixAttempts.setNumber(DebugSkill.DEFAULT_FIX_ATTEMPTS);
            buildFirst.setSelected(DebugSkill.DEFAULT_BUILD_FIRST);
            picture.setSelected(DebugSkill.DEFAULT_PICTURE);
        });
        reset();
        // Short comments under their controls that wrap to the page's width, and titled sections (v0.3-40, Ayan
        // 3 Dec 15:28: the hints were cut off at the page's edge and too long).
        return FormBuilder.createFormBuilder()
                .addComponent(new TitledSeparator(AgentDebugRecorderBundle.message("settings.section.recording")))
                .addComponent(recording)
                .addComponent(comment("settings.recording.hint"), 0)
                .addComponent(new TitledSeparator(AgentDebugRecorderBundle.message("settings.section.report")))
                .addComponent(picture)
                .addComponent(comment("settings.picture.hint"), 0)
                .addComponent(new TitledSeparator(AgentDebugRecorderBundle.message("settings.section.skill")))
                .addComponent(installSkill)
                .addComponent(comment("settings.skill.hint"), 0)
                .addLabeledComponent(AgentDebugRecorderBundle.message("settings.minutes"), minutes)
                .addComponent(comment("settings.minutes.hint"), 0)
                .addLabeledComponent(AgentDebugRecorderBundle.message("settings.ready.minutes"), readyMinutes)
                .addComponent(comment("settings.ready.minutes.hint"), 0)
                .addLabeledComponent(AgentDebugRecorderBundle.message("settings.fix.attempts"), fixAttempts)
                .addComponent(comment("settings.fix.attempts.hint"), 0)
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
                || readyMinutes.getNumber() != state.readyWaitMinutes() || fixAttempts.getNumber() != state.fixAttempts()
                || buildFirst.isSelected() != state.buildFirst() || picture.isSelected() != state.conclusionPicture();
    }

    @Override
    public void apply() {
        ClaudeSetupState state = ClaudeSetupState.getInstance(project);
        if (recording.isSelected() != state.recording())
            org.learningfromexperience.agentdebugrecorder.recording.RecorderService.getInstance(project).recordingOn(recording.isSelected());
        boolean skillChanged = minutes.getNumber() != state.launchWaitMinutes() || readyMinutes.getNumber() != state.readyWaitMinutes()
                || fixAttempts.getNumber() != state.fixAttempts() || buildFirst.isSelected() != state.buildFirst()
                || picture.isSelected() != state.conclusionPicture();
        state.installSkill(installSkill.isSelected());
        state.launchWaitMinutes(minutes.getNumber());
        state.readyWaitMinutes(readyMinutes.getNumber());
        state.fixAttempts(fixAttempts.getNumber());
        state.buildFirst(buildFirst.isSelected());
        state.conclusionPicture(picture.isSelected());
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
        readyMinutes.setNumber(state.readyWaitMinutes());
        fixAttempts.setNumber(state.fixAttempts());
        buildFirst.setSelected(state.buildFirst());
        picture.setSelected(state.conclusionPicture());
    }

    /**
     * A comment under its control: IntelliJ's help text font and colour, wrapped at {@link #COMMENT_CHARS} characters a
     * line, as JetBrains' guidelines ask. An auto-wrapping label alone took its whole text's width in this form, so the
     * ready-wait hint was cut off at the page's edge ("never with a fixed", Ayan, 5 Dec 12:34). Made here since 0.5.20
     * (REC-305), with the same settings as the platform's ComponentPanelBuilder, which is deprecated.
     */
    private static JComponent comment(String key) {
        String text = StringUtil.escapeXmlEntities(AgentDebugRecorderBundle.message(key));
        JBLabel label = new JBLabel("") {
            @Override
            public void setUI(LabelUI ui) {   // also when the theme changes while the page is open
                super.setUI(ui);
                setFont(JBFont.medium());
            }
        };
        label.setForeground(UIUtil.getContextHelpForeground());
        label.setCopyable(true).setAllowAutoWrapping(true);
        label.setVerticalTextPosition(SwingConstants.TOP);
        label.setFocusable(false);
        String size = text.length() <= COMMENT_CHARS ? ""
                : " width=\"" + label.getFontMetrics(label.getFont()).stringWidth(text.substring(0, COMMENT_CHARS)) + "\"";
        label.setText("<html><body><div" + size + ">" + text + "</div></body></html>");
        label.setBorder(JBUI.Borders.empty(0, 24, 6, 0));   // JBUI.Borders scales for HiDPI itself
        return label;
    }
}
