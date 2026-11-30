package org.learningfromexperience.agentdebugrecorder;

import com.intellij.DynamicBundle;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.PropertyKey;

/**
 * All user-visible texts of the plugin ({@code messages/AgentDebugRecorderBundle.properties}).
 */
public final class AgentDebugRecorderBundle extends DynamicBundle {

    @NonNls
    private static final String BUNDLE = "messages.AgentDebugRecorderBundle";
    private static final AgentDebugRecorderBundle INSTANCE = new AgentDebugRecorderBundle();

    private AgentDebugRecorderBundle() {
        super(BUNDLE);
    }

    public static @Nls @NotNull String message(@NotNull @PropertyKey(resourceBundle = BUNDLE) String key,
                                               Object @NotNull ... params) {
        return INSTANCE.getMessage(key, params);
    }
}
