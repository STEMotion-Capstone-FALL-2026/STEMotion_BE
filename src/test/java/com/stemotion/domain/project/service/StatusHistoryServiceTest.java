package com.stemotion.domain.project.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.project.entity.ProjectStatus;
import com.stemotion.domain.project.repository.StatusHistoryRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The lifecycle from the project proposal:
 * Draft → Script Review → Approved → In Production → Clip Review → Published,
 * with a return path from Script Review back to Draft. Published → Withdrawn (BR-NEW-E) is final:
 * nothing leaves Withdrawn but archiving.
 */
class StatusHistoryServiceTest {

    private final StatusHistoryService service =
        new StatusHistoryService(Mockito.mock(StatusHistoryRepository.class));

    @ParameterizedTest
    @CsvSource({
        "DRAFT,          SCRIPT_REVIEW",
        "SCRIPT_REVIEW,  APPROVED",
        "SCRIPT_REVIEW,  DRAFT",
        "APPROVED,       IN_PRODUCTION",
        "IN_PRODUCTION,  CLIP_REVIEW",
        "CLIP_REVIEW,    PUBLISHED",
        "CLIP_REVIEW,    IN_PRODUCTION",
        "PUBLISHED,      ARCHIVED",
        "PUBLISHED,      WITHDRAWN",
        "WITHDRAWN,      ARCHIVED"
    })
    @DisplayName("allows every edge of the lifecycle")
    void allowsValidTransitions(ProjectStatus from, ProjectStatus to) {
        assertThatCode(() -> service.validateTransition(from, to)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({
        "DRAFT,          APPROVED",
        "DRAFT,          PUBLISHED",
        "DRAFT,          IN_PRODUCTION",
        "SCRIPT_REVIEW,  PUBLISHED",
        "APPROVED,       PUBLISHED",
        "IN_PRODUCTION,  PUBLISHED",
        "PUBLISHED,      DRAFT",
        "DRAFT,          WITHDRAWN",
        "APPROVED,       WITHDRAWN",
        "CLIP_REVIEW,    WITHDRAWN",
        "WITHDRAWN,      WITHDRAWN",
        "WITHDRAWN,      PUBLISHED",
        "WITHDRAWN,      CLIP_REVIEW",
        "WITHDRAWN,      IN_PRODUCTION",
        "WITHDRAWN,      APPROVED",
        "WITHDRAWN,      SCRIPT_REVIEW",
        "WITHDRAWN,      DRAFT"
    })
    @DisplayName("refuses to skip a stage of the lifecycle")
    void rejectsSkippedStages(ProjectStatus from, ProjectStatus to) {
        assertThatThrownBy(() -> service.validateTransition(from, to))
            .isInstanceOf(ApiException.class)
            .hasMessageContaining("Invalid state transition");
    }

    @Test
    @DisplayName("a draft cannot be approved without a review")
    void draftCannotJumpToApproved() {
        assertThatThrownBy(() -> service.validateTransition(ProjectStatus.DRAFT, ProjectStatus.APPROVED))
            .isInstanceOf(ApiException.class)
            .hasMessageContaining("DRAFT")
            .hasMessageContaining("APPROVED");
    }

    @Test
    @DisplayName("BR-NEW-E: only a published clip is withdrawn, and a withdrawn clip only gets archived")
    void withdrawnIsFinal() {
        for (ProjectStatus from : ProjectStatus.values()) {
            if (from == ProjectStatus.PUBLISHED) {
                assertThatCode(() -> service.validateTransition(from, ProjectStatus.WITHDRAWN)).doesNotThrowAnyException();
            } else {
                assertThatThrownBy(() -> service.validateTransition(from, ProjectStatus.WITHDRAWN))
                    .isInstanceOf(ApiException.class);
            }
        }
        for (ProjectStatus to : ProjectStatus.values()) {
            if (to == ProjectStatus.ARCHIVED) continue;
            assertThatThrownBy(() -> service.validateTransition(ProjectStatus.WITHDRAWN, to))
                .isInstanceOf(ApiException.class);
        }
    }

    @Test
    @DisplayName("anything can be archived")
    void archivingIsAlwaysAllowed() {
        for (ProjectStatus from : ProjectStatus.values()) {
            assertThatCode(() -> service.validateTransition(from, ProjectStatus.ARCHIVED))
                .doesNotThrowAnyException();
        }
    }
}
