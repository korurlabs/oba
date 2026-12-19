package com.korur.oba.connect.eurooffice.constant;

// 3. Java SDK
import java.time.Duration;

/**
 * Settings of the Euro Office editor protocol: the property prefix, the token rules, the only path an
 * edited file is fetched from, and the timeouts of that fetch.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class EuroOfficeConstant {

    private EuroOfficeConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String PROPERTIES_PREFIX = "oba.integrations.euro-office";

    // HS256 needs a key of at least 256 bits; a shorter secret leaves the integration off.
    public static final int MIN_SECRET_BYTES = 32;

    // A signed editor config is used once, right after it is fetched, so it lives only minutes.
    public static final Duration TOKEN_LIFETIME = Duration.ofMinutes(5);

    // The editor server's and Oba's clocks may differ a little; an expiry is read with this tolerance.
    public static final Duration CLOCK_SKEW = Duration.ofMinutes(1);

    // The editor server serves an edited file under this path, signed in its query; nothing else is fetched.
    public static final String EDITED_FILE_PATH_PREFIX = "/cache/files/";
    public static final String PATH_PARENT_SEGMENT = "..";
    public static final String PATH_SEPARATOR = "/";

    public static final long DEFAULT_MAX_FILE_BYTES = 100L * 1024 * 1024;
    public static final int COPY_BUFFER_BYTES = 8192;
    public static final String TEMP_FILE_PREFIX = "euro-office-";
    public static final String TEMP_FILE_SUFFIX = ".edited";

    public static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    // A file of up to 100 MiB inside the cluster; the timeout bounds each read, not the whole transfer.
    public static final Duration READ_TIMEOUT = Duration.ofSeconds(60);

    // Statuses of the save callback, as the editor protocol numbers them.
    public static final int CALLBACK_STATUS_EDITING = 1;
    public static final int CALLBACK_STATUS_READY_FOR_SAVING = 2;
    public static final int CALLBACK_STATUS_SAVE_ERROR = 3;
    public static final int CALLBACK_STATUS_CLOSED_UNCHANGED = 4;
    public static final int CALLBACK_STATUS_FORCE_SAVED = 6;
    public static final int CALLBACK_STATUS_FORCE_SAVE_ERROR = 7;

    // The answer to a callback: 0 handled; anything else makes the editor server keep the changes and report it.
    public static final int CALLBACK_ANSWER_HANDLED = 0;
    public static final int CALLBACK_ANSWER_FAILED = 1;

    // Field names of the callback payload.
    public static final String CALLBACK_FIELD_KEY = "key";
    public static final String CALLBACK_FIELD_STATUS = "status";
    public static final String CALLBACK_FIELD_URL = "url";
    public static final String CALLBACK_FIELD_USERS = "users";
    public static final String CALLBACK_FIELD_FILETYPE = "filetype";
}
