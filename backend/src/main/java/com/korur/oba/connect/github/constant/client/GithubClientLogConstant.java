package com.korur.oba.connect.github.constant.client;

/**
 * Log messages of the GitHub REST client. No message carries a token or the private key.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class GithubClientLogConstant {

    private GithubClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String OPERATION_LIST_REPOSITORIES = "list repositories";
    public static final String OPERATION_LIST_REPOSITORY_METADATA = "list repository metadata";
    public static final String OPERATION_LIST_PULL_REQUESTS = "list pull requests";
    public static final String OPERATION_SEARCH_PULL_REQUESTS = "search pull requests";
    public static final String OPERATION_GET_PULL_REQUEST = "get pull request";
    public static final String OPERATION_LIST_OPEN_PULL_REQUESTS = "list open pull requests";
    public static final String OPERATION_LIST_CLOSED_PULL_REQUESTS = "list closed pull requests";
    public static final String OPERATION_LIST_CONTRIBUTORS = "list contributors";
    public static final String OPERATION_LIST_REVIEWS = "list pull request reviews";
    public static final String OPERATION_LIST_REVIEW_COMMENTS = "list pull request review comments";
    public static final String OPERATION_LIST_ISSUE_COMMENTS = "list pull request conversation comments";
    public static final String OPERATION_LIST_WORKFLOW_RUNS = "list workflow runs of a commit";
    public static final String OPERATION_LIST_WORKFLOW_RUN_JOBS = "list jobs of a workflow run";
    public static final String OPERATION_READ_JOB_LOG = "read job log";
    public static final String OPERATION_LIST_PULL_REQUEST_COMMITS = "list pull request commits";
    public static final String OPERATION_LIST_PULL_REQUEST_FILES = "list pull request files";

    public static final String CALL_REFUSED_NOT_CONFIGURED =
            "GitHub call refused: the integration is not configured. Operation: {}";
    public static final String REPOSITORIES_LOADED = "Loaded {} GitHub repositories of the installation";
    public static final String REPOSITORY_METADATA_LOADED =
            "Loaded the metadata of {} GitHub repositories of the installation";
    public static final String REPOSITORY_LIST_TRUNCATED =
            "GitHub lists {} repositories of the installation, more than the {} one list may hold";
    public static final String REPOSITORY_OWNER_ABSENT = "GitHub listed a repository without its owner; left out";
    public static final String CONTRIBUTORS_LOADED = "Loaded {} GitHub contributors of {}";
    public static final String TOKEN_REJECTED_RETRYING =
            "GitHub rejected the installation token; fetching a new one and retrying once. Operation: {}";
    public static final String PULL_REQUEST_ABSENT = "GitHub has no pull request {} in {}";
    public static final String SEARCH_AUTHOR_UNKNOWN =
            "GitHub search refused an author filter; answering with an empty page. Repository: {}, Authors: {}";
    public static final String CALL_FAILED_STATUS = "GitHub call failed. Operation: {}, Status: {}";
    public static final String CALL_FAILED_IO = "GitHub call failed without an answer. Operation: {}";
    public static final String LIST_CAPPED = "GitHub list reached its limit of {} items, later ones are not read. "
            + "Operation: {}, Repository: {}";
    public static final String JOB_LOG_LOCATION_UNUSABLE =
            "GitHub answered the job log request without an https location. Repository: {}, Job: {}";
    public static final String JOB_LOG_DOWNLOAD_FAILED_STATUS =
            "Downloading a GitHub job log failed. Repository: {}, Job: {}, Status: {}";
    public static final String JOB_LOG_DOWNLOAD_FAILED_IO =
            "Downloading a GitHub job log failed without an answer. Repository: {}, Job: {}";
    public static final String JOB_LOG_READ = "Read {} lines of the GitHub job log {} of {}, complete: {}";
}
