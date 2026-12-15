package com.stemotion.domain.workspace.controller;

import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApplicationDetail;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApplicationSummary;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApproveApplication;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.RejectApplication;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceResponse;
import com.stemotion.domain.workspace.entity.WorkspaceApplication;
import com.stemotion.domain.workspace.service.WorkspaceApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/workspace-applications")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Workspace applications")
public class WorkspaceApplicationAdminController {
    private final WorkspaceApplicationService applications;

    @GetMapping
    @Operation(summary = "Applications, newest first, optionally of one status")
    public List<ApplicationSummary> list(@RequestParam(required = false) WorkspaceApplication.Status status) {
        return applications.list(status);
    }

    @GetMapping("/{id}")
    @Operation(summary = "One application, with each person's whitelist state and user id once they have signed in")
    public ApplicationDetail detail(@PathVariable String id) {
        return applications.detail(id);
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a pending application: its Gmail addresses go on the Google login whitelist (409 if one is revoked)")
    public ApplicationDetail approve(@PathVariable String id, @Valid @RequestBody ApproveApplication body,
                                     @AuthenticationPrincipal UserDetails principal) {
        return applications.approve(id, body.version(), principal.getUsername());
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Refuse a pending application with a reason")
    public ApplicationDetail reject(@PathVariable String id, @Valid @RequestBody RejectApplication body,
                                    @AuthenticationPrincipal UserDetails principal) {
        return applications.reject(id, body, principal.getUsername());
    }

    @PostMapping("/{id}/workspace")
    @Operation(summary = "Create the workspace of an approved application (same body and rules as POST /workspaces)")
    public ResponseEntity<WorkspaceResponse> createWorkspace(@PathVariable String id, @Valid @RequestBody WorkspaceRequest body,
                                                             @AuthenticationPrincipal UserDetails principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(applications.createWorkspace(id, body, principal.getUsername()));
    }
}
