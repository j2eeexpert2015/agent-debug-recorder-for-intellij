package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.ValidationInfo;
import com.intellij.ui.DocumentAdapter;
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

import javax.swing.JComponent;
import javax.swing.event.DocumentEvent;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * The Set Up Claude Code dialog: where the hooks go, the MCP server name, what git does, and exactly what changes in
 * the file (never the token). No file work here; the preview was read before and the change is written after, both in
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

    ClaudeSetupDialog(@NotNull Project project, @NotNull ClaudeSetupService.Preview preview, @NotNull String serverName,
                      @Nullable Instant lastHook) {
        super(project);
        this.preview = preview;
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
        return FormBuilder.createFormBuilder()
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.folder"),
                        new JBLabel(AgentDebugRecorderBundle.message("setup.dialog.folder.value", preview.root().toString())))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.file"),
                        new JBLabel(preview.file().toString()))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.server"), server)
                .addComponentToRightColumn(serverHint)
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.git"), new JBLabel(gitText()))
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
        state.setText(stateText(plan.before()));
        changes.setText(plan.problem() != null ? plan.problem() : "• " + String.join("\n• ", plan.changes()));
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
