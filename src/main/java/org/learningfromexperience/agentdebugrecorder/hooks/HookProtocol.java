package org.learningfromexperience.agentdebugrecorder.hooks;

import org.jetbrains.annotations.NotNull;

/**
 * The fixed parts of the hook connection between an agent and this IDE: address, path, token header and timeout.
 * Plain Java (no IntelliJ classes), so the setup logic that uses it can be tested without an IDE.
 */
public final class HookProtocol {

    /** The receiver listens on this IPv4 loopback address only, and the hook settings name it. */
    public static final String HOST = "127.0.0.1";
    /** The path the hooks post to; together with {@link #TOKEN_HEADER} it marks a hook entry as ours. */
    public static final String PATH = "/agent-debug-recorder/hook";
    /** The token header as written in the hook settings; HTTP header names are not case-sensitive. */
    public static final String TOKEN_HEADER = "X-Agent-Debug-Recorder-Token";
    /** Seconds Claude Code waits for the recorder; it answers at once, so this only matters if the IDE hangs. */
    public static final int TIMEOUT_SECONDS = 2;

    private HookProtocol() {
    }

    public static @NotNull String url(int port) {
        return "http://" + HOST + ":" + port + PATH;
    }

    /**
     * REC-162: where Claude Code's OpenTelemetry logs (its {@code api_request} events with tokens and cost) are sent,
     * as OTLP/HTTP JSON, with the same token header as the hooks. Used only after Show Tokens and Cost.
     */
    public static final String OTEL_PATH = "/agent-debug-recorder/otel/v1/logs";

    public static @NotNull String otelLogsUrl(int port) {
        return "http://" + HOST + ":" + port + OTEL_PATH;
    }
}
