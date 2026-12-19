package com.korur.oba.connect.eurooffice.constant.client;

/**
 * Log messages of fetching edited files from the Euro Office server. They never hold the file address,
 * whose query carries the editor's signature.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class EuroOfficeClientLogConstant {

    private EuroOfficeClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String DOWNLOADING = "Downloading an edited file from Euro Office";
    public static final String DOWNLOADED = "Downloaded an edited file from Euro Office: {} bytes";
    public static final String NOT_CONFIGURED =
            "Edited file not fetched: the Euro Office integration is not configured";
    public static final String ADDRESS_REFUSED = "Edited file not fetched: the address is no Euro Office file path";
    public static final String STATUS_REFUSED = "Euro Office answered status {} for an edited file";
    public static final String FILE_TOO_LARGE = "Edited file refused: larger than {} bytes";
    public static final String UNREACHABLE = "Euro Office could not be reached for an edited file: {}";
    public static final String TEMP_FILE_FAILED = "Storing an edited file in a temporary file failed";
    public static final String TEMP_FILE_NOT_DELETED = "Deleting the temporary file of a refused edited file failed";
}
