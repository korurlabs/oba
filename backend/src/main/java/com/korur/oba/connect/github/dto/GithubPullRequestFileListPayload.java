package com.korur.oba.connect.github.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal

/**
 * The files a pull request changes.
 *
 * @param files    the files read
 * @param complete false when GitHub's limit of 3000 files was reached, so further files may be missing
 */
public record GithubPullRequestFileListPayload(
        List<GithubPullRequestFilePayload> files,
        boolean complete
) {
}
