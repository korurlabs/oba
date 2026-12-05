package com.korur.oba.connect.azure.constant.client;

/**
 * Shared values used by the Azure Blob Storage client.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class AzureBlobStorageClientConstant {

    private AzureBlobStorageClientConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // URL prefix of a storage endpoint served over TLS; only such endpoints get HTTPS-only SAS tokens
    public static final String HTTPS_URL_PREFIX = "https://";

    // Content-Disposition for a blob the browser may render in place, such as in a preview frame
    public static final String CONTENT_DISPOSITION_INLINE = "inline";

    // Content-Disposition for every other blob, so a signed link saves the file instead of rendering it
    public static final String CONTENT_DISPOSITION_ATTACHMENT = "attachment";

    // Top-level type of the image content types a browser can show inline
    public static final String IMAGE_TYPE = "image";

    // SVG is an image type that can carry script, so it is never served inline
    public static final String IMAGE_SVG_XML_VALUE = "image/svg+xml";
}
