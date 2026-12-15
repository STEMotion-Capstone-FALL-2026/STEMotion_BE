package com.stemotion.domain.notification;

import com.stemotion.domain.workspace.entity.WorkspaceRole;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * In-app notifications. A notice is announced inside the change that causes it and written only
 * after that change commits, in its own transaction; if writing fails (for instance the table is
 * not there yet) the notice is lost and logged, and the change stands.
 */
@Slf4j
@Service
public class InAppNotificationService {
    static final int INBOX_SIZE = 30;

    public record Item(String id, String projectId, String type, String title, String body,
                       OffsetDateTime createdAt, boolean read) {}

    public record Inbox(List<Item> items, long unread) {}

    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate ownTransaction;

    public InAppNotificationService(JdbcTemplate jdbc, ApplicationEventPublisher events, PlatformTransactionManager manager) {
        this.jdbc = jdbc;
        this.events = events;
        this.ownTransaction = new TransactionTemplate(manager);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** Call inside the change; the notice is written once it commits (at once when no transaction runs). */
    public void announce(InAppNotice notice) {
        events.publishEvent(notice);
    }

    /** A notice for the platform's administrators rather than a project's members. */
    record AdminNotice(String type, String title, String body) {}

    /** Tells every active administrator, once the change commits; the notice has no project. */
    public void announceToAdministrators(String type, String title, String body) {
        events.publishEvent(new AdminNotice(type, title, body));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void deliverToAdministrators(AdminNotice notice) {
        try {
            ownTransaction.executeWithoutResult(tx -> {
                for (String admin : jdbc.queryForList(
                        "select id::text from users where system_role='ADMIN' and status='ACTIVE'", String.class)) {
                    jdbc.update("insert into app_notifications(id,recipient_id,type,title,body) values (?,?,?,?,?)",
                        UUID.randomUUID().toString(), admin, notice.type(), cut(notice.title(), 200), cut(notice.body(), 1000));
                }
            });
        } catch (RuntimeException e) {
            log.warn("Administrator notice {} not written: {}", notice.type(), e.getMessage());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void deliver(InAppNotice notice) {
        try {
            ownTransaction.executeWithoutResult(tx -> write(notice));
        } catch (RuntimeException e) {
            log.warn("In-app notice {} for project {} not written: {}", notice.type(), notice.projectId(), e.getMessage());
        }
    }

    public Inbox inbox(String userId) {
        List<Item> items = jdbc.query("select id,project_id,type,title,body,created_at,read_at from app_notifications "
                + "where recipient_id=? order by created_at desc, id limit " + INBOX_SIZE,
            (rs, n) -> new Item(rs.getString("id"), rs.getString("project_id"), rs.getString("type"),
                rs.getString("title"), rs.getString("body"), rs.getObject("created_at", OffsetDateTime.class),
                rs.getTimestamp("read_at") != null),
            userId);
        Long unread = jdbc.queryForObject("select count(*) from app_notifications where recipient_id=? and read_at is null",
            Long.class, userId);
        return new Inbox(items, unread == null ? 0 : unread);
    }

    /** Someone else's notice id changes nothing. */
    public void markRead(String notificationId, String userId) {
        jdbc.update("update app_notifications set read_at=CURRENT_TIMESTAMP where id=? and recipient_id=? and read_at is null",
            notificationId, userId);
    }

    public void markAllRead(String userId) {
        jdbc.update("update app_notifications set read_at=CURRENT_TIMESTAMP where recipient_id=? and read_at is null", userId);
    }

    private void write(InAppNotice notice) {
        for (String recipient : recipients(notice.projectId(), notice)) {
            if (recipient.equals(notice.actorId())) continue;
            jdbc.update("insert into app_notifications(id,recipient_id,actor_id,project_id,type,title,body) values (?,?,?,?,?,?,?)",
                UUID.randomUUID().toString(), recipient, notice.actorId(), notice.projectId(), notice.type(),
                cut(notice.title(), 200), cut(notice.body(), 1000));
        }
    }

    /**
     * The same people who may open the project: its project members when it has any (V28), else
     * the active seats of its workspace. Ids are compared as text because production uses UUID.
     */
    private List<String> recipients(String projectId, InAppNotice notice) {
        List<Object> args = new ArrayList<>(List.of(projectId));
        String roleFilter = "";
        if (!notice.roles().isEmpty()) {
            roleFilter = " and m.role in (" + String.join(",", Collections.nCopies(notice.roles().size(), "?")) + ")";
            notice.roles().stream().map(WorkspaceRole::name).sorted().forEach(args::add);
        }
        Integer projectRows = jdbc.queryForObject("select count(*) from project_members where project_id::text=?",
            Integer.class, projectId);
        String sql = projectRows != null && projectRows > 0
            ? "select distinct m.user_id::text from project_members m where m.project_id::text=? and m.status='ACTIVE'" + roleFilter
            : "select distinct m.user_id::text from workspace_members m join clip_projects p on p.workspace_id=m.workspace_id "
                + "where p.id::text=? and m.status='ACTIVE'" + roleFilter;
        return jdbc.queryForList(sql, String.class, args.toArray());
    }

    private static String cut(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
