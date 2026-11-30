package org.learningfromexperience.agentdebugrecorder.hooks;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.fail;

class HookRequestTest {

    private static HookRequest read(String raw, int maxBody) throws IOException {
        return HookRequest.read(new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8)), maxBody);
    }

    @Test
    void readsContentLengthBody() throws IOException {
        HookRequest request = read("POST /agent-debug-recorder/hook?x=1 HTTP/1.1\r\nHost: 127.0.0.1\r\n"
                + "X-Agent-Debug-Recorder-Token: abc\r\nContent-Length: 2\r\n\r\n{}", 100);
        assertEquals("POST", request.method());
        assertEquals("/agent-debug-recorder/hook", request.path());
        assertEquals("abc", request.header("x-agent-debug-recorder-token"));
        assertEquals("{}", new String(request.body(), StandardCharsets.UTF_8));
    }

    @Test
    void readsChunkedBody() throws IOException {
        HookRequest request = read("POST /p HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n3\r\n{\"a\r\n4\r\n\":1}\r\n0\r\n\r\n", 100);
        assertEquals("{\"a\":1}", new String(request.body(), StandardCharsets.UTF_8));
    }

    @Test
    void refusesTooLargeBody() throws IOException {
        try {
            read("POST /p HTTP/1.1\r\nContent-Length: 50\r\n\r\n", 10);
            fail("expected 413");
        } catch (HookRequest.BadRequest e) {
            assertEquals(413, e.status());
        }
    }

    @Test
    void refusesEmptyRequest() throws IOException {
        try {
            read("", 10);
            fail("expected 400");
        } catch (HookRequest.BadRequest e) {
            assertEquals(400, e.status());
        }
    }
}
