package org.learningfromexperience.agentdebugrecorder.hooks;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.RoamingType;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.project.ProjectManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupService;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Receives agent hook events on {@code 127.0.0.1} and hands each one to the recorder of the project the agent works in.
 * One receiver per IDE; its port and token are kept in the IDE's own settings (not shared, not roaming), so the hook
 * settings written by Set Up Claude Code keep working after a restart. If the saved port is taken by another program,
 * another port is used and {@link #portChanged()} tells the startup activity to offer an update of the setup.
 *
 * <p>Never in the agent's way: every request is answered at once with 204 before the event is recorded, and the
 * agent's hook gives up after a short timeout if the IDE does not answer. Requests without the token are refused.
 */
@Service(Service.Level.APP)
@State(name = "AgentDebugRecorderHooks", storages = @Storage(value = "agentDebugRecorder.xml", roamingType = RoamingType.DISABLED))
public final class HookServer implements PersistentStateComponent<HookServer.Settings>, Disposable {

    private static final Logger LOG = Logger.getInstance(HookServer.class);

    public static final String PATH = HookProtocol.PATH;
    /** The token header as written in the hook configuration; HTTP header names are not case-sensitive. */
    public static final String TOKEN_HEADER_DISPLAY = HookProtocol.TOKEN_HEADER;
    static final int MAX_BODY = 4 * 1024 * 1024;
    private static final int READ_TIMEOUT_MS = 3_000;

    /** What is kept between IDE restarts. */
    public static final class Settings {
        public int port;
        public String token;
    }

    private Settings settings = new Settings();
    private ServerSocket server;
    private volatile boolean stopped;
    private volatile String problem;
    private volatile boolean portChanged;

    public static @NotNull HookServer getInstance() {
        return ApplicationManager.getApplication().getService(HookServer.class);
    }

    @Override
    public @NotNull Settings getState() {
        return settings;
    }

    @Override
    public void loadState(@NotNull Settings state) {
        settings = state;
    }

    /** Starts the receiver if it is not running yet. Cheap when it is. Never throws. */
    public synchronized void ensureStarted() {
        if (server != null || stopped) return;
        try {
            if (settings.token == null || settings.token.isBlank()) settings.token = newToken();
            int saved = settings.port;
            ServerSocket socket = bind(saved);
            settings.port = socket.getLocalPort();
            portChanged = saved > 0 && saved != settings.port;
            server = socket;
            problem = null;
            Thread thread = new Thread(() -> serve(socket), "Agent Debug Recorder hook receiver");
            thread.setDaemon(true);
            thread.start();
            LOG.info("Agent Debug Recorder: hook receiver on " + HookProtocol.HOST + ":" + settings.port);
        } catch (IOException | RuntimeException e) {
            problem = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            LOG.warn("Agent Debug Recorder: hook receiver could not start", e);
        }
    }

    public synchronized boolean running() {
        return server != null;
    }

    public synchronized int port() {
        return settings.port;
    }

    public synchronized @NotNull String token() {
        return settings.token == null ? "" : settings.token;
    }

    /** True when the saved port was taken at start, so hook settings written earlier point at the old port. */
    public boolean portChanged() {
        return portChanged;
    }

    /** Why the receiver is not running, or null. */
    public @Nullable String problem() {
        return problem;
    }

    @Override
    public void dispose() {
        ServerSocket socket;
        synchronized (this) {
            stopped = true;
            socket = server;
            server = null;
        }
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignored) {
                // Closing anyway.
            }
        }
    }

    /**
     * The saved port again, so written hook settings stay valid; any free port if it is taken. Bound to the IPv4
     * loopback address explicitly, because the hook settings name {@code 127.0.0.1}.
     */
    private static ServerSocket bind(int savedPort) throws IOException {
        InetAddress loopback = InetAddress.getByAddress(HookProtocol.HOST, new byte[]{127, 0, 0, 1});
        if (savedPort > 0) {
            try {
                return new ServerSocket(savedPort, 50, loopback);
            } catch (IOException taken) {
                LOG.info("Agent Debug Recorder: port " + savedPort + " is taken, using another one");
            }
        }
        return new ServerSocket(0, 50, loopback);
    }

    private void serve(ServerSocket socket) {
        while (!stopped && !socket.isClosed()) {
            try (Socket connection = socket.accept()) {
                connection.setSoTimeout(READ_TIMEOUT_MS);
                handle(connection);
            } catch (IOException e) {
                if (stopped || socket.isClosed()) return;
                LOG.debug("Agent Debug Recorder: hook connection failed", e);
            } catch (RuntimeException e) {
                LOG.warn("Agent Debug Recorder: hook request failed", e);
            }
        }
    }

    private void handle(Socket connection) throws IOException {
        HookRequest request = null;
        int status;
        try {
            request = HookRequest.read(connection.getInputStream(), MAX_BODY);
            status = check(request);
        } catch (HookRequest.BadRequest bad) {
            status = bad.status();
        }
        respond(connection.getOutputStream(), status);
        if (status == 204 && request != null) dispatch(new String(request.body(), StandardCharsets.UTF_8));
    }

    private int check(HookRequest request) {
        if (!PATH.equals(request.path())) return 404;
        if (!"POST".equals(request.method())) return 405;
        String given = request.header(TOKEN_HEADER_DISPLAY);
        byte[] expected = token().getBytes(StandardCharsets.UTF_8);
        if (given == null || expected.length == 0
                || !MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), expected)) return 401;
        return 204;
    }

    private static void respond(OutputStream out, int status) throws IOException {
        String reason = switch (status) {
            case 204 -> "No Content";
            case 401 -> "Unauthorized";
            case 404 -> "Not Found";
            case 405 -> "Method Not Allowed";
            case 413 -> "Payload Too Large";
            default -> "Bad Request";
        };
        out.write(("HTTP/1.1 " + status + " " + reason + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    /** Hands the event to the recorder of the agent's project; events for no open project are dropped. */
    private static void dispatch(String body) {
        HookEvent event;
        try {
            event = HookEvents.parse(body);
        } catch (RuntimeException unreadable) {
            LOG.info("Agent Debug Recorder: hook payload is not JSON, ignored");
            return;
        }
        Project[] open = ProjectManager.getInstance().getOpenProjects();
        List<String> bases = new ArrayList<>(open.length);
        for (Project p : open) bases.add(p.getBasePath());
        int index = HookEvents.projectIndex(event.cwd(), bases);
        if (index < 0) {
            LOG.info("Agent Debug Recorder: no open project for hook event from " + event.cwd());
            return;
        }
        Project project = open[index];
        if (project.isDisposed()) return;
        ClaudeSetupService.getInstance(project).hookReceived();
        RecorderService.getInstance(project).hook(body, event);
    }

    private static String newToken() {
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
