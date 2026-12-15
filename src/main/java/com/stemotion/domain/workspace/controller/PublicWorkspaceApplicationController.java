package com.stemotion.domain.workspace.controller;

import com.stemotion.core.security.PublicFormRateLimiter;
import com.stemotion.domain.workspace.dto.WorkspaceApplicationDtos.SubmitApplication;
import com.stemotion.domain.workspace.service.WorkspaceApplicationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/public/workspace-applications")
@RequiredArgsConstructor
@Tag(name = "Workspace applications")
public class PublicWorkspaceApplicationController {
    private final WorkspaceApplicationService applications;
    private final PublicFormRateLimiter limiter;

    @PostMapping
    @Operation(summary = "An organisation applies for a workspace; no sign-in, grants nothing until an administrator approves")
    public ResponseEntity<Map<String, String>> submit(@Valid @RequestBody SubmitApplication body, HttpServletRequest request) {
        String key = "ip:" + request.getRemoteAddr();
        limiter.check(key);
        // Only a stored application counts, so refused forms cannot close the form for everyone.
        if (applications.submit(body)) limiter.record(key);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(Map.of("status", "RECEIVED"));
    }
}
