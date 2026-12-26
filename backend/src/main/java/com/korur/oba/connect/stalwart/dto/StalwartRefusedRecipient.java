package com.korur.oba.connect.stalwart.dto;

// 2. Third-party
import lombok.Builder;

// 4. Internal
import com.korur.oba.connect.stalwart.constant.StalwartConstant;

/**
 * An address the mail server did not take a mail for, and why.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 * @param address the address
 * @param reply   what the server says, which starts with its number for the reason; empty when it says nothing
 */
@Builder
public record StalwartRefusedRecipient(String address, String reply) {

    /**
     * Tells whether the address itself is wrong. Any other refusal can be gone at the next try.
     *
     * @return whether the server will never take mail for it
     */
    public boolean isWrongAddress() {
        return reply.startsWith(StalwartConstant.REPLY_LASTING);
    }

    /**
     * Tells whether the sender has written to too many people in the last hour. Nothing is wrong with the address.
     *
     * @return whether the server refused it for that
     */
    public boolean isOverLimit() {
        return reply.startsWith(StalwartConstant.REPLY_OVER_LIMIT);
    }
}
