package com.stemotion.domain.workspace.controller;

import com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberByLoginRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.AddMemberResult;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.PendingMemberResponse;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.MemberResponse;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.UpdateMemberRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceRequest;
import com.stemotion.domain.workspace.dto.WorkspaceDtos.WorkspaceResponse;
import com.stemotion.domain.workspace.service.WorkspaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/workspaces")
@RequiredArgsConstructor
@Tag(name = "Workspaces", description = "Subject departments and their members")
public class WorkspaceController {

    private final WorkspaceService workspaceService;
    private final com.stemotion.domain.workspace.service.WorkspaceMembershipService membership;

    @GetMapping
    @Operation(summary = "Workspaces the user can open: all of them for an administrator, memberships otherwise")
    public ResponseEntity<List<WorkspaceResponse>> findAll(@AuthenticationPrincipal UserDetails principal) {
        return ResponseEntity.ok(workspaceService.findVisible(principal.getUsername()));
    }

    @GetMapping("/mine")
    @Operation(summary = "Workspaces the authenticated user belongs to")
    public ResponseEntity<List<WorkspaceResponse>> findMine(@AuthenticationPrincipal UserDetails principal) {
        return ResponseEntity.ok(workspaceService.findMine(principal.getUsername()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<WorkspaceResponse> findById(@PathVariable String id) {
        return ResponseEntity.ok(workspaceService.findById(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Admin creates a workspace with a leader and at least 3 members covering WRITER, REVIEWER and PRODUCER")
    public ResponseEntity<WorkspaceResponse> create(
        @Valid @RequestBody WorkspaceRequest request,
        @AuthenticationPrincipal UserDetails principal
    ) {
        WorkspaceResponse created = workspaceService.create(request, principal.getUsername());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<WorkspaceResponse> update(
        @PathVariable String id,
        @Valid @RequestBody WorkspaceRequest request
    ) {
        return ResponseEntity.ok(workspaceService.update(id, request));
    }

    /*
     * There is no DELETE /{id}: a workspace is never deleted (BR-NEW-D), so a DELETE here answers
     * 405. It is paused or archived through PATCH /{id}/status instead.
     */
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Administrator moves a workspace between ACTIVE, INACTIVE and ARCHIVED (never deleted); "
        + "a reason is required except for INACTIVE back to ACTIVE; INACTIVE and ARCHIVED are read-only")
    public ResponseEntity<WorkspaceResponse> changeStatus(
        @PathVariable String id,
        @Valid @RequestBody com.stemotion.domain.workspace.dto.WorkspaceDtos.ChangeWorkspaceStatusRequest request,
        @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(workspaceService.changeStatus(id, request, principal.getUsername()));
    }

    @GetMapping("/{id}/members")
    public ResponseEntity<List<MemberResponse>> members(@PathVariable String id) {
        return ResponseEntity.ok(workspaceService.findMembers(id));
    }

    /*
     * Members are the Leader's to manage (defense round 2): an administrator approves organisations
     * and locks accounts or workspaces, but does not add or remove anyone in a workspace.
     */
    @PostMapping("/{id}/members")
    @PreAuthorize("@workspaceAccess.leads(#id, authentication.name)")
    @Operation(summary = "Leader adds a person by Gmail or account name: seated at once if they have an account, "
        + "otherwise allowed to sign in and seated at their first Google sign-in")
    public ResponseEntity<AddMemberResult> addMember(
        @PathVariable String id,
        @Valid @RequestBody AddMemberByLoginRequest request,
        @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(membership.add(id, request, principal.getUsername()));
    }

    @GetMapping("/{id}/members/pending")
    @PreAuthorize("@workspaceAccess.isLeader(#id, authentication.name)")
    @Operation(summary = "People added by Gmail who have not signed in yet (Leader, or an administrator)")
    public ResponseEntity<List<PendingMemberResponse>> pendingMembers(@PathVariable String id) {
        return ResponseEntity.ok(membership.waitingFor(id));
    }

    @DeleteMapping("/{id}/members/pending/{pendingId}")
    @PreAuthorize("@workspaceAccess.leads(#id, authentication.name)")
    @Operation(summary = "Leader cancels a seat that is waiting for a first sign-in")
    public ResponseEntity<Void> cancelPendingMember(@PathVariable String id, @PathVariable String pendingId,
                                                    @AuthenticationPrincipal UserDetails principal) {
        membership.cancelWaiting(id, pendingId, principal.getUsername());
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/members/{memberId}")
    @Operation(summary = "Leader changes a member's status or hands over the Leader designation (one per workspace: appointing transfers it); an administrator only appoints a Leader when the workspace has none who can act; the role is fixed when the member joins (409 ROLE_LOCKED if a different role is sent)")
    public ResponseEntity<MemberResponse> updateMember(
        @PathVariable String id,
        @PathVariable String memberId,
        @RequestBody UpdateMemberRequest request,
        @AuthenticationPrincipal UserDetails principal
    ) {
        return ResponseEntity.ok(workspaceService.updateMember(id, memberId, request, principal.getUsername()));
    }

    @DeleteMapping("/{id}/members/{memberId}")
    @PreAuthorize("@workspaceAccess.leads(#id, authentication.name)")
    @Operation(summary = "Leader removes a member from this workspace")
    public ResponseEntity<Void> removeMember(@PathVariable String id, @PathVariable String memberId) {
        workspaceService.removeMember(id, memberId);
        return ResponseEntity.noContent().build();
    }
}
