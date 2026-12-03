package com.stemotion.domain.review.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.collab.entity.CollabEnums.ContributionType;
import com.stemotion.domain.collab.repository.ContributionEventRepository;
import com.stemotion.domain.project.entity.ClipProject;
import com.stemotion.domain.project.entity.ProjectStatus;
import com.stemotion.domain.project.repository.StatusHistoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The person who decides on a script or a clip must not be one of the people who made it
 * (BR-NEW-B). Roles are fixed (BR-NEW-A), but this check does not trust that: it looks at who
 * actually wrote, submitted or produced the content, so any way round the role rules (a role
 * edited in the database, a member removed and added back, an administrator who is also a
 * reviewer) still ends here. Administrators are not exempt.
 *
 * <p>Called after the project row is locked and before the STEM review gate, so the people it
 * reads are those of the submission being decided.
 */
@Component
@RequiredArgsConstructor
public class ReviewIndependenceGuard {

    public static final String CODE = "SELF_REVIEW_FORBIDDEN";

    private final ContributionEventRepository contributions;
    private final StatusHistoryRepository histories;

    /**
     * Script review: the project owner (who created or proposed it) and everyone who has submitted
     * one of its script versions. The creator of the current version is deliberately not used: a
     * return opens the next version in the reviewer's name, so that would block the reviewer's
     * own next review.
     */
    public void requireIndependentScriptReviewer(ClipProject project, String reviewerId) {
        Set<String> authors = new LinkedHashSet<>();
        if (project.getOwner() != null) authors.add(project.getOwner().getId());
        authors.addAll(contributions.findActorIds(project.getId(), List.of(ContributionType.SCRIPT_SUBMITTED)));
        authors.addAll(histories.findMoversInto(project.getId(), ProjectStatus.SCRIPT_REVIEW));
        refuseIfAmong(authors, reviewerId, "script");
    }

    /**
     * Clip review: everyone who sent the clip for review, revised its composition, or requested
     * the render being reviewed. The composition's producer column is not used: approving or
     * returning a never-edited composition creates it in the reviewer's name.
     */
    public void requireIndependentVideoReviewer(ClipProject project, String reviewerId, String clipRequesterId) {
        Set<String> producers = new LinkedHashSet<>();
        producers.addAll(contributions.findActorIds(project.getId(), List.of(ContributionType.COMPOSITION_REVISED)));
        producers.addAll(histories.findMoversInto(project.getId(), ProjectStatus.CLIP_REVIEW));
        if (clipRequesterId != null) producers.add(clipRequesterId);
        refuseIfAmong(producers, reviewerId, "clip");
    }

    private static void refuseIfAmong(Set<String> makers, String reviewerId, String what) {
        if (reviewerId != null && makers.contains(reviewerId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, CODE,
                "You took part in making this " + what + ", so another reviewer must decide on it");
        }
    }
}
