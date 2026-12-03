package org.learningfromexperience.agentdebugrecorder.java;

import com.intellij.debugger.DebuggerManager;
import com.intellij.debugger.engine.DebugProcess;
import com.intellij.debugger.engine.DebugProcessListener;
import com.intellij.debugger.engine.SuspendContext;
import com.intellij.debugger.engine.evaluation.EvaluateException;
import com.intellij.debugger.engine.jdi.StackFrameProxy;
import com.intellij.debugger.engine.jdi.ThreadReferenceProxy;
import com.intellij.execution.process.ProcessHandler;
import com.intellij.openapi.Disposable;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Disposer;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.xdebugger.XDebugSession;
import com.sun.jdi.AbsentInformationException;
import com.sun.jdi.ArrayReference;
import com.sun.jdi.ClassType;
import com.sun.jdi.Field;
import com.sun.jdi.IntegerValue;
import com.sun.jdi.LocalVariable;
import com.sun.jdi.LongValue;
import com.sun.jdi.Location;
import com.sun.jdi.ObjectReference;
import com.sun.jdi.PrimitiveValue;
import com.sun.jdi.StackFrame;
import com.sun.jdi.StringReference;
import com.sun.jdi.Value;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.learningfromexperience.agentdebugrecorder.debugger.DebugSessionWatcher;
import org.learningfromexperience.agentdebugrecorder.recording.RecorderService;
import org.learningfromexperience.agentdebugrecorder.recording.Steps;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * For Java debug sessions: where the JVM paused (class, method, line), the call stack and the variables of the top
 * frame. Uses only the Java plugin's public debugger interface ({@code java/debugger/openapi}: {@code DebuggerManager},
 * {@code DebugProcess}, {@code DebugProcessListener}, {@code SuspendContext}, {@code ThreadReferenceProxy},
 * {@code StackFrameProxy}) and the JDK's standard Java Debug Interface ({@code com.sun.jdi}). Research and sources:
 * {@code docs/design/research/pause-method-name.md}.
 *
 * <p>Only reads. {@code DebugProcessListener.paused} runs on the Java debugger's own thread, where JDI may be used; it
 * reads locations, local variables and the fields of objects (no method of the program is called, so nothing runs in
 * the program), bounded by {@link #MAX_FRAMES}, {@link #MAX_VARIABLES}, {@link #MAX_FIELDS} and {@link #MAX_VALUE}.
 * Any failure costs that detail, never the pause.
 *
 * <p>The Java debugger may register a session's process a little after IntelliJ reports the session started, so the
 * watcher looks again for up to {@link #FIND_FOR_MS} before it decides the session is not a Java one.
 */
public final class JvmPauseWatcher implements DebugSessionWatcher {

    private static final Logger LOG = Logger.getInstance(JvmPauseWatcher.class);
    static final int MAX_FRAMES = 20;
    /** Frames read to find the program's own ones among the framework's (a Spring request has about 70). */
    static final int MAX_READ = 120;
    static final int MAX_VARIABLES = 30;
    static final int MAX_FIELDS = 8;
    static final int MAX_VALUE = 200;
    private static final long FIND_EVERY_MS = 250;
    private static final long FIND_FOR_MS = 10_000;

    @Override
    public void watch(@NotNull XDebugSession session, @NotNull Disposable whileRunning) {
        AtomicBoolean over = new AtomicBoolean();
        Disposer.register(whileRunning, () -> over.set(true));
        RecorderService.getInstance(session.getProject()).jvmLooking(session.getSessionName());
        attach(session, whileRunning, over, 0);
    }

    private void attach(XDebugSession session, Disposable whileRunning, AtomicBoolean over, int attempt) {
        if (over.get() || session.isStopped()) return;
        Project project = session.getProject();
        String name = session.getSessionName();
        DebugProcess process = null;
        try {
            ProcessHandler handler = session.getDebugProcess().getProcessHandler();
            process = handler == null ? null : DebuggerManager.getInstance(project).getDebugProcess(handler);
        } catch (RuntimeException e) {
            LOG.info("Agent Debug Recorder: looking for the Java debugger of " + name + " failed: " + e);
        }
        if (process == null) {
            if (attempt * FIND_EVERY_MS < FIND_FOR_MS) {
                AppExecutorUtil.getAppScheduledExecutorService().schedule(
                        () -> attach(session, whileRunning, over, attempt + 1), FIND_EVERY_MS, TimeUnit.MILLISECONDS);
            } else {
                LOG.info("Agent Debug Recorder: no Java debugger for " + name + " after " + FIND_FOR_MS / 1000
                        + " s; its pauses are named from the source code");
            }
            return;
        }
        RecorderService recorder = RecorderService.getInstance(project);
        recorder.jvmWatched(name);
        LOG.info("Agent Debug Recorder: reading the JVM's pauses of " + name + (attempt > 0 ? " (found after "
                + attempt * FIND_EVERY_MS + " ms)" : ""));
        process.addDebugProcessListener(new DebugProcessListener() {
            @Override
            public void paused(@NotNull SuspendContext suspendContext) {
                try {
                    ThreadReferenceProxy thread = suspendContext.getThread();
                    if (thread == null || thread.frameCount() == 0) return;
                    Location top = thread.frame(0).location();
                    recorder.jvmPaused(name, top.declaringType().name(), top.method().name(), top.lineNumber(),
                            frames(thread), variables(thread.frame(0)));
                } catch (EvaluateException | RuntimeException e) {
                    LOG.info("Agent Debug Recorder: the JVM's pause position could not be read: " + e);
                }
            }
        }, whileRunning);
    }

    /**
     * The call stack, top first, as {@code Class.method:line}: up to {@link #MAX_READ} frames are read, the JDK and
     * framework frames between the program's own are left out and counted ({@link Steps#foldFrames}).
     */
    static @NotNull List<String> frames(@NotNull ThreadReferenceProxy thread) throws EvaluateException {
        int count = thread.frameCount();
        List<String> classes = new ArrayList<>();
        List<String> formatted = new ArrayList<>();
        for (int i = 0; i < Math.min(count, MAX_READ); i++) {
            Location at = thread.frame(i).location();
            classes.add(at.declaringType().name());
            formatted.add(Steps.jvmFrame(at.declaringType().name(), at.method().name(), at.lineNumber()));
        }
        return Steps.foldFrames(classes, formatted, count, MAX_FRAMES);
    }

    /** {@code this} and the visible local variables of the frame: name, type and value, as the JVM holds them. */
    static @NotNull List<String[]> variables(@NotNull StackFrameProxy proxy) {
        List<String[]> out = new ArrayList<>();
        try {
            StackFrame frame = proxy.getStackFrame();
            ObjectReference self = frame.thisObject();
            if (self != null) out.add(new String[]{"this", shortType(self.referenceType().name()), value(self, true)});
            List<LocalVariable> locals;
            try {
                locals = frame.visibleVariables();
            } catch (AbsentInformationException noDebugInfo) {
                out.add(new String[]{"locals", "", "not available: the class was compiled without debug information"});
                return out;
            }
            Map<LocalVariable, Value> values = frame.getValues(locals);
            for (LocalVariable variable : locals) {
                if (out.size() >= MAX_VARIABLES) {
                    out.add(new String[]{"more", "", (locals.size() + (self == null ? 0 : 1) - MAX_VARIABLES) + " more not read"});
                    break;
                }
                out.add(new String[]{variable.name(), shortType(variable.typeName()), value(values.get(variable), true)});
            }
        } catch (EvaluateException | RuntimeException e) {
            LOG.info("Agent Debug Recorder: the variables of the pause could not be read: " + e);
        }
        return out;
    }

    /**
     * A value without running any code of the program: primitives and strings as they are, well-known JDK types as
     * their plain value ({@link #known}), arrays by length, other objects by type and, one level deep, their first
     * fields (so a record shows what it holds).
     */
    static @NotNull String value(@Nullable Value value, boolean withFields) {
        String text;
        if (value == null) text = "null";
        else if (value instanceof StringReference s) text = "\"" + s.value() + "\"";
        else if (value instanceof PrimitiveValue p) text = p.toString();
        else if (value instanceof ArrayReference a) text = shortType(a.type().name()) + " (length " + a.length() + ")";
        else if (value instanceof ObjectReference o) {
            String plain = known(o);
            StringBuilder b = new StringBuilder(plain != null ? plain : shortType(o.referenceType().name()));
            if (plain == null && withFields) {
                List<Field> fields = new ArrayList<>();
                for (Field f : o.referenceType().allFields()) if (!f.isStatic() && fields.size() < MAX_FIELDS) fields.add(f);
                if (!fields.isEmpty()) {
                    Map<Field, Value> held = o.getValues(fields);
                    b.append('[');
                    for (int i = 0; i < fields.size(); i++) {
                        if (i > 0) b.append(", ");
                        b.append(fields.get(i).name()).append('=').append(value(held.get(fields.get(i)), false));
                    }
                    b.append(']');
                }
            }
            text = b.toString();
        } else text = value.toString();
        text = text.replace('\n', ' ').replace('\r', ' ');
        return text.length() > MAX_VALUE ? text.substring(0, MAX_VALUE) + "…" : text;
    }

    /**
     * The plain value of a well-known JDK type, from its fields only: BigDecimal, BigInteger, boxed primitives (their
     * {@code value} field), Instant, Duration, LocalDate, LocalTime, LocalDateTime, UUID and enum constants (their
     * {@code name} field). Null for any other object.
     */
    static @Nullable String known(@NotNull ObjectReference o) {
        try {
            String type = o.referenceType().name();
            if (KnownValues.BOXED.contains(type)) {
                Value v = field(o, "value");
                return v instanceof PrimitiveValue p ? p.toString() : null;
            }
            if (type.equals("java.math.BigInteger")) return bigInteger(o).toString();
            if (type.equals("java.math.BigDecimal")) {
                Value compact = field(o, "intCompact");
                Value scale = field(o, "scale");
                if (!(compact instanceof LongValue c) || !(scale instanceof IntegerValue sc)) return null;
                Value intVal = field(o, "intVal");
                return KnownValues.bigDecimal(c.value(), sc.value(),
                        intVal instanceof ObjectReference big ? bigInteger(big) : null);
            }
            switch (type) {
                case "java.time.Instant" -> {
                    return KnownValues.instant(num(o, "seconds"), (int) num(o, "nanos"));
                }
                case "java.time.Duration" -> {
                    return KnownValues.duration(num(o, "seconds"), (int) num(o, "nanos"));
                }
                case "java.time.LocalDate" -> {
                    return KnownValues.localDate((int) num(o, "year"), (int) num(o, "month"), (int) num(o, "day"));
                }
                case "java.time.LocalTime" -> {
                    return KnownValues.localTime((int) num(o, "hour"), (int) num(o, "minute"), (int) num(o, "second"),
                            (int) num(o, "nano"));
                }
                case "java.time.LocalDateTime" -> {
                    Value date = field(o, "date");
                    Value time = field(o, "time");
                    if (!(date instanceof ObjectReference d) || !(time instanceof ObjectReference t)) return null;
                    String ds = known(d);
                    String ts = known(t);
                    return ds == null || ts == null ? null : ds + "T" + ts;
                }
                case "java.util.UUID" -> {
                    return KnownValues.uuid(num(o, "mostSigBits"), num(o, "leastSigBits"));
                }
                default -> {
                }
            }
            if (o.referenceType() instanceof ClassType c && isEnum(c)) {
                Value name = field(o, "name");
                return name instanceof StringReference n ? n.value() : null;
            }
        } catch (RuntimeException e) {
            return null;
        }
        return null;
    }

    /** A numeric field of any primitive type; throws when it is missing, so the caller shows the object instead. */
    private static long num(ObjectReference o, String name) {
        if (field(o, name) instanceof PrimitiveValue p) return p.longValue();
        throw new IllegalStateException("no field " + name);
    }

    private static boolean isEnum(ClassType type) {
        for (ClassType t = type.superclass(); t != null; t = t.superclass())
            if (t.name().equals("java.lang.Enum")) return true;
        return false;
    }

    private static @Nullable Value field(ObjectReference o, String name) {
        Field f = o.referenceType().fieldByName(name);
        return f == null ? null : o.getValue(f);
    }

    private static java.math.BigInteger bigInteger(ObjectReference o) {
        Value signum = field(o, "signum");
        Value mag = field(o, "mag");
        if (!(signum instanceof IntegerValue sg) || !(mag instanceof ArrayReference words)) {
            throw new IllegalStateException("not a BigInteger");
        }
        List<Value> values = words.getValues();
        int[] ints = new int[values.size()];
        for (int i = 0; i < ints.length; i++) ints[i] = ((IntegerValue) values.get(i)).value();
        return KnownValues.bigInteger(sg.value(), ints);
    }

    private static String shortType(String type) {
        int dot = type.lastIndexOf('.');
        return Steps.javaName(dot < 0 ? type : type.substring(dot + 1));
    }
}
