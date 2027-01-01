package org.learningfromexperience.agentdebugrecorder;

import com.intellij.DynamicBundle;
import org.jetbrains.annotations.Nls;
import org.jetbrains.annotations.NonNls;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.PropertyKey;

/**
 * All user-visible texts of the plugin ({@code messages/AgentDebugRecorderBundle.properties}). Holds a {@link DynamicBundle}
 * instead of extending it, as JetBrains asks since 2026.3 (REC-305).
 */
public final class AgentDebugRecorderBundle {

    @NonNls
    private static final String BUNDLE = "messages.AgentDebugRecorderBundle";
    private static final DynamicBundle INSTANCE = new DynamicBundle(AgentDebugRecorderBundle.class, BUNDLE);

    private AgentDebugRecorderBundle() {
    }

    public static @Nls @NotNull String message(@NotNull @PropertyKey(resourceBundle = BUNDLE) String key,
                                               Object @NotNull ... params) {
        return INSTANCE.getMessage(key, params);
    }
}
