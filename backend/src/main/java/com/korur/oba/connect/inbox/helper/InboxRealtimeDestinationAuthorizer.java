package com.korur.oba.connect.inbox.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.inbox.constant.InboxConstant;
import com.korur.oba.connect.realtime.dto.RealtimePrincipal;
import com.korur.oba.connect.realtime.service.RealtimeDestinationAuthorizer;

/**
 * Purpose:
 * Lets a realtime session subscribe to the inbox queue of its own user.
 *
 * Bigger picture:
 * There is no app check, because the inbox belongs to no single app and every member of the
 * organization has one. The signal carries only a count, and that count already leaves out the apps
 * the member cannot open. The queue leads only to the session's own user in the session's own
 * organization, and opening the session already required membership there.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
public class InboxRealtimeDestinationAuthorizer implements RealtimeDestinationAuthorizer {

    @Override
    public String consumer() {
        // The inbox goes by one name of its own among everything that sends live updates.
        return InboxConstant.REALTIME_CONSUMER;
    }

    @Override
    public boolean supportsSubscribe(String destination) {
        // The inbox answers only for the member's own inbox queue and leaves every other one alone.
        return InboxConstant.USER_QUEUE_SUBSCRIPTION.equals(destination);
    }

    @Override
    public boolean authorizeSubscribe(RealtimePrincipal principal, String destination) {
        // Whoever holds the session may hear about their own inbox.
        return true;
    }
}
