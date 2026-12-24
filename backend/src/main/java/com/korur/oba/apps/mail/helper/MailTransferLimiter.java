package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Lets only a few files at a time go to the mail server. It keeps everybody's mail and runs out of memory when too
 * many arrive together, which would end it for all. Whoever gets no turn soon is asked to try again.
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
    // Those who wait longest are next
    private final ReentrantLock lock = new ReentrantLock(true);
    private final Condition isLeft = lock.newCondition();
    // Only mailboxes with a file on its way have an entry
    private final Map<String, Integer> runningByAccount = new HashMap<>();
    private int running;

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
     * Waits for a turn to pass files on. Closing it gives the turn to the next one, so it belongs in a
     * try-with-resources, which also closes it after a failure.
     *
     * @param accountId the user's own mailbox
     * @param hasFiles  whether there are any; a mail of text only is small and needs no turn
     * @return the turn
     * @throws TooManyRequestsException API_TRANSFERS_BUSY when none came in time
     */
    public Turn enter(String accountId, boolean hasFiles) {
        if (!hasFiles) {
            return new Turn(null);
        }
        lock.lock();
        try {
            long left = maxWait.toNanos();
            while (isBusy(accountId)) {
                if (left <= 0) {
                    throw refuse(accountId);
                }
                left = isLeft.awaitNanos(left);
            }
            running++;
            runningByAccount.merge(accountId, 1, Integer::sum);
            return new Turn(accountId);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw refuse(accountId);
        } finally {
            lock.unlock();
        }
    }

    private boolean isBusy(String accountId) {
        return running >= MailboxConstant.TRANSFERS_MAX
                || runningByAccount.getOrDefault(accountId, 0) >= MailboxConstant.TRANSFERS_PER_PERSON_MAX;
    }

    private TooManyRequestsException refuse(String accountId) {
        loggingService.warn(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.TRANSFERS_BUSY, accountId,
                runningByAccount.getOrDefault(accountId, 0), running);
        return new TooManyRequestsException(ExceptionDomainMailError.API_TRANSFERS_BUSY,
                MailboxConstant.TRANSFER_RETRY_AFTER);
    }

    private void leave(String accountId) {
        lock.lock();
        try {
            running--;
            int others = runningByAccount.get(accountId) - 1;
            if (others == 0) {
                runningByAccount.remove(accountId);
            } else {
                runningByAccount.put(accountId, others);
            }
            // Everybody looks again: the one waiting longest may still have two files of their own on the way
            isLeft.signalAll();
        } finally {
            lock.unlock();
        }
    }

    /**
     * A turn to pass files on, until it is closed.
     */
    public final class Turn implements AutoCloseable {

        private final String accountId;

        private Turn(String accountId) {
            this.accountId = accountId;
        }

        @Override
        public void close() {
            if (accountId != null) {
                leave(accountId);
            }
        }
    }
}
