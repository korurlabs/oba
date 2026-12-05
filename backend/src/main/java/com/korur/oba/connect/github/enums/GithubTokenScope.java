package com.korur.oba.connect.github.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;

/**
 * The permissions an installation token is narrowed to. Each call asks for the scope that holds only
 * the permission GitHub requires for its endpoint, so a leaked or misused token reads no more than
 * that call needs. A token cannot hold a permission the App was not granted
 * (https://docs.github.com/en/rest/apps/apps#create-an-installation-access-token-for-an-app), so the
 * GitHub Actions reads keep a token of their own: asking for Actions must not stop pull request
 * sharing on an App that has not been granted it yet.
 */
public enum GithubTokenScope {

    // The repositories of the installation and their metadata only, for the compliance inventory.
    METADATA(Map.of(
            GithubConstant.PERMISSION_METADATA, GithubConstant.PERMISSION_READ)),

    // The repositories of the installation and their pull requests: sharing a pull request, and its
    // reviews, review and conversation comments, commits and changed files.
    PULL_REQUESTS(Map.of(
            GithubConstant.PERMISSION_PULL_REQUESTS, GithubConstant.PERMISSION_READ,
            GithubConstant.PERMISSION_METADATA, GithubConstant.PERMISSION_READ)),

    // Comparing two commits: the files a pushed head of an agent's pull request changes, and whether a head
    // is newer than another. GitHub serves a comparison only with Contents read, so only the approvals App,
    // installed on the repositories agents work in, asks for it; the reading App, installed on every
    // repository, is never granted it.
    CONTENTS(Map.of(
            GithubConstant.PERMISSION_CONTENTS, GithubConstant.PERMISSION_READ,
            GithubConstant.PERMISSION_METADATA, GithubConstant.PERMISSION_READ)),

    // The GitHub Actions workflow runs, their jobs and the jobs' logs.
    ACTIONS(Map.of(
            GithubConstant.PERMISSION_ACTIONS, GithubConstant.PERMISSION_READ,
            GithubConstant.PERMISSION_METADATA, GithubConstant.PERMISSION_READ)),

    // Posting the human approval check run and the failing checks on agents' pull requests. Only the
    // approvals App is granted Checks write; the App that reads pull requests is not, so a token of that App
    // can never post the check.
    CHECKS(Map.of(
            GithubConstant.PERMISSION_CHECKS, GithubConstant.PERMISSION_WRITE,
            GithubConstant.PERMISSION_METADATA, GithubConstant.PERMISSION_READ));

    private final Map<String, Object> tokenRequestBody;

    GithubTokenScope(Map<String, String> permissions) {
        this.tokenRequestBody = Map.of(GithubConstant.BODY_PERMISSIONS, permissions);
    }

    /**
     * Returns the body of the token request, which narrows the token below the App's own
     * permissions, so a later widening of the App does not widen what the application can do.
     *
     * @return {"permissions": {...}}
     */
    public Map<String, Object> tokenRequestBody() {
        return tokenRequestBody;
    }
}
