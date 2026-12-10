package com.stemotion.integration.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Endpoints of the two services this API orchestrates.
 *
 * <p>Remotion only runs on Node, and the Gemini key must never reach the
 * browser, so both live behind this API rather than being called from the FE.
 */
@Component
@ConfigurationProperties(prefix = "app.integration")
@Getter
@Setter
public class IntegrationProperties {

    private final Render render = new Render();
    private final Gemini gemini = new Gemini();
    private final Ai ai = new Ai();
    private final Google google = new Google();

    @Getter
    @Setter
    public static class Google {
        /** OAuth 2.0 web client id of the Google Cloud project; empty turns Google sign-in off. */
        private String clientId = "";
    }

    @Getter
    @Setter
    public static class Ai {
        private String alignmentWorkerKey = "";
        /** Explicit rollout switch; remote failures never fall back to embedded AI. */
        private String mode = "embedded";
        private String baseUrl = "http://localhost:8000";
        private String apiKey = "";
        /**
         * Read timeout for AI calls. Must stay above AI_REQUEST_TIMEOUT_SEC of the AI service
         * (170 s, first call and retry), which stays above AI_PROVIDER_TIMEOUT_SEC (110 s).
         * Otherwise the BE gives up first and reports the AI service as unreachable.
         */
        private int timeoutSeconds = 180;
    }

    @Getter
    @Setter
    public static class Render {
        /** Base URL of the Node + Remotion render service. */
        private String baseUrl = "http://localhost:4000";
        /** Shared secret sent as X-Api-Key on every call. */
        private String apiKey = "";
        /** Where the worker posts progress back to this API. */
        private String callbackUrl = "http://localhost:8080/api/v1/render/callback";
        private int timeoutSeconds = 30;
        /** Matches the retry budget in the project proposal. */
        private int maxAttempts = 3;
    }

    @Getter
    @Setter
    public static class Gemini {
        /** Google AI Studio key. Keep it in .env, never in application.yml. */
        private String apiKey = "";
        private String baseUrl = "https://generativelanguage.googleapis.com/v1beta";
        private String model = "gemini-3.6-flash";
        private int timeoutSeconds = 60;
        /** Attempts for a transient 429/503, matching the proposal's budget. */
        private int maxAttempts = 3;
        /** Falls back to a deterministic stub when no key is configured. */
        private boolean enabled = true;
    }
}
