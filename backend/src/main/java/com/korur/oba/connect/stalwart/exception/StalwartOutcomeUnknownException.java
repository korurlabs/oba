package com.korur.oba.connect.stalwart.exception;

// 4. Internal
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

/**
 * A request may have reached the mail server, but no usable answer came back: it timed out, the connection broke, the
 * server failed, or its answer could not be read. The server may have done what was asked, so the caller looks before
 * it asks for the same again. Answers 502 {@link ExceptionDomainStalwartError#UPS_STALWART_UNAVAILABLE}, as any
 * failure without a usable answer does.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public class StalwartOutcomeUnknownException extends BadGatewayException {

    public StalwartOutcomeUnknownException() {
        super(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
    }
}
