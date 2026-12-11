package com.stemotion.domain.production.controller;

import com.stemotion.domain.production.dto.ProductionDtos.VideoMetadataResponse;
import com.stemotion.domain.production.service.VideoMetadataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Project membership is checked by ResourceAccessInterceptor from {projectId}. */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Video metadata", description = "Lesson, render and publication facts of a clip")
public class VideoMetadataController {

    private final VideoMetadataService videoMetadataService;

    @GetMapping("/scripts/{projectId}/video-metadata")
    @Operation(summary = "Duration, resolution, size, render and publication facts of the current clip")
    public ResponseEntity<VideoMetadataResponse> videoMetadata(@PathVariable String projectId) {
        return ResponseEntity.ok(videoMetadataService.describe(projectId));
    }
}
