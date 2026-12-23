package com.stemotion.domain.production.service;

import com.stemotion.domain.production.dto.ProductionDtos.ClipFile;
import com.stemotion.domain.production.entity.Clip;
import com.stemotion.domain.production.entity.RenderJob;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** What people see about a finished MP4: its name, size, length and picture. */
@Component
@RequiredArgsConstructor
public class ClipFiles {

    private static final long RETRY_AFTER_MS = 10 * 60_000L;

    private final JdbcTemplate jdbc;
    private final RenderedVideoSize sizes;
    private final Map<String, Long> askedAt = new ConcurrentHashMap<>();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "clip-size");
        thread.setDaemon(true);
        return thread;
    });

    public static ClipFile describe(String title, Clip clip, Integer fallbackDuration) {
        RenderJob job = clip.getRenderJob();
        var asked = job == null ? null : job.getResolution();
        return new ClipFile(
            name(title, clip.getVideoUrl()),
            clip.getFileSizeBytes(),
            clip.getDurationSec() == null ? fallbackDuration : clip.getDurationSec(),
            clip.getWidth() != null || asked == null ? clip.getWidth() : Integer.valueOf(asked.getWidth()),
            clip.getHeight() != null || asked == null ? clip.getHeight() : Integer.valueOf(asked.getHeight()),
            clip.getFps() != null || job == null ? clip.getFps() : job.getFps());
    }

    /** The name the clip is downloaded under: the project's title and the extension of the stored file. */
    public static String name(String title, String videoUrl) {
        String safe = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").strip();
        if (safe.length() > 120) safe = safe.substring(0, 120).strip();
        return (safe.isEmpty() ? "STEMotion" : safe) + extension(videoUrl);
    }

    private static String extension(String videoUrl) {
        String path;
        try {
            path = URI.create(videoUrl).getPath();
        } catch (RuntimeException unreadable) {
            return "";
        }
        int dot = path == null ? -1 : path.lastIndexOf('.');
        return dot > path.lastIndexOf('/') && path.length() - dot <= 6 ? path.substring(dot).toLowerCase(java.util.Locale.ROOT) : "";
    }

    /**
     * Clips rendered before V38 have no stored size. Asks the worker in the background, one clip at a
     * time, so a list never waits for a worker that may be off; the next view shows the figure.
     */
    public void learnSizes(Collection<String> clipIds) {
        long now = System.currentTimeMillis();
        for (String id : clipIds) {
            Long before = askedAt.get(id);
            if (before != null && now - before < RETRY_AFTER_MS) continue;
            askedAt.put(id, now);
            worker.execute(() -> jdbc.queryForList(
                    "select video_url from clips where id::text = ? and file_size_bytes is null", String.class, id)
                .stream().findFirst().map(sizes::bytes)
                .ifPresent(size -> jdbc.update("update clips set file_size_bytes = ? where id::text = ?", size, id)));
        }
    }
}
