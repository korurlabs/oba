package com.korur.oba.connect.outbox.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.outbox.constant.service.OutboxDeadEventServiceLogConstant;
import com.korur.oba.connect.outbox.entity.OutboxDeadEvent;
import com.korur.oba.connect.outbox.entity.OutboxEvent;
import com.korur.oba.connect.outbox.repository.OutboxDeadEventRepository;
import com.korur.oba.connect.outbox.repository.OutboxEventRepository;
import com.korur.oba.connect.outbox.service.OutboxDeadEventService;
import com.korur.oba.connect.outbox.util.OutboxEventUtil;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Moves permanently failed outbox events to the dead letter table.
 */
@Service
@RequiredArgsConstructor
public class OutboxDeadEventServiceImpl implements OutboxDeadEventService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OutboxDeadEventServiceImpl.class);

    private final OutboxDeadEventRepository outboxDeadEventRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final LoggingService loggingService;

    /**
     * Joins the transaction that claimed the event. The claim's update holds the event's row lock until
     * that transaction ends, so a separate transaction here would wait on the delete for a lock its own
     * caller never releases: the outbox job would hang for good, holding two connections, and with it
     * every other job on the one scheduler thread.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-18
     * @updated 2026-12-22
     */
    @Override
    @Transactional
    public void moveToDeadLetter(OutboxEvent event) {
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                OutboxDeadEventServiceLogConstant.DEAD_LETTER_MOVING, event.getId());

        OutboxDeadEvent deadEvent = OutboxEventUtil.toDeadEvent(event);
        deadEvent = outboxDeadEventRepository.save(deadEvent);

        outboxEventRepository.deleteById(event.getId());

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                OutboxDeadEventServiceLogConstant.DEAD_LETTER_MOVED,
                event.getId(), deadEvent.getId());
    }
}
