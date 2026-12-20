package com.korur.oba.shrine.device.enums;

/**
 * Purpose:
 * The kind of a message a managed Mac sends, on its check-in or its connect path.
 *
 * Bigger picture:
 * The checks shared by both paths (a live device, the signer's own enrollment, a renewal of the same
 * Mac) name the refused message in their log line by this kind, so they serve either path unchanged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public interface DeviceMessageKind {

    /**
     * Purpose:
     * Returns the name of the kind, as it appears in log lines.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the name
     */
    String name();
}
