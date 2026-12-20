package com.korur.oba.connect.nvd.constant.client;

/**
 * Log messages of {@link com.korur.oba.connect.nvd.client.NvdClient}.
 */
public final class NvdClientLogConstant {

    private NvdClientLogConstant() {
        // Private constructor to prevent instantiation
    }

    public static final String FETCHING_PAGE = "Fetching NVD CVEs of {}:{} changed from {} to {}, starting at {}";
    public static final String PAGE_FETCHED = "Fetched {} NVD CVEs of {}:{} of {} in the window";
    public static final String CVES_SKIPPED = "Left out {} malformed NVD CVEs of {}:{}: {}";
    public static final String FETCH_FAILED_STATUS = "Fetching NVD CVEs of {}:{} failed with status {}";
    public static final String FETCH_FAILED_IO = "Fetching NVD CVEs of {}:{} failed without an answer";
    public static final String ANSWER_TOO_LARGE = "NVD answer for {}:{} is larger than {} bytes";
    public static final String ANSWER_UNREADABLE = "NVD answer for {}:{} is not the JSON NVD publishes";
    public static final String WAIT_INTERRUPTED = "Waiting for NVD's rate limit before {}:{} was interrupted";
}
