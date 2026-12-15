package com.stemotion.domain.workspace.controller;

import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.ApplicationSummary;
import com.stemotion.domain.workspace.entity.WorkspaceApplication;
import com.stemotion.domain.workspace.service.WorkspaceApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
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
}
