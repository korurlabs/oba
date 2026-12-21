package com.korur.oba.connect.outbox.service;

// 4. Internal
import com.korur.oba.connect.outbox.entity.OutboxEvent;

/**
 * Write operations for outbox dead letter events.
 */
public interface OutboxDeadEventService {

    /**
     * Moves a permanently failed outbox event to the dead letter table.
     * Maps the event to an {@code OutboxDeadEvent}, persists it, and deletes
     * the original from the active outbox table, in the transaction that claimed the event, so the
     * move and the failure it records commit or roll back together.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-22
     * @param event the outbox event that permanently failed, which already records the last failure
     */
    void moveToDeadLetter(OutboxEvent event);
}
