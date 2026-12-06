package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * Two commits compared: how the head relates to the base, and the files the head changes since the
 * merge base of the two, which is what a pull request of the head into the base shows.
 *
 * @param status   GitHub's answer: "ahead", "behind", "diverged" or "identical"
 * @param files    the files read
 * @param complete false when GitHub's limit of 300 files was reached, so further files may be missing
 */
public record GithubComparisonPayload(
        String status,
        List<GithubPullRequestFilePayload> files,
        boolean complete
) {
}
