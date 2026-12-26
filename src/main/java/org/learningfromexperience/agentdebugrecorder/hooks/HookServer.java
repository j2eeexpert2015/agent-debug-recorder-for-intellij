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
import com.intellij.openapi.util.registry.Registry;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupService;
import org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupState;
import org.learningfromexperience.agentdebugrecorder.setup.DebugSkill;
import org.learningfromexperience.agentdebugrecorder.setup.LeanContext;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Receives agent hook events on {@code 127.0.0.1} and hands each one to the recorder of the project the agent works in.
 * One receiver per IDE; its port and token are kept in the IDE's own settings (not shared, not roaming), so the hook
 * settings written by Set Up Agent Recording (Claude Code) keep working after a restart. If the saved port is taken by another program,
 * another port is used and {@link #portChanged()} tells the startup activity to offer an update of the setup.
 *
 * <p>Never in the agent's way: a request is answered at once with 204 before the event is recorded (one exception since
 * 0.5.16, {@link SkillReminder}: a debugger call in a session without the debugging skill gets a sentence with its answer), and the
 * agent's hook gives up after a short timeout if the IDE does not answer. Requests without the token are refused.
 * HTTP itself is the JDK's built-in server ({@code jdk.httpserver}, decision D10, checked by {@code RuntimeCheckTest}).
 */
@Service(Service.Level.APP)
@State(name = "AgentDebugRecorderHooks", storages = @Storage(value = "agentDebugRecorder.xml", roamingType = RoamingType.DISABLED))
public final class HookServer implements PersistentStateComponent<HookServer.Settings>, Disposable {

    private static final Logger LOG = Logger.getInstance(HookServer.class);

    public static final String PATH = HookProtocol.PATH;
    /** The token header as written in the hook configuration; HTTP header names are not case-sensitive. */
    public static final String TOKEN_HEADER_DISPLAY = HookProtocol.TOKEN_HEADER;
    static final int MAX_BODY = 4 * 1024 * 1024;
    private static final int BACKLOG = 50;
    /** Registry key: the hook receiver can be turned off (on by default). Takes effect at the next IDE start. */
    public static final String ENABLED_KEY = "agent.debug.recorder.receiver.enabled";

    /** What is kept between IDE restarts. */
    public static final class Settings {
        public int port;
        public String token;
    }

    /** REC-268: off: the agent is never told that the debugging skill was not loaded. */
    static final String SKILL_REMINDER_KEY = "agent.debug.recorder.skill.reminder";
    private final SkillReminder reminder = new SkillReminder(DebugSkill.NAME);
    private Settings settings = new Settings();
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Agent Debug Recorder hook receiver");
        t.setDaemon(true);
        return t;
    });
    private HttpServer server;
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
        if (!Registry.is(ENABLED_KEY, true)) {
            problem = "turned off (registry key " + ENABLED_KEY + ")";
            LOG.info("Agent Debug Recorder: hook receiver " + problem);
            return;
        }
        try {
            if (settings.token == null || settings.token.isBlank()) settings.token = newToken();
            int saved = settings.port;
            HttpServer http = bind(saved);
            settings.port = http.getAddress().getPort();
            portChanged = saved > 0 && saved != settings.port;
            http.createContext(PATH, this::handle);
            http.createContext(HookProtocol.OTEL_PATH, this::handleTelemetry);   // REC-162
            http.setExecutor(executor);
            http.start();
            server = http;
            problem = null;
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
        HttpServer http;
        synchronized (this) {
            stopped = true;
            http = server;
            server = null;
        }
        if (http != null) http.stop(0);
        executor.shutdownNow();
    }

    /**
     * The saved port again, so written hook settings stay valid; any free port if it is taken. Bound to the IPv4
     * loopback address explicitly, because the hook settings name {@code 127.0.0.1}.
     */
    private static HttpServer bind(int savedPort) throws IOException {
        InetAddress loopback = InetAddress.getByAddress(HookProtocol.HOST, new byte[]{127, 0, 0, 1});
        if (savedPort > 0) {
            try {
                return HttpServer.create(new InetSocketAddress(loopback, savedPort), BACKLOG);
            } catch (IOException taken) {
                LOG.info("Agent Debug Recorder: port " + savedPort + " is taken, using another one");
            }
        }
        return HttpServer.create(new InetSocketAddress(loopback, 0), BACKLOG);
    }

    /**
     * One hook request (the JDK's HTTP server parses it: decision D10). Answered at once; the body is recorded after the
     * answer, so the agent never waits for the recorder. One exception (REC-151, G4): after an agent's edit, IntelliJ
     * IDEA is first made to see the changed file, for at most {@link EditedFileRefresher#WAIT_MS}, so the agent's next
     * call (a build, a test run) uses the new code.
     */
    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            int status = check(exchange.getRequestURI().getPath(), exchange.getRequestMethod(),
                    exchange.getRequestHeaders().getFirst(TOKEN_HEADER_DISPLAY));
            byte[] body = null;
            if (status == 204) {
                try {
                    body = readBody(exchange.getRequestBody(), MAX_BODY);
                } catch (TooLarge e) {
                    status = 413;
                }
            }
            String text = status == 204 && body != null ? new String(body, StandardCharsets.UTF_8) : null;
            if (text != null) refreshEdited(text);
            SkillReminder.Answer answer = text == null ? SkillReminder.Answer.NONE : skillAnswer(text);
            String json = reminder.json(answer);
            exchange.getResponseHeaders().set("Connection", "close");
            if (json == null) {
                exchange.sendResponseHeaders(status, -1);
            } else {
                byte[] out = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, out.length);
                exchange.getResponseBody().write(out);
                exchange.getResponseBody().flush();
            }
            if (text != null) dispatch(text, answer);
        } catch (RuntimeException e) {
            LOG.warn("Agent Debug Recorder: hook request failed", e);
        }
    }

    /**
     * REC-162: Claude Code's OpenTelemetry logs (OTLP/HTTP JSON), with the token header. Answered at once with an empty
     * OTLP response; the model calls are then added to the recording of their Claude Code session, if one is open.
     */
    private void handleTelemetry(HttpExchange exchange) throws IOException {
        try (exchange) {
            int status = check(exchange.getRequestURI().getPath(), HookProtocol.OTEL_PATH, exchange.getRequestMethod(),
                    exchange.getRequestHeaders().getFirst(TOKEN_HEADER_DISPLAY));
            byte[] body = null;
            if (status == 204) {
                try {
                    InputStream in = exchange.getRequestBody();
                    if ("gzip".equalsIgnoreCase(exchange.getRequestHeaders().getFirst("Content-Encoding")))
                        in = new java.util.zip.GZIPInputStream(in);
                    body = readBody(in, MAX_BODY);
                } catch (TooLarge e) {
                    status = 413;
                }
            }
            exchange.getResponseHeaders().set("Connection", "close");
            if (status != 204 || body == null) {
                exchange.sendResponseHeaders(status == 204 ? 400 : status, -1);
                return;
            }
            byte[] ok = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, ok.length);
            exchange.getResponseBody().write(ok);
            usage(new String(body, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            LOG.info("Agent Debug Recorder: telemetry request not read: " + e);
        }
    }

    /** REC-162: hands the model calls to every open project's recorder; each keeps only its own session's. */
    private static void usage(String body) {
        List<org.learningfromexperience.agentdebugrecorder.recording.ModelUsage.Call> calls =
                org.learningfromexperience.agentdebugrecorder.recording.ModelUsage.calls(body);
        if (calls.isEmpty()) return;
        for (Project p : ProjectManager.getInstance().getOpenProjects())
            if (!p.isDisposed()) RecorderService.getInstance(p).usage(calls);
    }

    /** 204 for a POST to our path with the right token; otherwise the HTTP status that says what is wrong. */
    int check(@Nullable String path, @Nullable String method, @Nullable String givenToken) {
        return check(path, PATH, method, givenToken);
    }

    /** As above, for the given path of ours (hooks or telemetry). */
    int check(@Nullable String path, @NotNull String ours, @Nullable String method, @Nullable String givenToken) {
        if (!ours.equals(path)) return 404;
        if (!"POST".equals(method)) return 405;
        byte[] expected = token().getBytes(StandardCharsets.UTF_8);
        if (givenToken == null || expected.length == 0
                || !MessageDigest.isEqual(givenToken.getBytes(StandardCharsets.UTF_8), expected)) return 401;
        return 204;
    }

    static final class TooLarge extends IOException {
        TooLarge() {
            super("hook body larger than " + MAX_BODY + " bytes");
        }
    }

    /** The request body, refused above {@code max} bytes. */
    static byte[] readBody(@NotNull InputStream in, int max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) >= 0) {
            if (out.size() + n > max) throw new TooLarge();
            out.write(buffer, 0, n);
        }
        return out.toByteArray();
    }

    /** REC-151: an edit by the agent inside an open project is refreshed in IntelliJ before the hook is answered. */
    private static void refreshEdited(String body) {
        if (!EditedFiles.mayBeEdit(body)) return;
        try {
            HookEvent event = HookEvents.parse(body);
            List<String> bases = new ArrayList<>();
            // REC-219: a project with recording off gets nothing from the recorder, not even this refresh
            for (Project p : ProjectManager.getInstance().getOpenProjects())
                if (!p.isDisposed() && org.learningfromexperience.agentdebugrecorder.setup.ClaudeSetupState.getInstance(p).recording())
                    bases.add(p.getBasePath());
            String file = EditedFiles.changed(event, bases);
            if (file != null) EditedFileRefresher.refresh(file);
        } catch (RuntimeException e) {
            LOG.info("Agent Debug Recorder: edited file not refreshed: " + e);
        }
    }

    /**
     * REC-268: what the answer to this request says about the debugging skill; nearly always nothing. Only for a debugger
     * call in a session that has not loaded it, in a project with recording on and the skill set up and not turned off.
     * Anything that goes wrong here: nothing is said, as before 0.5.16.
     */
    private SkillReminder.Answer skillAnswer(String body) {
        if (!SkillReminder.mayNeedAnswer(body)) return SkillReminder.Answer.NONE;
        try {
            HookEvent event = HookEvents.parse(body);
            if (!reminder.undecided(event) || !Registry.is(SKILL_REMINDER_KEY, true)) return SkillReminder.Answer.NONE;
            Project project = projectOf(event);
            if (project == null || !ClaudeSetupState.getInstance(project).recording() || !skillReady(project))
                return SkillReminder.Answer.NONE;
            return reminder.before(event, System.currentTimeMillis());
        } catch (RuntimeException e) {
            LOG.info("Agent Debug Recorder: nothing said about the debugging skill: " + e);
            return SkillReminder.Answer.NONE;
        }
    }

    /** The debugging skill is in the project and its settings do not turn it off. */
    private static boolean skillReady(Project project) {
        Path root = ClaudeSetupService.getInstance(project).root();
        if (root == null || !Files.isRegularFile(DebugSkill.file(root))) return false;
        try {
            Path local = ClaudeSetupService.settingsFile(root);
            return !Files.isRegularFile(local) || !LeanContext.turnsOursOff(Files.readString(local));
        } catch (IOException unreadable) {
            return false;
        }
    }

    /** The open project the agent works in, or null. */
    private static @Nullable Project projectOf(HookEvent event) {
        Project[] open = ProjectManager.getInstance().getOpenProjects();
        List<String> bases = new ArrayList<>(open.length);
        for (Project p : open) bases.add(p.getBasePath());
        int index = HookEvents.projectIndex(event.cwd(), bases);
        return index < 0 || open[index].isDisposed() ? null : open[index];
    }

    /** Hands the event to the recorder of the agent's project; events for no open project are dropped. */
    private void dispatch(String body, SkillReminder.Answer answer) {
        HookEvent event;
        try {
            event = HookEvents.parse(body);
        } catch (RuntimeException unreadable) {
            LOG.info("Agent Debug Recorder: hook payload is not JSON, ignored");
            return;
        }
        // a refused call did not run, so it is neither an open call nor a step
        if (answer != SkillReminder.Answer.REFUSE) reminder.seen(event, System.currentTimeMillis());
        Project project = projectOf(event);
        if (project == null) {
            LOG.info("Agent Debug Recorder: no open project for hook event from " + event.cwd());
            return;
        }
        ClaudeSetupService.getInstance(project).hookReceived();
        RecorderService recorder = RecorderService.getInstance(project);
        if (answer != SkillReminder.Answer.NONE) recorder.skillAsked(answer == SkillReminder.Answer.REFUSE, DebugSkill.NAME);
        if (answer != SkillReminder.Answer.REFUSE) recorder.hook(body, event);
    }

    private static String newToken() {
        byte[] bytes = new byte[24];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
