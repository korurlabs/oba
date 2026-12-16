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

    // Size of each block of a stream upload, so an upload holds at most this much per transfer in heap
    public static final long UPLOAD_BLOCK_SIZE_BYTES = 8L * 1024L * 1024L;

    // Largest file sent in one put; anything bigger goes up in blocks instead of being buffered whole
    public static final long UPLOAD_MAX_SINGLE_PUT_SIZE_BYTES = 8L * 1024L * 1024L;

    // Blocks in flight at once for one upload; with the block size this bounds the heap an upload uses
    public static final int UPLOAD_MAX_CONCURRENCY = 2;
}
