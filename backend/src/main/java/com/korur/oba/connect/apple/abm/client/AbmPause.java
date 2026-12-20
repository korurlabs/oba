package com.korur.oba.connect.apple.abm.client;

// 3. Java SDK
import java.time.Duration;

/**
 * Waits before the ABM client retries a call Apple throttled. Production waits on the calling
 * thread; tests record the wait instead.
 */
@FunctionalInterface
public interface AbmPause {

    /**
     * Waits for the given time.
     *
     * @param wait how long to wait
     * @throws InterruptedException when the thread is interrupted while waiting
     */
    void pause(Duration wait) throws InterruptedException;
}
