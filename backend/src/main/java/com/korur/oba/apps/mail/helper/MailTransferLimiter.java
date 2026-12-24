package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.connect.stalwart.dto.StalwartNewEmail;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Lets only a few files at a time go to the mail server. It keeps everybody's mail and runs out of memory when too
 * many arrive together, which would end it for all. Whoever gets no turn soon is asked to try again. A request that
 * waits holds one of the threads that all of Oba works with, so only a few may wait and the next is refused at once.
 *
 * A file that waits is on the disk, where the server put it as it came in, and not in the memory of Oba.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
public class MailTransferLimiter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailTransferLimiter.class);

    private final LoggingService loggingService;
    private final Duration maxWait;
    private final ReentrantLock lock = new ReentrantLock(true);
    private final Condition isLeft = lock.newCondition();
    // The mailboxes a file is on its way for, once for each file
    private final List<String> uploads = new ArrayList<>();
    private int mails;
    // The mailboxes a request waits for, once for each request
    private final List<String> waiting = new ArrayList<>();

    /**
     * Creates the limiter.
     *
     * @param loggingService the logging service
     */
    @Autowired
    public MailTransferLimiter(LoggingService loggingService) {
        this(loggingService, MailboxConstant.TRANSFER_WAIT);
    }

    MailTransferLimiter(LoggingService loggingService, Duration maxWait) {
        this.loggingService = loggingService;
        this.maxWait = maxWait;
    }

    /**
     * Waits for a turn to pass a file on. Closing it gives the turn to the next one, so it belongs in a
     * try-with-resources, which also closes it after a failure.
     *
     * @param accountId the user's own mailbox
     * @return the turn
     * @throws TooManyRequestsException API_TRANSFERS_BUSY when none came in time, or too many wait already
     */
    public Turn enterUpload(String accountId) {
        lock.lock();
        try {
            waitUntil(() -> uploads.size() < MailboxConstant.UPLOADS_MAX
                    && Collections.frequency(uploads, accountId) < MailboxConstant.UPLOADS_PER_PERSON_MAX, accountId);
            uploads.add(accountId);
            return () -> leave(() -> uploads.remove(accountId));
        } finally {
            lock.unlock();
        }
    }

    /**
     * Waits for a turn to hand over a mail to keep or to send. A mail without files is small and goes at once.
     *
     * @param accountId the user's own mailbox
     * @param email     the mail
     * @return the turn, to be closed like the one of a file
     * @throws TooManyRequestsException API_TRANSFERS_BUSY when none came in time, or too many wait already
     */
    public Turn enterMail(String accountId, StalwartNewEmail email) {
        if (!email.hasFiles()) {
            return () -> { };
        }
        lock.lock();
        try {
            waitUntil(() -> mails < MailboxConstant.MAILS_WITH_FILES_MAX, accountId);
            mails++;
            return () -> leave(() -> mails--);
        } finally {
            lock.unlock();
        }
    }

    private void waitUntil(BooleanSupplier isFree, String accountId) {
        if (isFree.getAsBoolean()) {
            return;
        }
        if (waiting.size() >= MailboxConstant.TRANSFERS_WAITING_MAX
                || Collections.frequency(waiting, accountId) >= MailboxConstant.TRANSFERS_WAITING_PER_PERSON_MAX) {
            throw refuse(accountId);
        }
        long left = maxWait.toNanos();
        waiting.add(accountId);
        try {
            while (!isFree.getAsBoolean()) {
                if (left <= 0) {
                    throw refuse(accountId);
                }
                left = isLeft.awaitNanos(left);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw refuse(accountId);
        } finally {
            waiting.remove(accountId);
        }
    }

    private TooManyRequestsException refuse(String accountId) {
        loggingService.warn(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.TRANSFERS_BUSY, accountId,
                uploads.size(), mails, waiting.size());
        return new TooManyRequestsException(ExceptionDomainMailError.API_TRANSFERS_BUSY,
                MailboxConstant.TRANSFER_RETRY_AFTER);
    }

    private void leave(Runnable giveBack) {
        lock.lock();
        try {
            giveBack.run();
            // Everybody looks again: the one waiting longest may still have a file of their own on its way
            isLeft.signalAll();
        } finally {
            lock.unlock();
        }
    }

    /**
     * A turn, until it is closed.
     */
    @FunctionalInterface
    public interface Turn extends AutoCloseable {

        @Override
        void close();
    }
}
