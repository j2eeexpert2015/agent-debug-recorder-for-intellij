package org.learningfromexperience.agentdebugrecorder.setup;

import com.intellij.ide.plugins.IdeaPluginDescriptor;
import com.intellij.ide.plugins.PluginStateListener;
import com.intellij.ide.plugins.PluginStateManager;
import com.intellij.notification.NotificationGroupManager;
import com.intellij.notification.NotificationType;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.extensions.PluginId;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectManager;
import org.jetbrains.annotations.NotNull;
import org.learningfromexperience.agentdebugrecorder.AgentDebugRecorderBundle;

import java.util.ArrayList;
import java.util.List;

/**
 * REC-221 (Ayan, 20 Dec 2026 13:30-13:36: uninstalling should take out what the plugin wrote; only the projects the
 * recorder can see, nothing tracked beyond them). When this plugin is uninstalled in Settings | Plugins, the IDE tells
 * its plugin state listeners before it restarts or unloads the plugin ({@code PluginInstaller.prepareToUninstall} fires
 * {@code PluginStateManager.fireState(descriptor, false)}; an update never does: it fires install). Then, for every open
 * project, the same as Remove Agent Recording Setup, without asking: the recorder's hooks and settings, its "off" for the
 * skill, and the debugging skill when unedited ({@link ClaudeSetupService#removeForUninstall}); an edited skill stays.
 * Then the recorder's tokens-and-cost entries in the user settings ({@link TelemetrySettings#turnOff}: only the entries
 * marked as the recorder's). Reports stay. Projects that are not open are not touched; the notification says so.
 * <p>Disabling the plugin does nothing here (it may be enabled again). The listener is removed when this service is
 * disposed, so a plugin unloaded without a restart is not held in memory.
 */
@Service(Service.Level.APP)
public final class UninstallCleanup implements PluginStateListener, Disposable {

    private static final Logger LOG = Logger.getInstance(UninstallCleanup.class);
    static final PluginId OURS = PluginId.getId("org.learningfromexperience.agentdebugrecorder");

    public UninstallCleanup() {
        PluginStateManager.addStateListener(this);
    }

    /** Called once at startup so the listener is in place. */
    public static @NotNull UninstallCleanup getInstance() {
        return ApplicationManager.getApplication().getService(UninstallCleanup.class);
    }

    @Override
    public void install(@NotNull IdeaPluginDescriptor descriptor) {
        // nothing: an install or an update keeps the setup
    }

    @Override
    public void uninstall(@NotNull IdeaPluginDescriptor descriptor) {
        if (!OURS.equals(descriptor.getPluginId())) return;
        int cleaned = 0;
        List<String> failed = new ArrayList<>();
        Project notifyIn = null;
        for (Project project : ProjectManager.getInstance().getOpenProjects()) {
            if (project.isDisposed() || project.isDefault()) continue;
            if (notifyIn == null) notifyIn = project;
            try {
                if (ClaudeSetupService.getInstance(project).removeForUninstall()) cleaned++;
            } catch (Exception e) {
                LOG.warn("Agent Debug Recorder: setup not removed on uninstall from " + project.getBasePath(), e);
                failed.add(project.getName() + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            }
        }
        String telemetry = TelemetrySettings.apply(TelemetrySettings.read(), false, "", "", "");
        if (telemetry != null) {
            LOG.warn("Agent Debug Recorder: tokens and cost not turned off on uninstall: " + telemetry);
            failed.add("tokens and cost (" + TelemetrySettings.userSettings() + "): " + telemetry);
        }
        String message = AgentDebugRecorderBundle.message("uninstall.cleaned", cleaned)
                + (failed.isEmpty() ? "" : "\n" + AgentDebugRecorderBundle.message("uninstall.failed", String.join("; ", failed)));
        try {
            NotificationGroupManager.getInstance().getNotificationGroup("Agent Debug Recorder")
                    .createNotification(message, failed.isEmpty() ? NotificationType.INFORMATION : NotificationType.WARNING)
                    .notify(notifyIn);
        } catch (RuntimeException e) {
            LOG.info("Agent Debug Recorder: " + message);
        }
    }

    @Override
    public void dispose() {
        PluginStateManager.removeStateListener(this);
    }
}
