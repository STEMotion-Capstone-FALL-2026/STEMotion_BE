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
 *
 * <p>Concurrency: a write reads the status under FOR SHARE on the workspace row (after locking its
 * project, if any), and a status change locks only that row. Writes do not block each other; a
 * status change waits for the writes already past their check, and a write that comes later waits
 * for the change and reads the new status. Pre-checks that run in a read-only transaction (before
 * a slow AI call, say) read the status without a lock; the write that follows checks again.
 */
public final class WorkspaceGuard {

    public static final String READ_ONLY = "WORKSPACE_READ_ONLY";

    private WorkspaceGuard() {}

    /** Whether the status should be read under FOR SHARE: inside a read-write transaction only. */
    public static boolean inWriteTransaction() {
        return org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()
            && !org.springframework.transaction.support.TransactionSynchronizationManager.isCurrentTransactionReadOnly();
    }

    public static void requireWritable(Workspace workspace) {
        if (workspace == null || !workspace.readOnly()) return;
        throw readOnly(workspace.getId(), workspace.getStatus().name());
    }

    /** The same check from a status read with SQL. */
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
