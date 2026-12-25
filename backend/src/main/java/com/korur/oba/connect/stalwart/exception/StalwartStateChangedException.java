package com.korur.oba.connect.stalwart.exception;

// 2. Third-party
import lombok.Getter;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

/**
 * The mailbox changed since the caller looked at it, so the mail server sent nothing. The caller looks again: the
 * change can be the very mail it was about to send. Answers 502
 * {@link ExceptionDomainStalwartError#UPS_STALWART_UNAVAILABLE} when no caller does.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Getter
public class StalwartStateChangedException extends BadGatewayException {

    // The copy that was made and not sent; none when the server did not even make it.
    private final List<String> unsentEmailIds;

    /**
     * Creates the exception.
     *
     * @param unsentEmailIds the copy that was made and not sent, or none
     */
    public StalwartStateChangedException(List<String> unsentEmailIds) {
        super(ExceptionDomainStalwartError.UPS_STALWART_UNAVAILABLE);
        this.unsentEmailIds = unsentEmailIds;
    }
}
