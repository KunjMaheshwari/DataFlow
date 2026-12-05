package com.dayflow.zero.security;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Holds the per-launch 256-bit cryptographic session token in memory and provides
 * constant-time verification. Never logs or serializes the token.
 */
@Component
@EnableConfigurationProperties(SecurityProperties.class)
public class SessionTokenHolder {

    private static final Logger log = LoggerFactory.getLogger(SessionTokenHolder.class);
    private static final int MIN_TOKEN_LENGTH = 32;

    private final byte[] tokenBytes;
    private final boolean stdinConsumed;

    public SessionTokenHolder(SecurityProperties properties) {
        String rawToken;
        boolean fromStdin = false;

        if (properties.getTokenSource() == SecurityProperties.TokenSource.STDIN) {
            rawToken = readSingleLineFromStream(System.in);
            fromStdin = true;
            log.info("Session token received via stdin handshake");
        } else {
            rawToken = properties.getSessionToken();
            log.info("Session token configured via property (dev/test mode)");
        }

        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalStateException(
                    "DayFlow Zero refuses to start without a session token. "
                            + "Provide a 256-bit token via stdin (prod) or DAYFLOW_SESSION_TOKEN (dev).");
        }

        String trimmed = rawToken.trim();
        if (trimmed.length() < MIN_TOKEN_LENGTH) {
            throw new IllegalStateException(
                    "DayFlow Zero session token must be at least " + MIN_TOKEN_LENGTH + " characters.");
        }

        this.tokenBytes = trimmed.getBytes(StandardCharsets.UTF_8);
        this.stdinConsumed = fromStdin;
    }

    /**
     * Constant-time comparison against the active session token.
     */
    public boolean matches(String provided) {
        if (provided == null || provided.isEmpty()) {
            return false;
        }
        byte[] providedBytes = provided.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(this.tokenBytes, providedBytes);
    }

    public boolean isStdinConsumed() {
        return stdinConsumed;
    }

    /**
     * Reads exactly one LF-terminated line from the given InputStream without buffering
     * ahead so the same stream can remain open for EOF parent-death detection.
     */
    static String readSingleLineFromStream(InputStream in) {
        try {
            byte[] buf = new byte[256];
            int idx = 0;
            int b;
            while ((b = in.read()) != -1) {
                if (b == '\n') {
                    break;
                }
                if (b == '\r') {
                    continue;
                }
                if (idx >= buf.length) {
                    throw new IllegalStateException("Session token line on stdin exceeded maximum length.");
                }
                buf[idx++] = (byte) b;
            }
            if (idx == 0 && b == -1) {
                throw new IllegalStateException("EOF reached on stdin before session token was delivered.");
            }
            return new String(Arrays.copyOf(buf, idx), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read session token from stdin", e);
        }
    }
}
