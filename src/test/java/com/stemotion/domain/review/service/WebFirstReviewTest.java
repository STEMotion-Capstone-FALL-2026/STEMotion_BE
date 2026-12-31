package com.stemotion.domain.review.service;

import com.stemotion.domain.auth.entity.SystemRole;

import com.stemotion.core.enums.StemEnums.FeedbackStatus;
import com.stemotion.core.enums.StemEnums.ScriptStatus;
import com.stemotion.core.enums.StemEnums.StemSubject;
import com.stemotion.core.enums.StemEnums.VideoStatus;
import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.auth.entity.User;
import com.stemotion.domain.auth.service.AuthService;
import com.stemotion.domain.production.entity.Clip;
import com.stemotion.domain.production.entity.Composition;
import com.stemotion.domain.production.entity.RenderJob;
import com.stemotion.domain.production.repository.PublicationRepository;
import com.stemotion.domain.review.dto.QaDtos.QaCheck;
import com.stemotion.domain.review.dto.QaDtos.QaFinding;
import com.stemotion.domain.review.dto.QaDtos.QaReport;
import com.stemotion.domain.review.dto.QaDtos.QaSeverity;
import com.stemotion.domain.production.service.ClipArtifactService;
import com.stemotion.domain.production.service.CompositionService;
import com.stemotion.domain.production.service.RenderService;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.entity.StatusHistory;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.project.service.StatusHistoryService;
import com.stemotion.domain.review.entity.FeedbackComment;
import com.stemotion.domain.review.repository.FeedbackCommentRepository;
import com.stemotion.domain.script.entity.ScriptVersion;
import com.stemotion.domain.script.repository.SceneRepository;
import com.stemotion.domain.script.service.ScriptService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class WebFirstReviewTest {

    final FeedbackCommentRepository comments = mock(FeedbackCommentRepository.class);
    final ClipProjectRepository projects = mock(ClipProjectRepository.class);
    final ScriptService scripts = mock(ScriptService.class);
    final AuthService auth = mock(AuthService.class);
    final ClipArtifactService clips = mock(ClipArtifactService.class);
    final StatusHistoryService history = mock(StatusHistoryService.class);
    final CompositionService compositions = mock(CompositionService.class);
    final RenderService renders = mock(RenderService.class);
    final ClipQaService qa = ClipQaServiceStubs.passing();
    final PublicationRepository publications = mock(PublicationRepository.class);
    final FeedbackService service = new FeedbackService(comments, mock(SceneRepository.class), projects, scripts,
        auth, clips, history, compositions, renders, qa, publications);

    ClipProject project;
    ScriptVersion version;
    Composition composition;
    User reviewer;

    @BeforeEach
    void setUp() {
        project = ClipProject.builder().title("Ohm").subject(StemSubject.Physics)
            .scriptStatus(ScriptStatus.APPROVED).videoStatus(VideoStatus.NOT_RENDERED).archived(false).build();
        project.setId("project");
        version = new ScriptVersion();
        version.setId("version");
        composition = Composition.builder().project(project).scriptVersion(version).revision(3).scenes("[]").build();
        composition.setId("composition");
        reviewer = User.builder().fullName("Reviewer").systemRole(SystemRole.USER).build();
        reviewer.setId("reviewer");
        when(scripts.getOrThrow("project")).thenReturn(project);when(scripts.lockOrThrow("project")).thenReturn(project);
        when(scripts.currentVersion(project)).thenReturn(version);
        when(auth.findUserOrThrow(anyString())).thenReturn(reviewer);
        when(compositions.ensure(eq(project), eq(version), anyString())).thenReturn(composition);
        when(compositions.renderInput(version)).thenReturn(new CompositionService.RenderInput(composition, 3, List.of()));
        when(clips.findCurrent(project, "version")).thenReturn(Optional.empty());
    }

    private Clip clipOfRevision(Integer revision) {
        RenderJob job = RenderJob.builder().project(project).compositionRevision(revision).build();
        Clip clip = Clip.builder().renderJob(job).videoUrl("https://clip").build();
        clip.setId("clip-" + revision);
        return clip;
    }

    @Test
    @DisplayName("the producer sends the composition for review without an MP4; it is frozen as IN_QA")
    void submitWithoutRendering() {
        service.submitForVideoReview("project", "producer");
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.IN_QA);
        verify(compositions).ensure(project, version, "producer");
        verify(history).record(eq(project), any(), eq(reviewer), org.mockito.ArgumentMatchers.contains("revision 3"));

        assertThatThrownBy(() -> service.submitForVideoReview("project", "producer"))
            .isInstanceOf(ApiException.class).hasMessageContaining("already in review");
    }

    @Test
    @DisplayName("a composition whose narrated scenes have no synced captions is not sent for review")
    void submitRefusesUnsyncedNarration() {
        java.util.Map<String, Object> synced = new java.util.HashMap<String, Object>(java.util.Map.of("narration", "Định luật Ôm",
            "captionWords", List.of(java.util.Map.of("text", "Định"), java.util.Map.of("text", "luật"), java.util.Map.of("text", "Ôm"))));
        java.util.Map<String, Object> unsynced = new java.util.HashMap<String, Object>(java.util.Map.of("narration", "Chưa đồng bộ"));
        when(compositions.renderInput(version)).thenReturn(new CompositionService.RenderInput(composition, 3, List.of(synced, unsynced)));

        assertThatThrownBy(() -> service.submitForVideoReview("project", "producer"))
            .isInstanceOfSatisfying(ApiException.class, ex -> {
                assertThat(ex.getCode()).isEqualTo("NARRATION_NOT_SYNCED");
                assertThat(ex.getMessage()).contains("cảnh 2");
            });
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.NOT_RENDERED);
        verify(history, never()).record(any(), any(), any(), anyString());
    }

    @Test
    @DisplayName("approving in the web player approves the composition revision and renders its MP4")
    void approveTheCompositionThenRender() {
        project.setVideoStatus(VideoStatus.IN_QA);
        service.approveVideo("project", "reviewer", "Đạt");
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.APPROVED);
        verify(history).recordReview(eq(project), any(), eq(reviewer), eq(StatusHistory.TargetType.COMPOSITION),
            eq("composition"), eq(StatusHistory.Decision.APPROVED), eq("Đạt"), eq("compositionRevision=3"));
        verify(renders).renderApproved("project", "reviewer");
    }

    @Test
    @DisplayName("a rendered clip of the reviewed revision is what gets approved, and nothing re-renders")
    void approveTheMatchingClip() {
        project.setVideoStatus(VideoStatus.IN_QA);
        when(clips.findCurrent(project, "version")).thenReturn(Optional.of(clipOfRevision(3)));
        service.approveVideo("project", "reviewer", null);
        verify(history).recordReview(eq(project), any(), eq(reviewer), eq(StatusHistory.TargetType.CLIP),
            eq("clip-3"), eq(StatusHistory.Decision.APPROVED), isNull());
        verifyNoInteractions(renders);
    }

    @Test
    @DisplayName("a clip of an earlier revision is not the reviewed composition")
    void staleClipDoesNotCount() {
        project.setVideoStatus(VideoStatus.IN_QA);
        when(clips.findCurrent(project, "version")).thenReturn(Optional.of(clipOfRevision(2)));
        service.approveVideo("project", "reviewer", null);
        verify(history).recordReview(eq(project), any(), eq(reviewer), eq(StatusHistory.TargetType.COMPOSITION),
            eq("composition"), eq(StatusHistory.Decision.APPROVED), isNull(), eq("compositionRevision=3"));
        verify(renders).renderApproved("project", "reviewer");
    }

    @Test
    @DisplayName("only the current clip's open notes and unscoped ones block approval")
    void gateCountsTheCurrentClipOnly() {
        project.setVideoStatus(VideoStatus.IN_QA);
        when(clips.findCurrent(project, "version")).thenReturn(Optional.of(clipOfRevision(3)));
        when(comments.countByProjectIdAndStatusAndParentIsNullAndClipIdIsNullAndSceneIsNull("project", FeedbackStatus.OPEN)).thenReturn(0L);
        when(comments.countByProjectIdAndStatusAndParentIsNullAndClipId("project", FeedbackStatus.OPEN, "clip-3")).thenReturn(2L);
        assertThatThrownBy(() -> service.approveVideo("project", "reviewer", null))
            .isInstanceOf(ApiException.class).hasMessageContaining("2 open review note");
        // Notes on another clip are never counted.
        verify(comments, never()).countByProjectIdAndStatus(anyString(), any());
    }

    @Test
    @DisplayName("sending back in the web player records the reason against the composition revision")
    void sendBackTheComposition() {
        project.setVideoStatus(VideoStatus.IN_QA);
        service.sendBackToProduction("project", "reviewer", "Sai đơn vị ở cảnh 2");
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.NOT_RENDERED);
        verify(history).recordReview(eq(project), any(), eq(reviewer), eq(StatusHistory.TargetType.COMPOSITION),
            eq("composition"), eq(StatusHistory.Decision.REJECTED), eq("Sai đơn vị ở cảnh 2"), eq("compositionRevision=3"));
    }

    @Test
    @DisplayName("exactly one open note on the current clip is enough to block approval")
    void oneOpenNoteBlocksApproval() {
        project.setVideoStatus(VideoStatus.IN_QA);
        when(clips.findCurrent(project, "version")).thenReturn(Optional.of(clipOfRevision(3)));
        when(comments.countByProjectIdAndStatusAndParentIsNullAndClipId("project", FeedbackStatus.OPEN, "clip-3")).thenReturn(1L);
        assertThatThrownBy(() -> service.approveVideo("project", "reviewer", null))
            .isInstanceOf(ApiException.class).hasMessageContaining("1 open review note");
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.IN_QA);
        verifyNoInteractions(renders);
    }

    @Test
    @DisplayName("a reason of one character is enough to send the composition back")
    void aOneCharacterReasonIsEnough() {
        project.setVideoStatus(VideoStatus.IN_QA);
        service.sendBackToProduction("project", "reviewer", " x ");
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.NOT_RENDERED);
        verify(history).recordReview(eq(project), any(), eq(reviewer), eq(StatusHistory.TargetType.COMPOSITION),
            eq("composition"), eq(StatusHistory.Decision.REJECTED), eq("x"), eq("compositionRevision=3"));
    }

    @Test
    @DisplayName("a reason of spaces only is no reason: 400 REVIEW_REASON_REQUIRED and the clip stays in review")
    void aReasonOfSpacesOnlyIsRefused() {
        project.setVideoStatus(VideoStatus.IN_QA);
        assertThatThrownBy(() -> service.sendBackToProduction("project", "reviewer", "   "))
            .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.getCode()).isEqualTo("REVIEW_REASON_REQUIRED"));
        assertNothingDecided();
    }

    private static QaReport failing(QaFinding... fails) {
        return new QaReport("project", false, fails.length, 0, List.of(fails));
    }

    private static final QaFinding TOO_SHORT = new QaFinding(QaCheck.DURATION_BOUNDS, QaSeverity.FAIL, null,
        "Clip chỉ dài 12s, ngắn hơn mức tối thiểu 20s.", "Kéo dài các phân cảnh.");

    private void assertNothingDecided() {
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.IN_QA);
        verify(projects, never()).save(any());
        verify(history, never()).recordReview(any(), any(), any(), any(), any(), any(), any());
        verify(history, never()).recordReview(any(), any(), any(), any(), any(), any(), any(), any());
        verifyNoInteractions(renders);
    }

    @Test
    @DisplayName("a composition failing QA is not sent for review: 400 QA_FAILED with the findings, the status stays")
    void submitRefusedWhenTheCompositionFailsQa() {
        when(qa.runOnComposition("project")).thenReturn(failing(TOO_SHORT));
        for (VideoStatus status : List.of(VideoStatus.NOT_RENDERED, VideoStatus.RENDERING)) {
            project.setVideoStatus(status);
            assertThatThrownBy(() -> service.submitForVideoReview("project", "producer"))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(org.springframework.http.HttpStatus.BAD_REQUEST);
                    assertThat(e.getCode()).isEqualTo("QA_FAILED");
                    // The producer fixes the clip; only the reviewer's refusal says to send it back.
                    assertThat(e.getMessage()).contains("1 lỗi").contains("Sửa").doesNotContain("Trả clip về");
                    assertThat(e.getDetails()).containsEntry("failCount", 1).containsKey("findings");
                });
            assertThat(project.getVideoStatus()).isEqualTo(status);
        }
        verify(projects, never()).save(any());
        verify(history, never()).record(any(), any(), any(), anyString());
    }

    @Test
    @DisplayName("QA warnings do not stop the producer from sending the composition for review")
    void submitAllowsQaWarnings() {
        when(qa.runOnComposition("project")).thenReturn(new QaReport("project", true, 0, 1,
            List.of(new QaFinding(QaCheck.CONTRAST_READABILITY, QaSeverity.WARN, "s1", "Màu nhạt.", null))));
        service.submitForVideoReview("project", "producer");
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.IN_QA);
    }

    @Test
    @DisplayName("a finding about a rendered MP4 does not stop the composition from being sent for review")
    void submitIgnoresFindingsOfTheRenderedMp4() {
        when(clips.findCurrent(project, "version")).thenReturn(Optional.of(clipOfRevision(3)));
        when(qa.run("project")).thenReturn(failing(new QaFinding(QaCheck.CAPTION_SYNC, QaSeverity.FAIL, "s2",
            "Phụ đề kéo dài 4.6s, quá thời lượng phân cảnh 4.0s.", "Tăng thời lượng phân cảnh.")));
        service.submitForVideoReview("project", "producer");
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.IN_QA);
        verify(qa).runOnComposition("project");
    }

    @Test
    @DisplayName("a composition failing QA (12 s < 20 s) is not approved: 400 QA_FAILED with the findings, nothing changes")
    void approvalRefusedWhenTheCompositionFailsQa() {
        project.setVideoStatus(VideoStatus.IN_QA);
        when(qa.runOnComposition("project")).thenReturn(failing(TOO_SHORT,
            new QaFinding(QaCheck.CONTRAST_READABILITY, QaSeverity.WARN, "s1", "Màu nhạt.", null)));
        assertThatThrownBy(() -> service.approveVideo("project", "reviewer", "Đạt"))
            .isInstanceOfSatisfying(ApiException.class, e -> {
                assertThat(e.getStatus()).isEqualTo(org.springframework.http.HttpStatus.BAD_REQUEST);
                assertThat(e.getCode()).isEqualTo("QA_FAILED");
                assertThat(e.getMessage()).contains("1 lỗi");
                assertThat(e.getDetails()).containsEntry("failCount", 1);
                @SuppressWarnings("unchecked")
                List<java.util.Map<String, Object>> findings = (List<java.util.Map<String, Object>>) e.getDetails().get("findings");
                assertThat(findings).singleElement().satisfies(f -> {
                    assertThat(f).containsEntry("check", "DURATION_BOUNDS");
                    assertThat(f).containsEntry("message", "Clip chỉ dài 12s, ngắn hơn mức tối thiểu 20s.");
                    assertThat(f).containsEntry("suggestion", "Kéo dài các phân cảnh.");
                });
            });
        assertNothingDecided();
        verify(qa, never()).run(anyString());
    }

    @Test
    @DisplayName("approving in the web player checks the composition; a missing MP4 does not block")
    void webFirstApprovalIgnoresTheMissingRender() {
        project.setVideoStatus(VideoStatus.IN_QA);
        when(qa.runOnComposition("project")).thenReturn(failing(new QaFinding(QaCheck.RENDER_FRESHNESS, QaSeverity.FAIL,
            null, "Dự án chưa có video đã kết xuất.", "Kết xuất video trước khi xuất bản.")));
        service.approveVideo("project", "reviewer", "Đạt");
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.APPROVED);
        verify(renders).renderApproved("project", "reviewer");
    }

    @Test
    @DisplayName("a rendered clip is checked as rendered: a caption FAIL blocks its approval")
    void renderedClipFailingQaIsNotApproved() {
        project.setVideoStatus(VideoStatus.IN_QA);
        when(clips.findCurrent(project, "version")).thenReturn(Optional.of(clipOfRevision(3)));
        when(qa.run("project")).thenReturn(failing(new QaFinding(QaCheck.CAPTION_SYNC, QaSeverity.FAIL, "s2",
            "Phụ đề kéo dài 4.6s, quá thời lượng phân cảnh 4.0s.", "Tăng thời lượng phân cảnh.")));
        assertThatThrownBy(() -> service.approveVideo("project", "reviewer", null))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("QA_FAILED"));
        assertNothingDecided();
        verify(qa, never()).runOnComposition(anyString());
    }

    @Test
    @DisplayName("an approved clip that cannot be published is sent back to production with the reason")
    void sendBackFromApproved() {
        project.setVideoStatus(VideoStatus.APPROVED);
        when(clips.findCurrent(project, "version")).thenReturn(Optional.of(clipOfRevision(3)));
        service.sendBackToProduction("project", "reviewer", "Phụ đề lệch lời đọc, cần sửa");
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.NOT_RENDERED);
        verify(projects).save(project);
        verify(history).recordReview(eq(project), any(), eq(reviewer), eq(StatusHistory.TargetType.CLIP),
            eq("clip-3"), eq(StatusHistory.Decision.REJECTED), eq("Phụ đề lệch lời đọc, cần sửa"));
    }

    @Test
    @DisplayName("an approved clip is not sent back while its MP4 renders: the render would put it back in QA")
    void sendBackWaitsForTheApprovedRender() {
        project.setVideoStatus(VideoStatus.APPROVED);
        when(renders.hasActiveRender("project")).thenReturn(true);
        assertThatThrownBy(() -> service.sendBackToProduction("project", "reviewer", "Sai"))
            .isInstanceOfSatisfying(ApiException.class, e -> {
                assertThat(e.getStatus()).isEqualTo(org.springframework.http.HttpStatus.CONFLICT);
                assertThat(e.getCode()).isEqualTo("RENDER_IN_PROGRESS");
            });
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.APPROVED);
        verify(projects, never()).save(any());
    }

    @Test
    @DisplayName("an approved clip that already has a publication is not sent back")
    void sendBackRefusedOnceAPublicationExists() {
        project.setVideoStatus(VideoStatus.APPROVED);
        when(publications.existsByProjectId("project")).thenReturn(true);
        assertThatThrownBy(() -> service.sendBackToProduction("project", "reviewer", "Sai"))
            .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("ALREADY_PUBLISHED"));
        assertThat(project.getVideoStatus()).isEqualTo(VideoStatus.APPROVED);
    }

    @Test
    @DisplayName("published, withdrawn or not yet submitted clips are still not sent back")
    void sendBackOnlyFromQaOrApproved() {
        for (VideoStatus status : List.of(VideoStatus.PUBLISHED, VideoStatus.WITHDRAWN, VideoStatus.NOT_RENDERED, VideoStatus.RENDERING)) {
            project.setVideoStatus(status);
            assertThatThrownBy(() -> service.sendBackToProduction("project", "reviewer", "Sai"))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(org.springframework.http.HttpStatus.BAD_REQUEST);
                    assertThat(e.getMessage()).contains("chưa xuất bản");
                });
            assertThat(project.getVideoStatus()).isEqualTo(status);
        }
        verify(projects, never()).save(any());
    }

    @Test
    @DisplayName("a reply joins the thread of its note, and resolving records who and when")
    void repliesAndResolveAudit() {
        FeedbackComment note = FeedbackComment.builder().project(project).author(reviewer).timestampSec(4.0)
            .clipId("clip-3").content("Chữ quá nhỏ").status(FeedbackStatus.OPEN).build();
        note.setId("note");
        FeedbackComment earlierReply = FeedbackComment.builder().project(project).author(reviewer).parent(note)
            .content("Đã sửa").status(FeedbackStatus.OPEN).build();
        earlierReply.setId("reply-1");
        when(comments.findById("note")).thenReturn(Optional.of(note));
        when(comments.findById("reply-1")).thenReturn(Optional.of(earlierReply));
        when(comments.save(any())).thenAnswer(i -> i.getArgument(0));

        var reply = service.reply("reply-1", "  Cảm ơn ", "producer");
        assertThat(reply.parentId()).isEqualTo("note");
        assertThat(reply.clipId()).isEqualTo("clip-3");
        assertThat(reply.timestampSec()).isEqualTo(4.0);
        assertThat(reply.content()).isEqualTo("Cảm ơn");

        var resolved = service.resolve("note", "producer");
        assertThat(resolved.status()).isEqualTo(FeedbackStatus.RESOLVED);
        assertThat(resolved.resolvedByName()).isEqualTo("Reviewer");
        assertThat(resolved.resolvedAt()).isNotNull();

        var reopened = service.reopen("note");
        assertThat(reopened.resolvedByName()).isNull();

        assertThatThrownBy(() -> service.resolve("reply-1", "producer"))
            .isInstanceOf(ApiException.class).hasMessageContaining("reply");
    }

    @Test
    @DisplayName("a clip pin is scoped to the render being reviewed")
    void newPinsAreScopedToTheCurrentClip() {
        when(clips.findCurrent(project, "version")).thenReturn(Optional.of(clipOfRevision(3)));
        when(comments.save(any())).thenAnswer(i -> i.getArgument(0));
        var created = service.create("project",
            new com.stemotion.domain.review.dto.FeedbackDtos.FeedbackRequest(12.5, null, "Âm thanh lệch", null), "reviewer");
        assertThat(created.clipId()).isEqualTo("clip-3");
    }

    @Test
    @DisplayName("a page of notes brings each note's replies and counts notes only")
    void pagedNotesKeepTheirThreads() {
        java.util.List<FeedbackComment> notes = new java.util.ArrayList<>();
        java.util.List<FeedbackComment> replies = new java.util.ArrayList<>();
        for (int i = 0; i < 2; i++) {
            FeedbackComment note = FeedbackComment.builder().project(project).author(reviewer).timestampSec((double) i)
                .content("note " + i).status(FeedbackStatus.OPEN).build();
            note.setId("note-" + i);
            notes.add(note);
            FeedbackComment reply = FeedbackComment.builder().project(project).author(reviewer).parent(note)
                .content("reply " + i).status(FeedbackStatus.OPEN).build();
            reply.setId("reply-" + i);
            replies.add(reply);
        }
        var pageable = org.springframework.data.domain.PageRequest.of(0, 2);
        // The page of notes (3 in all) is cut in SQL; no status or clip filter is applied.
        when(comments.findRootPage(eq("project"), eq(true), any(), eq(true), anyString(), eq(pageable)))
            .thenReturn(new org.springframework.data.domain.PageImpl<>(notes, pageable, 3));
        when(comments.findRepliesOf(List.of("note-0", "note-1"))).thenReturn(replies);

        var page = service.findByProject("project", null, null, com.stemotion.core.web.PageParams.of(0, 2).orElseThrow());
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).extracting(r -> r.id()).containsExactly("note-0", "note-1", "reply-0", "reply-1");
        verify(comments, never()).findForProjectWithPeople(anyString());
    }
}
