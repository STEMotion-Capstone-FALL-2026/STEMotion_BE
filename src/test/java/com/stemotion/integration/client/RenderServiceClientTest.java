package com.stemotion.integration.client;

import com.stemotion.core.exception.ApiException;
import com.stemotion.integration.config.IntegrationProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RenderServiceClientTest {
    @Test
    void incompleteWorkerConfigurationFailsBeforeNetworkSubmission() {
        IntegrationProperties properties = new IntegrationProperties();
        properties.getRender().setBaseUrl("http://worker.example.invalid");
        properties.getRender().setApiKey("");
        RenderServiceClient client = new RenderServiceClient(properties);
        org.assertj.core.api.Assertions.assertThat(client.isConfigured()).isFalse();
        assertThatThrownBy(() -> client.enqueue("job-1", "FullSTEMVideo", Map.of(),
            1920, 1080, 30, "banmai"))
            .isInstanceOfSatisfying(ApiException.class, error ->
                org.assertj.core.api.Assertions.assertThat(error.getCode()).isEqualTo("RENDER_NOT_CONFIGURED"));
        properties.getRender().setApiKey("test-only-key");
        properties.getRender().setCallbackUrl("");
        org.assertj.core.api.Assertions.assertThat(client.isConfigured()).isFalse();
        properties.getRender().setCallbackUrl("https://backend.example.invalid/api/v1/render/callback");
        org.assertj.core.api.Assertions.assertThat(client.isConfigured()).isTrue();
    }

    @Test
    void undeployedWorkerReturnsServiceUnavailableWithoutSubmittingAJob() {
        IntegrationProperties properties = new IntegrationProperties();
        properties.getRender().setBaseUrl("");
        RenderServiceClient client = new RenderServiceClient(properties);

        assertThatThrownBy(() -> client.enqueue("job-1", "FullSTEMVideo", Map.of(),
            1920, 1080, 30, "banmai"))
            .isInstanceOfSatisfying(ApiException.class, error -> {
                org.assertj.core.api.Assertions.assertThat(error.getStatus())
                    .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                org.assertj.core.api.Assertions.assertThat(error.getCode())
                    .isEqualTo("RENDER_NOT_CONFIGURED");
            });
    }

    @Test
    void quarantineTellsAMissingFileFromAWorkerWithoutTheRoute() throws Exception {
        var seen = new java.util.concurrent.CopyOnWriteArrayList<String>();
        var server = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            seen.add(exchange.getRequestMethod() + " " + path + " " + exchange.getRequestHeaders().getFirst("X-Api-Key"));
            String file = path.replaceFirst("^/videos/([^/]+)/quarantine$", "$1");
            int status;
            String body;
            switch (file) {
                case "blocked.mp4" -> { status = 200; body = "{\"status\":\"QUARANTINED\"}"; }
                case "missing.mp4" -> { status = 404; body = "{\"error\":\"Video not found\",\"filename\":\"missing.mp4\"}"; }
                case "old-worker.mp4" -> { status = 404; body = "<pre>Cannot POST /videos/old-worker.mp4/quarantine</pre>"; }
                default -> { status = 500; body = "{\"error\":\"Could not quarantine the video\"}"; }
            }
            byte[] bytes = body.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            IntegrationProperties properties = new IntegrationProperties();
            properties.getRender().setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
            properties.getRender().setApiKey("test-only-key");
            RenderServiceClient client = new RenderServiceClient(properties);

            org.assertj.core.api.Assertions.assertThat(client.quarantineVideo("blocked.mp4"))
                .isEqualTo(RenderServiceClient.QuarantineOutcome.BLOCKED);
            org.assertj.core.api.Assertions.assertThat(client.quarantineVideo("missing.mp4"))
                .isEqualTo(RenderServiceClient.QuarantineOutcome.NOT_FOUND);
            org.assertj.core.api.Assertions.assertThat(client.quarantineVideo("old-worker.mp4"))
                .isEqualTo(RenderServiceClient.QuarantineOutcome.FAILED);
            org.assertj.core.api.Assertions.assertThat(client.quarantineVideo("broken.mp4"))
                .isEqualTo(RenderServiceClient.QuarantineOutcome.FAILED);
            org.assertj.core.api.Assertions.assertThat(seen.get(0)).isEqualTo("POST /videos/blocked.mp4/quarantine test-only-key");

            properties.getRender().setApiKey("");
            org.assertj.core.api.Assertions.assertThat(client.quarantineVideo("blocked.mp4"))
                .isEqualTo(RenderServiceClient.QuarantineOutcome.NOT_CONFIGURED);
            org.assertj.core.api.Assertions.assertThat(seen).hasSize(4);
        } finally {
            server.stop(0);
        }
    }
}
