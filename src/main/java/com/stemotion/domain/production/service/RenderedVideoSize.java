package com.stemotion.domain.production.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * Size of a rendered MP4 as the worker reports it. Read-only and bounded (one HEAD request, a few
 * seconds at most); null whenever the size cannot be learned, so a stopped worker only leaves the
 * figure blank.
 */
@Slf4j
@Component
public class RenderedVideoSize {

    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public Long bytes(String videoUrl) {
        if (videoUrl == null || videoUrl.isBlank()) return null;
        if (!videoUrl.startsWith("http://") && !videoUrl.startsWith("https://")) {
            File file = new File(videoUrl.replaceFirst("^file:", ""));
            return file.isFile() ? file.length() : null;
        }
        try {
            HttpResponse<Void> response = httpClient.send(HttpRequest.newBuilder()
                    .uri(URI.create(videoUrl))
                    .method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .timeout(Duration.ofSeconds(5))
                    .build(), HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() != 200) return null;
            long length = response.headers().firstValueAsLong("Content-Length").orElse(-1);
            return length > 0 ? length : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            log.debug("Size of {} unknown: {}", videoUrl, e.getMessage());
            return null;
        }
    }
}
