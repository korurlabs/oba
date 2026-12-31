package com.korur.oba.connect.google.client;

// 3. Java SDK
import java.time.Duration;

/**
 * Purpose:
 * Waits before a call to Google is repeated. Production waits on the calling thread; tests record the wait.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2026-12-31
 */
@FunctionalInterface
public interface GooglePause {

    /**
     * Purpose:
     * Waits for the given time.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param wait how long to wait
     * @throws InterruptedException when the thread is interrupted while waiting
     */
    void pause(Duration wait) throws InterruptedException;
}
