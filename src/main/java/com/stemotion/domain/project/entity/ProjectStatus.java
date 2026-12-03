package com.stemotion.domain.project.entity;

public enum ProjectStatus {
    DRAFT,
    SCRIPT_REVIEW,
    APPROVED,
    IN_PRODUCTION,
    CLIP_REVIEW,
    PUBLISHED,
    ARCHIVED,
    /** BR-NEW-E: a published clip taken back, with a reason; nothing leaves this state but archiving. */
    WITHDRAWN
}
