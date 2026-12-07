package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.icons.AllIcons;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.ui.components.JBLabel;
import com.intellij.util.ui.FormBuilder;
import com.intellij.util.ui.JBUI;
import com.intellij.util.ui.UIUtil;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;
import org.learningfromexperience.agentdebugrecorder.ui.WrappedLabel;

import javax.swing.Action;
import javax.swing.Icon;
import javax.swing.JComponent;
import java.nio.file.Path;

/**
 * The Check Agent Recording Setup (Claude Code) dialog (REC-124): the verdict, one line each for IntelliJ IDEA's MCP server (B9), the hooks, the debugging
 * skill, the private token and the last contact, and the project folder. It changes nothing; when something can be
 * updated, its button opens Set Up Agent Recording, which shows the exact change before writing.
 */
final class SetupCheckDialog extends DialogWrapper {

    private final SetupCheck.Result result;
    private final Path root;

    SetupCheckDialog(@NotNull Project project, @NotNull SetupCheck.Result result, @NotNull Path root) {
        super(project);
        this.result = result;
        this.root = root;
        setTitle(AgentDebugRecorderBundle.message("check.dialog.title"));
        if (result.update()) {
            setOKButtonText(AgentDebugRecorderBundle.message("setup.port.changed.action"));
            setCancelButtonText(AgentDebugRecorderBundle.message("check.dialog.close"));
        } else {
            setOKButtonText(AgentDebugRecorderBundle.message("check.dialog.close"));
        }
        init();
    }

    static Icon icon(SetupCheck.Level level) {
        return switch (level) {
            case OK -> AllIcons.General.InspectionsOK;
            case WARN -> AllIcons.General.BalloonWarning;
            case BAD -> AllIcons.General.BalloonError;
            case INFO -> AllIcons.General.BalloonInformation;
        };
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JBLabel verdict = new JBLabel(result.verdict(), icon(result.level()), JBLabel.LEFT);
        verdict.setFont(JBUI.Fonts.label().asBold());
        verdict.setBorder(JBUI.Borders.emptyBottom(8));
        FormBuilder form = FormBuilder.createFormBuilder().addComponent(verdict);
        for (SetupCheck.Row row : result.rows()) {
            JBLabel name = new JBLabel(row.name(), icon(row.level()), JBLabel.LEFT);
            name.setFont(JBUI.Fonts.label().asBold());
            form.addLabeledComponent(name, WrappedLabel.of(row.text(), false), 4, false);
        }
        JBLabel note = WrappedLabel.of(AgentDebugRecorderBundle.message("check.dialog.note", root.toString()), true);
        note.setForeground(UIUtil.getContextHelpForeground());
        note.setBorder(JBUI.Borders.emptyTop(10));
        return form.addComponent(note).getPanel();
    }

    @Override
    protected Action @NotNull [] createActions() {
        return result.update() ? new Action[]{getOKAction(), getCancelAction()} : new Action[]{getOKAction()};
    }

    /** True when the user asked for Set Up (the OK button reads "Update Agent Recording Setup…"). */
    boolean wantsUpdate() {
        return result.update() && isOK();
    }
}
