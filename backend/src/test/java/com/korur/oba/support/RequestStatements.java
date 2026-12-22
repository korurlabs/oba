package com.korur.oba.support;

// 1. Framework-level

// 2. Third-party
import org.hibernate.resource.jdbc.spi.StatementInspector;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

// 4. Internal

/**
 * Purpose:
 * Records the SQL that one request of a test sends through Hibernate, so a test can count the statements
 * of that request alone.
 *
 * Bigger picture:
 * Scheduled jobs share the application with the integration tests, so a count over all threads includes
 * their statements and changes with their timing. {@link org.springframework.test.web.servlet.MockMvc}
 * runs a request on the thread of the test, so only what that thread sends is recorded, and only while
 * {@link #ranBy} runs.
 *
 * SQL sent through {@link org.springframework.jdbc.core.JdbcTemplate} is not recorded, because it does
 * not pass Hibernate. The Hibernate statistics do not count it either.
 *
 * Failure messages show the recorded SQL and end up in uploaded test reports. This class therefore keeps
 * the statement text only and must never record bind values, which can hold personal data or secrets.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class RequestStatements implements StatementInspector {

    // The statements of the request running on this thread; absent when the thread runs no counted request.
    private static final ThreadLocal<List<String>> RECORDED = new ThreadLocal<>();

    /**
     * Purpose:
     * Runs the request on the calling thread and returns the SQL it sent, in order.
     *
     * Bigger picture:
     * A request without a statement is refused. Two counts of zero would otherwise be equal, and a test
     * that compares them would pass without having measured anything.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param request the request to run; its answer is not used
     * @return the text of every statement of the request, without bind values
     * @throws IllegalStateException when no statement was recorded on this thread
     * @throws Exception whatever the request throws, unchanged
     */
    public static List<String> ranBy(Callable<?> request) throws Exception {
        // Start an empty recording for this thread only, so statements of scheduled jobs stay out of the count.
        List<String> statements = new ArrayList<>();
        RECORDED.set(statements);
        try {
            // Run the request on this thread, so that what it sends is recorded.
            request.call();
        } finally {
            // Stop recording after a failed request too: the next test runs on the same thread.
            RECORDED.remove();
        }
        // Refuse a count that measured nothing: two such counts would be equal and prove nothing.
        ensureStatementsWereRecorded(statements);
        return statements;
    }

    /**
     * Purpose:
     * Notes the statement for the request running on this thread, if there is one.
     *
     * Bigger picture:
     * Hibernate calls this for every statement of every thread and runs what it returns, so the SQL is
     * always returned unchanged.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param sql the statement Hibernate is about to prepare
     * @return the same statement
     */
    @Override
    public String inspect(String sql) {
        // Note the statement if this thread runs a counted request; Hibernate runs it unchanged either way.
        recordForTheRequestOfThisThread(sql);
        return sql;
    }

    private static void recordForTheRequestOfThisThread(String sql) {
        List<String> statements = RECORDED.get();
        // A scheduled job, or a test outside a counted request, has no list to add to.
        if (statements != null) {
            statements.add(sql);
        }
    }

    private static void ensureStatementsWereRecorded(List<String> statements) {
        // Nothing recorded means that Hibernate has no inspector or that the request ran on another thread.
        if (statements.isEmpty()) {
            throw new IllegalStateException("No statement was recorded on this thread: either the statement "
                    + "inspector is not registered with Hibernate, or the request ran on another thread");
        }
    }
}
