package com.korur.oba.connect.stalwart.constant.client;

/**
 * Log messages of managing accounts on Stalwart. They name ids and domains, never a person's address.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class StalwartManagementClientLogConstant {

    private StalwartManagementClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String DOMAIN_FINDING = "Finding the mail domain {}";
    public static final String DOMAIN_FOUND = "Found the mail domain {}";
    public static final String DOMAIN_MISSING = "Stalwart does not have the mail domain {}";
    public static final String ACCOUNT_FINDING = "Finding an account in mail domain {}";
    public static final String ACCOUNT_FOUND = "Looked for accounts in mail domain {}: found={}";
    public static final String ACCOUNT_READING = "Reading account {}";
    public static final String ACCOUNT_READ = "Read account {}: found={}";
    public static final String ACCOUNT_CREATING = "Creating an account in mail domain {}";
    public static final String ACCOUNT_THERE_ALREADY = "Account {} has this address already";
    public static final String ACCOUNT_CREATED = "Created account {}";
    public static final String CONFLICT_AWAITED = "A change of an account met another one: attempt={}";
    public static final String CONFLICT_GIVEN_UP = "A change of an account met others every time: attempts={}";
    public static final String CONFLICT_WAIT_INTERRUPTED = "The wait to change an account again was interrupted";
    public static final String ACCOUNT_OPENING = "Opening account {}";
    public static final String ACCOUNT_OPENED = "Opened account {}";
    public static final String ACCESS_CHANGING = "Changing the access of account {}: blocked={}";
    public static final String ACCESS_CHANGED = "Changed the access of account {}: blocked={}";
    public static final String CHANGE_REFUSED = "Stalwart refused an account change: type={}";
    public static final String NOT_A_PERSON = "The Stalwart account with this address is not a person's: type={}";
    public static final String KEY_REFUSED = "Stalwart refused Oba's management key: cause={}";
    public static final String NOT_CONFIGURED = "Stalwart accounts cannot be managed: no address or no management key";
}
