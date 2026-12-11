package com.stemotion.domain.youtube.service;

import org.springframework.stereotype.Component;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Live progress of the YouTube uploads this server is running, counted in real bytes: the MP4 read
 * from the render worker, then the MP4 handed to YouTube. Held in memory like the uploads
 * themselves, so a restart loses both together. Single instance only: with several API instances
 * the progress would have to live in the database.
 */
@Component
public class YoutubeUploadProgress {

    /** Steps of one upload, in order. */
    public enum Phase {
        /** Waiting for a free upload thread. */
        QUEUED,
        /** Reading the rendered MP4 from the render worker. */
        FETCHING_VIDEO,
        /** Opening the resumable upload session on YouTube. */
        STARTING,
        /** Sending the MP4 bytes to YouTube. */
        SENDING,
        /** Every byte sent; waiting for YouTube to answer with the video id. */
        PROCESSING
    }

    /** What the API reports. bytesTotal is null while the size is unknown; percent then too. */
    public record Snapshot(Phase phase, long bytesDone, Long bytesTotal, Integer percent) {}

    private final Map<String, Tracker> active = new ConcurrentHashMap<>();
    private final Clock clock;

    public YoutubeUploadProgress() {
        this(Clock.systemUTC());
    }

    YoutubeUploadProgress(Clock clock) {
        this.clock = clock;
    }

    /** Starts tracking an upload as QUEUED, replacing any earlier tracker of the same publication. */
    public Tracker start(String publicationId) {
        Tracker tracker = new Tracker(clock);
        active.put(publicationId, tracker);
        return tracker;
    }

    /** Stops tracking, once the upload reached a final state. */
    public void finish(String publicationId, Tracker tracker) {
        active.remove(publicationId, tracker);
    }

    public Optional<Snapshot> snapshot(String publicationId) {
        Tracker tracker = active.get(publicationId);
        return tracker == null ? Optional.empty() : Optional.of(tracker.snapshot());
    }

    /**
     * Uploads that moved within the given window. One stuck on a read that never returns stops
     * counting as alive, so the stale-upload cleanup can still fail it.
     */
    public List<String> aliveWithin(Duration window) {
        Instant since = clock.instant().minus(window);
        return active.entrySet().stream()
            .filter(entry -> !entry.getValue().lastActivity().isBefore(since))
            .map(Map.Entry::getKey)
            .toList();
    }

    /** The progress of one upload. Written by the upload thread, read by API requests. */
    public static final class Tracker {
        private final Clock clock;
        private volatile Phase phase = Phase.QUEUED;
        private final AtomicLong bytesDone = new AtomicLong();
        private volatile long bytesTotal = -1;
        private volatile Instant lastActivity;

        Tracker(Clock clock) {
            this.clock = clock;
            this.lastActivity = clock.instant();
        }

        /** Moves to a phase with its byte counter at zero; total is -1 when unknown. */
        public void phase(Phase next, long total) {
            bytesDone.set(0);
            bytesTotal = total;
            phase = next;
            touch();
        }

        public void phase(Phase next) {
            phase(next, -1);
        }

        public void add(long bytes) {
            if (bytes <= 0) return;
            long done = bytesDone.addAndGet(bytes);
            touch();
            if (phase == Phase.SENDING && bytesTotal > 0 && done >= bytesTotal) {
                phase = Phase.PROCESSING;
            }
        }

        Instant lastActivity() {
            return lastActivity;
        }

        Snapshot snapshot() {
            long total = bytesTotal;
            long done = bytesDone.get();
            if (total <= 0) return new Snapshot(phase, done, null, null);
            long clamped = Math.min(done, total);
            return new Snapshot(phase, clamped, total, (int) (clamped * 100 / total));
        }

        private void touch() {
            lastActivity = clock.instant();
        }

        /** Counts every byte read from the stream into this tracker. */
        public InputStream counting(InputStream in) {
            return new FilterInputStream(in) {
                @Override
                public int read() throws IOException {
                    int b = super.read();
                    if (b >= 0) add(1);
                    return b;
                }

                @Override
                public int read(byte[] buffer, int offset, int length) throws IOException {
                    int n = super.read(buffer, offset, length);
                    if (n > 0) add(n);
                    return n;
                }
            };
        }
    }
}
