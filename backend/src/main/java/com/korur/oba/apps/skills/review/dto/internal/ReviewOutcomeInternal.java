package com.korur.oba.apps.skills.review.dto.internal;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.review.entity.Review;
import com.korur.oba.apps.skills.version.entity.Version;

/**
 * What a decision on a version in review wrote, the same for a person and for the reviewer agent: the version as the
 * decision left it, the review row, and the releases an approval wrote.
 *
 * @param version  the version after the decision: APPROVED, back to DRAFT after a rejection, or still IN_REVIEW
 *                 after a comment
 * @param review   the stored review row
 * @param releases the releases an approval wrote; empty for a rejection or a comment
 */
public record ReviewOutcomeInternal(Version version, Review review, List<Release> releases) {
}
