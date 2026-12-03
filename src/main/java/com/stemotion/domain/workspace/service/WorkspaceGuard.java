package com.stemotion.domain.workspace.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.workspace.entity.Workspace;
import org.springframework.http.HttpStatus;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * BR-NEW-D: an INACTIVE or ARCHIVED workspace is read-only. Every write in it (projects, drafts,
 * submissions, decisions, renders, publications, notes, proposals, join requests, the YouTube
 * channel, AI calls) is refused with 409 WORKSPACE_READ_ONLY; reading stays open. The only
 * exceptions are a render callback (a result must never be lost) and cancelling a render.
 */
public final class WorkspaceGuard {

    public static final String READ_ONLY = "WORKSPACE_READ_ONLY";

    private WorkspaceGuard() {}

    public static void requireWritable(Workspace workspace) {
        if (workspace == null || !workspace.readOnly()) return;
        throw readOnly(workspace.getId(), workspace.getStatus().name());
    }

    /** The same check from a status read with SQL (STEM service). */
    public static void requireWritable(String workspaceId, String status) {
        if (status == null || "ACTIVE".equals(status)) return;
        throw readOnly(workspaceId, status);
    }

    private static ApiException readOnly(String workspaceId, String status) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("workspaceId", workspaceId);
        details.put("status", status);
        return new ApiException(HttpStatus.CONFLICT, READ_ONLY,
            "This workspace is " + status
                + ": it can be read, but nothing in it can change until an administrator reactivates it",
            details);
    }
}
