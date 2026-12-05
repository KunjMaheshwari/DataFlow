package com.dayflow.zero.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "dayflow.security")
public class SecurityProperties {

    public enum TokenSource {
        STDIN,
        PROPERTY
    }

    /**
     * Production default is STDIN (token delivered by Tauri supervisor over stdin pipe).
     * Dev/test profiles may use PROPERTY (DAYFLOW_SESSION_TOKEN).
     */
    private TokenSource tokenSource = TokenSource.STDIN;

    private String sessionToken = "";

    /**
     * Strictly false in production. Enables http://127.0.0.1:5173 and http://localhost:5173
     * origins ONLY in dev profile.
     */
    private boolean allowDevOrigins = false;

    public TokenSource getTokenSource() {
        return tokenSource;
    }

    public void setTokenSource(TokenSource tokenSource) {
        this.tokenSource = tokenSource;
    }

    public String getSessionToken() {
        return sessionToken;
    }

    public void setSessionToken(String sessionToken) {
        this.sessionToken = sessionToken;
    }

    public boolean isAllowDevOrigins() {
        return allowDevOrigins;
    }

    public void setAllowDevOrigins(boolean allowDevOrigins) {
        this.allowDevOrigins = allowDevOrigins;
    }
}
