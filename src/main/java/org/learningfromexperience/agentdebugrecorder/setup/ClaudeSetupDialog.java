package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.icons.AllIcons;
import com.intellij.ide.util.PropertiesComponent;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.ui.DialogWrapper;
import com.intellij.openapi.ui.ValidationInfo;
import com.intellij.ui.DocumentAdapter;
import com.intellij.ui.JBIntSpinner;
import com.intellij.ui.TitledSeparator;
import com.intellij.ui.components.ActionLink;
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

import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.event.DocumentEvent;
import java.awt.event.ActionListener;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * The Set Up Agent Recording (Claude Code) dialog. Since REC-130 (Ayan 6 Dec 2026: "in setup do we really need to show such
 * details?", then "Options should be expanded"; mockup mockup-setup-dialog-simpler): the project folder, a three-line
 * "Set Up will:" summary ({@link SetupSummary}), the skill checkbox, the Options (MCP server name, the two waits, the
 * recorder's port and the last hook; always shown) and the exact list of changes, folded (open or closed as last left).
 * The same choices and the same changes as before; never the token. No file work here; the preview was read before and
 * the change is written after, both in background tasks ({@link ClaudeSetupFlow}).
 */
final class ClaudeSetupDialog extends DialogWrapper {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());
    /** Whether Exact changes was left open (application-wide, like other dialog layout choices). */
    private static final String EXACT_OPEN = "AgentDebugRecorder.setup.exactChanges.open";

    private final ClaudeSetupService.Preview preview;
    private final JBTextField server = new JBTextField();
    private final JPanel summary = new JPanel();
    private final JBTextArea changes = new JBTextArea(9, 70);
    private final JBScrollPane changesPane = new JBScrollPane(changes);
    private final ActionLink exactLink;
    private final String lastHookText;
    private ClaudeHookSettings.Plan plan;
    private DebugSkill.Plan skillPlan;
    private int changeCount;
    /** fix3b: Set Up would write nothing (see {@link SetupSummary#nothingToChange}). */
    private boolean nothing;
    private final JBCheckBox installSkill = new JBCheckBox(AgentDebugRecorderBundle.message("setup.dialog.skill"));
    private final JBIntSpinner minutes = new JBIntSpinner(DebugSkill.DEFAULT_MINUTES, DebugSkill.MIN_MINUTES, DebugSkill.MAX_MINUTES);
    private final JBIntSpinner readyMinutes = new JBIntSpinner(DebugSkill.DEFAULT_READY_MINUTES,
            DebugSkill.MIN_READY_MINUTES, DebugSkill.MAX_READY_MINUTES);
    private final boolean buildFirst;
    /** REC-227: set in Settings only; Set Up writes it into the skill. */
    private final int fixAttempts;
    /** REC-237: set in Settings only, too. */
    private final boolean picture;
    /** REC-163: tokens and cost (Claude Code's telemetry in the user settings), ticked only when already on (REC-304). */
    private final JBCheckBox showTokens = new JBCheckBox(AgentDebugRecorderBundle.message("setup.dialog.tokens"));
    private final @Nullable TelemetrySettings.State telemetry;
    private JBLabel intro;
    /** REC-179: "Keep the agent's context small", its skill list and what Set Up wrote before. */
    private final JBCheckBox lean = new JBCheckBox(AgentDebugRecorderBundle.message("setup.dialog.lean"));
    private final JBCheckBox keepBuiltIn = new JBCheckBox(AgentDebugRecorderBundle.message("setup.dialog.lean.builtin"));
    private final List<JBCheckBox> keepSkills = new ArrayList<>();
    private final JPanel leanPanel = new JPanel();
    private final LeanContext.Prior prior;

    ClaudeSetupDialog(@NotNull Project project, @NotNull ClaudeSetupService.Preview preview, @NotNull String serverName,
                      @Nullable Instant lastHook, @Nullable TelemetrySettings.State telemetry) {
        super(project);
        this.preview = preview;
        this.telemetry = telemetry;
        boolean available = telemetry != null && telemetry.unavailable() == null;
        showTokens.setSelected(telemetry != null && telemetry.ticked());
        showTokens.setEnabled(available);
        showTokens.addActionListener(e -> refresh());
        ClaudeSetupState saved = ClaudeSetupState.getInstance(project);
        fixAttempts = saved.fixAttempts();
        picture = saved.conclusionPicture();
        this.prior = saved.leanPrior();
        lean.setSelected(saved.leanContext());
        keepBuiltIn.setSelected(saved.leanKeepBuiltIn());
        List<String> kept = saved.leanKept();
        leanPanel.setLayout(new BoxLayout(leanPanel, BoxLayout.Y_AXIS));
        leanPanel.setOpaque(false);
        leanPanel.setBorder(JBUI.Borders.emptyLeft(24));
        JBCheckBox ours = new JBCheckBox(AgentDebugRecorderBundle.message("setup.dialog.lean.ours", LeanContext.OURS), true);
        ours.setEnabled(false);
        leanPanel.add(ours);
        if (preview.ij()) {   // REC-183: IntelliJ's debugger skill is never turned off either
            JBCheckBox ij = new JBCheckBox(AgentDebugRecorderBundle.message("setup.dialog.lean.ours", LeanContext.IJ), true);
            ij.setEnabled(false);
            leanPanel.add(ij);
        }
        String group = null;
        for (LeanContext.Skill skill : preview.skills()) {
            if (!skill.where().equals(group)) {   // fix21-2: grouped as in the mockup (yours, claude.ai, this project)
                group = skill.where();
                JBLabel head = new JBLabel(AgentDebugRecorderBundle.message("setup.dialog.lean.group." + group.replace(".", "")));
                head.setComponentStyle(UIUtil.ComponentStyle.SMALL);
                head.setForeground(UIUtil.getContextHelpForeground());
                head.setBorder(JBUI.Borders.emptyTop(4));
                leanPanel.add(head);
            }
            JBCheckBox box = new JBCheckBox(skill.name(), kept.stream().anyMatch(k -> k.equalsIgnoreCase(skill.name())));
            box.addActionListener(e -> refresh());
            keepSkills.add(box);
            leanPanel.add(box);
        }
        JBLabel builtInHead = new JBLabel(AgentDebugRecorderBundle.message("setup.dialog.lean.group.builtin"));
        builtInHead.setComponentStyle(UIUtil.ComponentStyle.SMALL);
        builtInHead.setForeground(UIUtil.getContextHelpForeground());
        builtInHead.setBorder(JBUI.Borders.emptyTop(4));
        leanPanel.add(builtInHead);
        leanPanel.add(keepBuiltIn);
        lean.addActionListener(e -> {
            refresh();
            pack();
        });
        keepBuiltIn.addActionListener(e -> refresh());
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
        summary.setLayout(new BoxLayout(summary, BoxLayout.Y_AXIS));
        summary.setOpaque(false);
        summary.setBorder(JBUI.Borders.empty(2, 4, 6, 0));
        changes.setEditable(false);
        changes.setLineWrap(true);
        changes.setWrapStyleWord(true);
        changes.setBorder(JBUI.Borders.empty(4));
        // A typed variable picks the Java ActionListener constructor (ActionLink also has one taking a Kotlin function).
        ActionListener toggle = e -> showExact(!changesPane.isVisible(), true);
        exactLink = new ActionLink("", toggle);
        lastHookText = lastHook == null ? AgentDebugRecorderBundle.message("setup.dialog.last.hook.none")
                : AgentDebugRecorderBundle.message("setup.dialog.last.hook.at", TIME.format(lastHook));
        changesPane.setVisible(PropertiesComponent.getInstance().getBoolean(EXACT_OPEN, false));
        // fix21-2: Exact changes keeps its height when the dialog is tall (it showed as a thin line)
        changesPane.setMinimumSize(new java.awt.Dimension(JBUI.scale(300), JBUI.scale(110)));
        refresh();
        init();
        initValidation();
    }

    @Override
    protected @Nullable JComponent createCenterPanel() {
        JBLabel serverHint = new JBLabel(AgentDebugRecorderBundle.message("setup.dialog.server.hint"));
        serverHint.setComponentStyle(UIUtil.ComponentStyle.SMALL);
        intro = wrapped(AgentDebugRecorderBundle.message("setup.dialog.intro"), false);
        JBLabel leanHint = wrapped(AgentDebugRecorderBundle.message("setup.dialog.lean.hint"), true);
        leanHint.setBorder(JBUI.Borders.emptyLeft(24));
        JBLabel keepLabel = wrapped(AgentDebugRecorderBundle.message("setup.dialog.lean.keep"), true);
        keepLabel.setBorder(JBUI.Borders.emptyTop(4));
        leanPanel.add(keepLabel, 0);
        JBScrollPane leanScroll = new JBScrollPane(leanPanel);
        leanScroll.setBorder(JBUI.Borders.empty());
        leanScroll.setOpaque(false);
        leanScroll.getViewport().setOpaque(false);
        // fix21-2 (Ayan's screenshot 01:55: the list had no height): a fixed height, about six rows, its own scroll bar
        java.awt.Dimension listSize = new java.awt.Dimension(JBUI.scale(460), JBUI.scale(Math.min(150, 24 * (keepSkills.size() + 4))));
        leanScroll.setPreferredSize(listSize);
        leanScroll.setMinimumSize(listSize);
        leanScroll.setVisible(lean.isSelected());
        lean.addActionListener(e -> {
            leanScroll.setVisible(lean.isSelected());
            pack();
        });
        JBLabel tokensHint = wrapped(telemetry != null && telemetry.unavailable() != null
                ? AgentDebugRecorderBundle.message("setup.dialog.tokens.unavailable", telemetry.unavailable())
                : AgentDebugRecorderBundle.message("setup.dialog.tokens.hint"), true);
        tokensHint.setBorder(JBUI.Borders.emptyLeft(24));
        intro.setBorder(JBUI.Borders.emptyBottom(8));   // space before "Project folder:" (Ayan's screenshot, 2 Dec 13:51)
        JBLabel will = new JBLabel(AgentDebugRecorderBundle.message("setup.dialog.will"));
        will.setBorder(JBUI.Borders.emptyTop(8));
        JBLabel then = wrapped(AgentDebugRecorderBundle.message("setup.dialog.then"), true);
        then.setBorder(JBUI.Borders.emptyTop(6));
        JPanel form = FormBuilder.createFormBuilder()
                .addComponent(intro)
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.folder"),
                        new JBLabel(AgentDebugRecorderBundle.message("setup.dialog.folder.value", preview.root().toString())))
                .addComponent(will)
                .addComponent(summary)
                .addComponent(installSkill)
                .addComponent(showTokens)
                .addComponent(tokensHint)
                .addComponent(lean)
                .addComponent(leanHint)
                .addComponent(leanScroll)
                .addComponent(new TitledSeparator(AgentDebugRecorderBundle.message("setup.dialog.options")))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.server"), server)
                .addComponentToRightColumn(serverHint)
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.minutes"), minutes)
                .addComponentToRightColumn(wrapped(AgentDebugRecorderBundle.message("setup.dialog.minutes.hint"), true))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.ready.minutes"), readyMinutes)
                .addComponentToRightColumn(wrapped(AgentDebugRecorderBundle.message("setup.dialog.ready.minutes.hint"), true))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.receiver"),
                        new JBLabel(AgentDebugRecorderBundle.message("setup.dialog.receiver.value",
                                HookProtocol.HOST + ":" + preview.port())))
                .addLabeledComponent(AgentDebugRecorderBundle.message("setup.dialog.last.hook"), new JBLabel(lastHookText))
                .addComponent(exactLink, JBUI.scale(10))
                .addComponent(changesPane)
                .addComponent(then)
                .getPanel();
        // fix21-3 (Ayan's screenshot 02:04, a screen about 720 px high): the dialog was taller than the screen, so
        // Exact changes and the Keep list were squeezed to a line. The whole form scrolls instead, at most 85% of
        // the screen's height, and nothing in it is squeezed.
        JBScrollPane scroll = new JBScrollPane(form, JBScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JBScrollPane.HORIZONTAL_SCROLLBAR_NEVER) {
            @Override
            public java.awt.Dimension getPreferredSize() {
                java.awt.Dimension inner = form.getPreferredSize();
                java.awt.GraphicsConfiguration gc = getGraphicsConfiguration();
                int screen = gc != null ? gc.getBounds().height
                        : java.awt.Toolkit.getDefaultToolkit().getScreenSize().height;
                int max = (int) (screen * 0.85) - JBUI.scale(120);   // room for the title and the buttons
                int width = inner.width + getVerticalScrollBar().getPreferredSize().width;
                return new java.awt.Dimension(width, Math.min(inner.height, Math.max(JBUI.scale(300), max)));
            }
        };
        scroll.setBorder(JBUI.Borders.empty());
        scroll.getVerticalScrollBar().setUnitIncrement(JBUI.scale(16));
        return scroll;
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

    /** REC-163: tokens and cost wanted (the box ticked and available). */
    boolean showTokens() {
        return showTokens.isEnabled() && showTokens.isSelected();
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

    /** REC-179: the agent context as chosen: on or off, built-in skills kept, and the skills to turn off. */
    @NotNull LeanContext.Wanted leanWanted() {
        if (!lean.isSelected()) return LeanContext.Wanted.NOTHING;
        List<String> off = new ArrayList<>();
        for (JBCheckBox box : keepSkills) if (!box.isSelected()) off.add(box.getText());
        return new LeanContext.Wanted(true, keepBuiltIn.isSelected(), off);
    }

    /** REC-179: the skills ticked to keep (remembered even when the box is unticked). */
    @NotNull List<String> leanKept() {
        List<String> kept = new ArrayList<>();
        for (JBCheckBox box : keepSkills) if (box.isSelected()) kept.add(box.getText());
        return kept;
    }

    /** REC-179: whether the built-in skills are kept. */
    boolean leanKeepBuiltIn() {
        return keepBuiltIn.isSelected();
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
        plan = ClaudeSetupService.plan(preview, name, leanWanted(), prior);
        LeanContext.Result context = LeanContext.apply(preview.text(), leanWanted(), prior);
        skillPlan = ClaudeSetupService.skillPlan(preview, installSkill.isSelected(),
                DebugSkill.render(minutes.getNumber(), readyMinutes.getNumber(), fixAttempts, buildFirst, picture, name));
        DebugSkill.Found found = preview.skill() == null ? null : DebugSkill.found(preview.skillText());
        summary.removeAll();
        for (SetupSummary.Line line : SetupSummary.lines(plan.before(), plan.writes(), plan.problem(), installSkill.isSelected(),
                found, skillPlan, preview.exclude())) {
            JBLabel label = new JBLabel(line.text(), SetupCheckDialog.icon(line.level()), JBLabel.LEFT);
            label.setBorder(JBUI.Borders.empty(2, 0));
            summary.add(label);
        }
        if (!context.summary().isEmpty()) {
            JBLabel label = new JBLabel(context.summary(), SetupCheckDialog.icon(SetupCheck.Level.INFO), JBLabel.LEFT);
            label.setBorder(JBUI.Borders.empty(2, 0));
            summary.add(label);
        }
        summary.revalidate();
        summary.repaint();
        // two files: say which each line is about (Ayan, 2 Dec 12:48); the settings file's path moved here (REC-130)
        List<String> all = new ArrayList<>();
        for (String c : plan.changes()) all.add(c.startsWith(LeanContext.PREFIX) ? c : "Hooks (settings.local.json): " + c);
        all.add("Skill: " + skillPlan.change());
        String tokens = telemetry == null ? "" : TelemetrySettings.change(telemetry, showTokens());
        if (!tokens.isEmpty()) all.add(tokens);
        changeCount = plan.problem() != null ? 0 : all.size();
        nothing = SetupSummary.nothingToChange(plan, skillPlan, preview.exclude())
                && (tokens.isEmpty() || tokens.contains("already on"));

        String file = AgentDebugRecorderBundle.message("setup.dialog.file") + " " + preview.file();
        String text = file + "\n\n" + (plan.problem() != null ? plan.problem() : "\u2022 " + String.join("\n\u2022 ", all));
        changes.setText(text);
        // fix3b: as many rows as the text has lines (and one for a wrapped path), at most 9: no scroll bar for 3 lines
        changes.setRows(Math.min(9, text.split("\n", -1).length + 2));   // fix4: one more for the box's padding (16:05)
        changes.setCaretPosition(0);
        setOKButtonText(AgentDebugRecorderBundle.message(nothing ? "setup.dialog.ok.nothing" : "setup.dialog.ok"));
        showExact(changesPane.isVisible(), false);
    }

    /** Opens or folds Exact changes; a click is remembered for the next time. */
    private void showExact(boolean open, boolean clicked) {
        changesPane.setVisible(open);
        exactLink.setText(nothing ? AgentDebugRecorderBundle.message("setup.dialog.exact.none")
                : AgentDebugRecorderBundle.message("setup.dialog.exact", changeCount));
        exactLink.setIcon(open ? AllIcons.General.ArrowDown : AllIcons.General.ArrowRight);
        changesPane.revalidate();
        if (!clicked) return;
        PropertiesComponent.getInstance().setValue(EXACT_OPEN, open, false);
        pack();
    }
}
