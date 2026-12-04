package com.stemotion.domain.production.controller;

import com.stemotion.domain.production.dto.ProductionDtos.PublishRequest;
import com.stemotion.domain.production.dto.ProductionDtos.PublishResponse;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawRequest;
import com.stemotion.domain.production.dto.ProductionDtos.WithdrawResponse;
import com.stemotion.domain.production.service.PublishService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/scripts/{projectId}")
@RequiredArgsConstructor
@Tag(name = "Publishing", description = "LMS embed codes and YouTube publishing")
public class PublishController {

    private final PublishService publishService;
    private final com.stemotion.domain.production.service.PublicationWithdrawalService withdrawalService;
    private final com.stemotion.domain.production.service.PublicationWithdrawalEffects withdrawalEffects;

    @GetMapping("/publications")
    public ResponseEntity<List<PublishResponse>> history(@PathVariable String projectId) {
        return ResponseEntity.ok(publishService.findByProject(projectId));
    }

    @PostMapping("/publish")
    @Operation(summary = "Publish an approved clip to the selected targets")
    @PreAuthorize("@workspaceAccess.hasProjectRole(#projectId, authentication.name, 'PRODUCER')")
    public ResponseEntity<PublishResponse> publish(
        @PathVariable String projectId,
        @Valid @RequestBody PublishRequest request,
        @AuthenticationPrincipal UserDetails principal
    ) {
        PublishResponse published = publishService.publish(projectId, request, principal.getUsername());
        return ResponseEntity.status(HttpStatus.CREATED).body(published);
    }

    /**
     * BR-NEW-E: withdraw a published clip; final, reason required (Reviewer of the project, Leader,
     * Admin). The withdrawal commits first; its effects (YouTube video to private, worker files
     * quarantined) follow outside that transaction and are reported in the answer.
     */
    @PostMapping("/withdraw")
    @Operation(summary = "Withdraw a published clip: library, YouTube video set to private, worker video file blocked")
    @PreAuthorize("@workspaceAccess.canWithdrawPublication(#projectId, authentication.name)")
    public ResponseEntity<WithdrawResponse> withdraw(
        @PathVariable String projectId,
        @RequestBody(required = false) WithdrawRequest request,
        @AuthenticationPrincipal UserDetails principal
    ) {
        WithdrawResponse withdrawn = withdrawalService.withdraw(projectId, request, principal.getUsername());
        try {
            return ResponseEntity.ok(withdrawn.withEffects(withdrawalEffects.apply(projectId)));
        } catch (RuntimeException ex) {
            // The withdrawal itself stands; its effects can be applied again from /withdraw/effects.
            org.slf4j.LoggerFactory.getLogger(PublishController.class)
                .warn("Withdrawal effects of {} failed: {}", projectId, ex.getMessage());
            return ResponseEntity.ok(withdrawn);
        }
    }

    /** BR-NEW-E: apply a withdrawn clip's effects again, e.g. after the channel was connected again. */
    @PostMapping("/withdraw/effects")
    @Operation(summary = "Retry hiding a withdrawn clip's YouTube video and blocking its worker video file")
    @PreAuthorize("@workspaceAccess.canWithdrawPublication(#projectId, authentication.name)")
    public ResponseEntity<com.stemotion.domain.production.dto.ProductionDtos.WithdrawalEffects> applyWithdrawalEffects(
        @PathVariable String projectId
    ) {
        return ResponseEntity.ok(withdrawalEffects.apply(projectId));
    }
}
