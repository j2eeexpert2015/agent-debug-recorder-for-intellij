package org.learningfromexperience.agentdebugrecorder.hooks;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The receiver's own rules; HTTP parsing itself is the JDK's (decision D10). */
class HookServerTest {

    private static HookServer withToken(String token) {
        HookServer server = new HookServer();
        HookServer.Settings settings = new HookServer.Settings();
        settings.token = token;
        server.loadState(settings);
        return server;
    }

    @Test
    @DisplayName("H-01: only a POST to the hook path with the right token is taken")
    void checks() {
        HookServer server = withToken("abc");
        assertEquals(204, server.check(HookProtocol.PATH, "POST", "abc"));
        assertEquals(401, server.check(HookProtocol.PATH, "POST", "abd"));
        assertEquals(401, server.check(HookProtocol.PATH, "POST", null));
        assertEquals(405, server.check(HookProtocol.PATH, "GET", "abc"));
        assertEquals(404, server.check("/other", "POST", "abc"));
        assertEquals(401, withToken("").check(HookProtocol.PATH, "POST", ""), "no token set: nothing is taken");
    }

    @Test
    @DisplayName("H-02: bodies up to the limit are read whole; larger ones are refused")
    void bodyLimit() throws IOException {
        byte[] body = "{\"hook_event_name\":\"Stop\"}".getBytes(StandardCharsets.UTF_8);
        assertArrayEquals(body, HookServer.readBody(new ByteArrayInputStream(body), body.length));
        assertThrows(HookServer.TooLarge.class, () -> HookServer.readBody(new ByteArrayInputStream(body), body.length - 1));
    }
}
