package com.stemotion.domain.youtube.dto;

import com.stemotion.domain.youtube.entity.YoutubeChannelConnection;

import java.time.LocalDateTime;

public final class YoutubeDtos {

    private YoutubeDtos() {}

    public record ConnectResponse(
        String authorizationUrl
    ) {}

    /**
     * canHideVideos (BR-NEW-E): the connection granted youtube.force-ssl, so a withdrawal can set
     * the clip's video to private; false for a channel connected before the app asked for it, which
     * has to be connected again.
     */
    public record ConnectionStatusResponse(
        boolean connected,
        String channelId,
        String channelTitle,
        String connectedBy,
        LocalDateTime connectedAt,
        boolean canHideVideos
    ) {
        public static ConnectionStatusResponse notConnected() {
            return new ConnectionStatusResponse(false, null, null, null, null, false);
        }

        public static ConnectionStatusResponse from(YoutubeChannelConnection conn) {
            if (conn == null || conn.getRevokedAt() != null) {
                return notConnected();
            }
            return new ConnectionStatusResponse(
                true,
                conn.getChannelId(),
                conn.getChannelTitle(),
                conn.getConnectedBy(),
                conn.getConnectedAt(),
                com.stemotion.domain.youtube.service.YoutubeUploadService.canHide(conn.getScopes())
            );
        }
    }
}
