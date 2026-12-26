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
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.validator.MailboxValidator;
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
 * @updated 2026-12-25
 */
@Component
public class MailTransferLimiter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailTransferLimiter.class);

    private final MailboxValidator mailboxValidator;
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
     * @param mailboxValidator refuses who gets no turn
     * @param loggingService   the logging service
     */
    @Autowired
    public MailTransferLimiter(MailboxValidator mailboxValidator, LoggingService loggingService) {
        this(mailboxValidator, loggingService, MailboxConstant.TRANSFER_WAIT);
    }

    // A length of time is no bean, and a test cannot wait for the real one
    MailTransferLimiter(MailboxValidator mailboxValidator, LoggingService loggingService, Duration maxWait) {
        this.mailboxValidator = mailboxValidator;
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
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.TRANSFER_WAITING, accountId);
        // Take a turn that is free, or the one that comes free in time
        boolean hasTurn = take(() -> isUploadFree(accountId), () -> uploads.add(accountId), accountId);
        // Whoever has none is told when to try again
        mailboxValidator.ensureTurn(hasTurn, accountId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.TRANSFER_STARTED, accountId);
        return () -> giveBack(() -> uploads.remove(accountId));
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
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.TRANSFER_WAITING, accountId);
        // Only the files make a mail large
        int places = countPlaces(email.hasFiles());
        // Take a turn that is free, or the one that comes free in time
        boolean hasTurn = take(() -> isMailFree(places), () -> mails += places, accountId);
        // Whoever has none is told when to try again
        mailboxValidator.ensureTurn(hasTurn, accountId);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.TRANSFER_STARTED, accountId);
        return () -> giveBack(() -> mails -= places);
    }

    private boolean isUploadFree(String accountId) {
        // A few for everybody, and fewer for one person
        return uploads.size() < MailboxConstant.UPLOADS_MAX
                && Collections.frequency(uploads, accountId) < MailboxConstant.UPLOADS_PER_PERSON_MAX;
    }

    private boolean isMailFree(int places) {
        // One at a time for everybody
        return mails + places <= MailboxConstant.MAILS_WITH_FILES_MAX;
    }

    private int countPlaces(boolean hasFiles) {
        // A mail without files takes no place, so it never waits
        if (hasFiles) {
            return 1;
        }
        return 0;
    }

    private boolean take(BooleanSupplier isFree, Runnable enter, String accountId) {
        lock.lock();
        try {
            long left = maxWait.toNanos();
            // With as many waiting as may, the next one gets a free turn or none
            if (waiting.size() >= MailboxConstant.TRANSFERS_WAITING_MAX
                    || Collections.frequency(waiting, accountId) >= MailboxConstant.TRANSFERS_WAITING_PER_PERSON_MAX) {
                left = 0;
            }
            waiting.add(accountId);
            // The lock is free for the others during the wait
            while (!isFree.getAsBoolean() && left > 0) {
                left = isLeft.awaitNanos(left);
            }
            // The time was over before a turn came free
            if (!isFree.getAsBoolean()) {
                return false;
            }
            enter.run();
            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.TRANSFER_INTERRUPTED,
                    accountId);
            return false;
        } finally {
            waiting.remove(accountId);
            lock.unlock();
        }
    }

    private void giveBack(Runnable leave) {
        lock.lock();
        try {
            leave.run();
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
