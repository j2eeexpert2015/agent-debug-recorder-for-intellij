package org.learningfromexperience.agentdebugrecorder.hooks;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * One HTTP/1.1 request as an agent hook sends it: a request line, headers and a body given by
 * {@code Content-Length} or sent chunked. Only what the hook receiver needs; anything else is a {@link BadRequest}.
 * Plain Java: unit-tested without an IDE.
 *
 * @param method  upper case, for example {@code POST}
 * @param path    without the query string
 * @param headers names in lower case
 */
public record HookRequest(@NotNull String method, @NotNull String path, @NotNull Map<String, String> headers,
                          byte @NotNull [] body) {

    private static final int MAX_LINE = 8_192;
    private static final int MAX_HEADERS = 100;

    /** A request the receiver refuses, with the HTTP status to answer. */
    public static final class BadRequest extends IOException {
        private final int status;

        public BadRequest(int status, @NotNull String message) {
            super(message);
            this.status = status;
        }

        public int status() {
            return status;
        }
    }

    public @Nullable String header(@NotNull String name) {
        return headers.get(name.toLowerCase(Locale.ROOT));
    }

    /** Reads one request; a body longer than {@code maxBody} bytes is refused with 413. */
    public static @NotNull HookRequest read(@NotNull InputStream raw, int maxBody) throws IOException {
        InputStream in = new BufferedInputStream(raw);
        String requestLine = line(in);
        if (requestLine == null || requestLine.isBlank()) throw new BadRequest(400, "No request line");
        String[] parts = requestLine.split(" ");
        if (parts.length < 2) throw new BadRequest(400, "Malformed request line");
        Map<String, String> headers = new HashMap<>();
        for (int i = 0; ; i++) {
            if (i > MAX_HEADERS) throw new BadRequest(400, "Too many headers");
            String header = line(in);
            if (header == null) throw new BadRequest(400, "Headers not finished");
            if (header.isEmpty()) break;
            int colon = header.indexOf(':');
            if (colon > 0)
                headers.put(header.substring(0, colon).strip().toLowerCase(Locale.ROOT), header.substring(colon + 1).strip());
        }
        byte[] body;
        if ("chunked".equalsIgnoreCase(headers.get("transfer-encoding"))) {
            body = chunked(in, maxBody);
        } else {
            int length;
            try {
                String declared = headers.get("content-length");
                length = declared == null ? 0 : Integer.parseInt(declared.strip());
            } catch (NumberFormatException e) {
                throw new BadRequest(400, "Bad Content-Length");
            }
            if (length < 0) throw new BadRequest(400, "Bad Content-Length");
            if (length > maxBody) throw new BadRequest(413, "Body too large");
            body = in.readNBytes(length);
            if (body.length < length) throw new BadRequest(400, "Body shorter than Content-Length");
        }
        String path = parts[1];
        int query = path.indexOf('?');
        if (query >= 0) path = path.substring(0, query);
        return new HookRequest(parts[0].toUpperCase(Locale.ROOT), path, Map.copyOf(headers), body);
    }

    private static byte[] chunked(InputStream in, int maxBody) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        while (true) {
            String sizeLine = line(in);
            if (sizeLine == null) throw new BadRequest(400, "Chunk size missing");
            int semicolon = sizeLine.indexOf(';');
            String hex = (semicolon >= 0 ? sizeLine.substring(0, semicolon) : sizeLine).strip();
            int size;
            try {
                size = Integer.parseInt(hex, 16);
            } catch (NumberFormatException e) {
                throw new BadRequest(400, "Bad chunk size");
            }
            if (size < 0) throw new BadRequest(400, "Bad chunk size");
            if (size == 0) {
                String trailer;
                do {
                    trailer = line(in);
                } while (trailer != null && !trailer.isEmpty());
                return out.toByteArray();
            }
            if ((long) out.size() + size > maxBody) throw new BadRequest(413, "Body too large");
            byte[] chunk = in.readNBytes(size);
            if (chunk.length < size) throw new BadRequest(400, "Chunk shorter than its size");
            out.write(chunk);
            line(in);
        }
    }

    /** One line without its CRLF or LF; null at the end of the stream. */
    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') break;
            if (bytes.size() >= MAX_LINE) throw new BadRequest(400, "Line too long");
            bytes.write(c);
        }
        if (c == -1 && bytes.size() == 0) return null;
        String text = bytes.toString(StandardCharsets.ISO_8859_1);
        return text.endsWith("\r") ? text.substring(0, text.length() - 1) : text;
    }
}
