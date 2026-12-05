package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.ValidationInfo;
import com.intellij.ui.DocumentAdapter;
import com.intellij.ui.JBIntSpinner;
import com.intellij.ui.components.JBCheckBox;
import com.intellij.ui.components.JBLabel;
import com.intellij.ui.components.JBScrollPane;
import com.intellij.ui.components.JBTextArea;
import com.intellij.ui.components.JBTextField;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.hooks.HookConfig;
import org.learningfromexperience.agentdebugrecorder.hooks.HookProtocol;
import org.learningfromexperience.agentdebugrecorder.ui.WrappedLabel;

import javax.swing.JComponent;
import javax.swing.event.DocumentEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * The Set Up Agent Recording (Claude Code) dialog: where the hooks go, the MCP server name, what git does, the debugging skill and how
 * long it lets Claude wait for a slow debug launch (v0.3-32), and exactly what changes (never the token). No file work here; the preview was read before and the change is written after, both in
 * background tasks ({@link ClaudeSetupFlow}).
 */
final class ClaudeSetupDialog extends DialogWrapper {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final ClaudeSetupService.Preview preview;
    private final JBTextField server = new JBTextField();
    private final JBLabel state = new JBLabel();
    private final JBTextArea changes = new JBTextArea(9, 70);
    private final String lastHookText;
    private ClaudeHookSettings.Plan plan;
    private DebugSkill.Plan skillPlan;
    private final JBCheckBox installSkill = new JBCheckBox(AgentDebugRecorderBundle.message("setup.dialog.skill"));
    private final JBIntSpinner minutes = new JBIntSpinner(DebugSkill.DEFAULT_MINUTES, DebugSkill.MIN_MINUTES, DebugSkill.MAX_MINUTES);
    private final JBIntSpinner readyMinutes = new JBIntSpinner(DebugSkill.DEFAULT_READY_MINUTES,
            DebugSkill.MIN_READY_MINUTES, DebugSkill.MAX_READY_MINUTES);
    private final boolean buildFirst;

    ClaudeSetupDialog(@NotNull Project project, @NotNull ClaudeSetupService.Preview preview, @NotNull String serverName,
                      @Nullable Instant lastHook) {
        super(project);
        this.preview = preview;
        ClaudeSetupState saved = ClaudeSetupState.getInstance(project);
        this.buildFirst = saved.buildFirst();
        installSkill.setSelected(saved.installSkill());
        minutes.setNumber(saved.launchWaitMinutes());
        readyMinutes.setNumber(saved.readyWaitMinutes());
        installSkill.addActionListener(e -> {
            minutes.setEnabled(installSkill.isSelected());
            readyMinutes.setEnabled(installSkill.isSelected());
            refresh();
        });
        minutes.addChangeListener(e -> refresh());
        readyMinutes.addChangeListener(e -> refresh());
        minutes.setEnabled(installSkill.isSelected());
        readyMinutes.setEnabled(installSkill.isSelected());
        setTitle(AgentDebugRecorderBundle.message("setup.dialog.title"));
        setOKButtonText(AgentDebugRecorderBundle.message("setup.dialog.ok"));
        server.setText(serverName);
        server.getDocument().addDocumentListener(new DocumentAdapter() {
            @Override
            protected void textChanged(@NotNull DocumentEvent e) {
                refresh();
            }
        });
        changes.setEditable(false);
        changes.setLineWrap(true);
        changes.setWrapStyleWord(true);
        lastHookText = lastHook == null ? AgentDebugRecorderBundle.message("setup.dialog.last.hook.none")
                : AgentDebugRecorderBundle.message("setup.dialog.last.hook.at", TIME.format(lastHook));
        refresh();
        init();
        initValidation();
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JBLabel serverHint = new JBLabel(AgentDebugRecorderBundle.message("setup.dialog.server.hint"));
        serverHint.setComponentStyle(UIUtil.ComponentStyle.SMALL);
        JBLabel intro = wrapped(AgentDebugRecorderBundle.message("setup.dialog.intro"), false);
        intro.setBorder(JBUI.Borders.emptyBottom(8));   // space before "Project folder:" (Ayan's screenshot, 2 Dec 13:51)
        return FormBuilder.createFormBuilder()
                .addComponent(intro)
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.folder"),
                        new JBLabel(AgentDebugRecorderBundle.message("setup.dialog.folder.value", preview.root().toString())))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.file"),
                        new JBLabel(preview.file().toString()))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.server"), server)
                .addComponentToRightColumn(serverHint)
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.git"), new JBLabel(gitText()))
                .addComponent(installSkill)
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.minutes"), minutes)
                .addComponentToRightColumn(wrapped(AgentDebugRecorderBundle.message("setup.dialog.minutes.hint"), true))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.ready.minutes"), readyMinutes)
                .addComponentToRightColumn(wrapped(AgentDebugRecorderBundle.message("setup.dialog.ready.minutes.hint"), true))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.receiver"),
                        new JBLabel(AgentDebugRecorderBundle.message("setup.dialog.receiver.value",
                                HookProtocol.HOST + ":" + preview.port())))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.last.hook"), new JBLabel(lastHookText))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.state"), state)
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.changes"), new JBScrollPane(changes), true)
                .getPanel();
    }

    @Override
    protected @Nullable ValidationInfo doValidate() {
        if (!HookConfig.validServerName(server.getText().strip()))
            return new ValidationInfo(AgentDebugRecorderBundle.message("setup.dialog.server.invalid"), server);
        if (plan != null && plan.problem() != null)
            return new ValidationInfo(AgentDebugRecorderBundle.message("setup.dialog.file.invalid", plan.problem()));
        return null;
    }

    /** The server name as entered (valid when OK was pressed). */
    @NotNull String serverName() {
        return server.getText().strip();
    }

    boolean installSkill() {
        return installSkill.isSelected();
    }

    int launchWaitMinutes() {
        return minutes.getNumber();
    }

    int readyWaitMinutes() {
        return readyMinutes.getNumber();
    }

    /** What happens with the debugging skill for the choices as made. */
    @NotNull DebugSkill.Plan skillPlan() {
        refresh();
        return skillPlan;
    }

    /** Wrapped text (see {@link WrappedLabel}). */
    static JBLabel wrapped(String text, boolean small) {
        return WrappedLabel.of(text, small);
    }

    /** The plan for the server name as entered. */
    @NotNull ClaudeHookSettings.Plan plan() {
        refresh();
        return plan;
    }

    private void refresh() {
        String name = server.getText().strip();
        if (!HookConfig.validServerName(name)) {
            changes.setText("");
            return;
        }
        plan = ClaudeSetupService.plan(preview, name);
        skillPlan = ClaudeSetupService.skillPlan(preview, installSkill.isSelected(),
                DebugSkill.render(minutes.getNumber(), readyMinutes.getNumber(), buildFirst, name));
        state.setText(stateText(plan.before()));
        // two files now: say which each line is about (Ayan, 2 Dec 12:48)
        java.util.List<String> all = new java.util.ArrayList<>();
        for (String c : plan.changes()) all.add("Hooks (settings.local.json): " + c);
        all.add("Skill: " + skillPlan.change());
        changes.setText(plan.problem() != null ? plan.problem() : "• " + String.join("\n• ", all));
        changes.setCaretPosition(0);
        changes.setBorder(JBUI.Borders.empty(4));
    }

    private static String stateText(ClaudeHookSettings.State before) {
        return switch (before) {
            case NOT_CONFIGURED -> AgentDebugRecorderBundle.message("setup.state.not.configured");
            case CONFIGURED -> AgentDebugRecorderBundle.message("setup.state.configured");
            case NEEDS_UPDATE -> AgentDebugRecorderBundle.message("setup.state.needs.update");
            case INVALID -> AgentDebugRecorderBundle.message("setup.state.invalid");
        };
    }

    private String gitText() {
        return switch (preview.exclude()) {
            case NO_REPOSITORY -> AgentDebugRecorderBundle.message("setup.git.no.repository");
            case ALREADY_LISTED -> AgentDebugRecorderBundle.message("setup.git.listed");
            case WILL_ADD -> AgentDebugRecorderBundle.message("setup.git.will.add");
            case CANNOT_ADD -> AgentDebugRecorderBundle.message("setup.git.cannot.add");
        };
    }
}
