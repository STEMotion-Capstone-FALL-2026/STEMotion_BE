package com.stemotion.domain.youtube.service;

import com.stemotion.domain.youtube.service.YoutubeUploadProgress.Phase;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class YoutubeUploadProgressTest {

    /** A clock the test moves by hand. */
    static final class ManualClock extends Clock {
        Instant now = Instant.parse("2026-12-11T10:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test
    void countsTheBytesReadThroughTheTrackerAgainstTheTotal() throws Exception {
        YoutubeUploadProgress progress = new YoutubeUploadProgress();
        YoutubeUploadProgress.Tracker tracker = progress.start("pub-1");
        assertThat(progress.snapshot("pub-1")).get().extracting(YoutubeUploadProgress.Snapshot::phase).isEqualTo(Phase.QUEUED);

        tracker.phase(Phase.FETCHING_VIDEO, 400);
        try (InputStream in = tracker.counting(new ByteArrayInputStream(new byte[400]))) {
            in.readNBytes(100);
            assertThat(progress.snapshot("pub-1").orElseThrow())
                .isEqualTo(new YoutubeUploadProgress.Snapshot(Phase.FETCHING_VIDEO, 100, 400L, 25));
            in.read();
            assertThat(progress.snapshot("pub-1").orElseThrow().bytesDone()).isEqualTo(101);
        }
    }

    @Test
    void anUnknownSizeReportsBytesWithoutAPercentage() throws Exception {
        YoutubeUploadProgress progress = new YoutubeUploadProgress();
        YoutubeUploadProgress.Tracker tracker = progress.start("pub-1");
        tracker.phase(Phase.FETCHING_VIDEO, -1);
        tracker.counting(new ByteArrayInputStream(new byte[70])).readAllBytes();
        assertThat(progress.snapshot("pub-1").orElseThrow())
            .isEqualTo(new YoutubeUploadProgress.Snapshot(Phase.FETCHING_VIDEO, 70, null, null));
    }

    @Test
    void sendingTheLastByteMovesToProcessingAndAPhaseRestartsTheCount() throws Exception {
        YoutubeUploadProgress progress = new YoutubeUploadProgress();
        YoutubeUploadProgress.Tracker tracker = progress.start("pub-1");
        tracker.phase(Phase.SENDING, 10);
        tracker.counting(new ByteArrayInputStream(new byte[10])).readAllBytes();
        assertThat(progress.snapshot("pub-1").orElseThrow())
            .isEqualTo(new YoutubeUploadProgress.Snapshot(Phase.PROCESSING, 10, 10L, 100));

        // A retried transfer starts again from zero.
        tracker.phase(Phase.SENDING, 10);
        assertThat(progress.snapshot("pub-1").orElseThrow())
            .isEqualTo(new YoutubeUploadProgress.Snapshot(Phase.SENDING, 0, 10L, 0));
    }

    @Test
    void finishingForgetsOnlyTheTrackerItStarted() {
        YoutubeUploadProgress progress = new YoutubeUploadProgress();
        YoutubeUploadProgress.Tracker first = progress.start("pub-1");
        YoutubeUploadProgress.Tracker second = progress.start("pub-1");
        progress.finish("pub-1", first);
        assertThat(progress.snapshot("pub-1")).isPresent();
        progress.finish("pub-1", second);
        assertThat(progress.snapshot("pub-1")).isEmpty();
    }

    @Test
    void anUploadThatStopsMovingIsNoLongerAlive() {
        ManualClock clock = new ManualClock();
        YoutubeUploadProgress progress = new YoutubeUploadProgress(clock);
        YoutubeUploadProgress.Tracker tracker = progress.start("pub-1");
        progress.start("pub-2");

        clock.now = clock.now.plus(Duration.ofMinutes(5));
        tracker.add(1);
        clock.now = clock.now.plus(Duration.ofMinutes(2));

        assertThat(progress.aliveWithin(Duration.ofMinutes(6))).containsExactly("pub-1");
    }
}
