package org.learningfromexperience.agentdebug.report;

/**
 * The IDE's look as the IDE last reported it (1 Dec 2026, Ayan: the report follows Eclipse's light or dark theme), so
 * the HTML report opens in the same look as the IDE and its live view.
 *
 * <p>The IDE adds {@code "ideLook":"dark"} or {@code "ideLook":"light"} to its answer to each live activity event; the
 * MCP server's forwarder hands that answer to {@link #seen(String)}. The report writer asks {@link #dark()} when it
 * writes. Nothing reported (an older plugin, live events off, the IDE not reachable): light.
 *
 * @author Ayan Dutta
 */
public final class IdeLook {

    /** The field the IDE adds to its answer. */
    public static final String FIELD = "ideLook";

    private static volatile Boolean dark;

    private IdeLook() {
    }

    /** Takes the look from one IDE answer; an answer without the field changes nothing. */
    public static void seen(String reply) {
        if (reply == null) return;
        if (reply.contains("\"" + FIELD + "\":\"dark\"")) dark = Boolean.TRUE;
        else if (reply.contains("\"" + FIELD + "\":\"light\"")) dark = Boolean.FALSE;
    }

    /** True when the IDE last said dark; false when it said light or said nothing. */
    public static boolean dark() {
        return Boolean.TRUE.equals(dark);
    }

    /** Forgets what the IDE said (for tests). */
    public static void reset() {
        dark = null;
    }
}
