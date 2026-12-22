package com.korur.oba.support;

// 1. Framework-level

// 2. Third-party
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.io.IOException;
import java.util.List;

// 4. Internal

/**
 * Purpose:
 * Proves that {@link RequestStatements} records only the statements of the counted request, without a
 * Spring context or a database: the tests hand the SQL to the inspector the way Hibernate does.
 *
 * Bigger picture:
 * Tests that compare statement counts rely on this recording. If it took in the SQL of another thread or
 * of an earlier request, or accepted an empty count, those tests would pass or fail for the wrong reason.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-22
 * @updated 2026-12-22
 */
class RequestStatementsUnitTest {

    private static final String SELECT_CHANNELS = "select c.id from chat_channel c where c.organization_id=?";
    private static final String SELECT_USERS = "select u.id from users u where u.id in (?,?)";
    private static final String SELECT_OUTBOX = "select e.id from outbox_event e where e.status=?";

    private final RequestStatements inspector = new RequestStatements();

    @Nested
    @DisplayName("Recording the statements of one request")
    class RanBy {

        @Test
        @DisplayName("The statements of the request are returned in the order they were sent")
        void statementsOfTheRequest_areReturnedInOrder() throws Exception {
            // Arrange, Act: the request reads the channels and then the users.
            List<String> statements = RequestStatements.ranBy(() -> {
                inspector.inspect(SELECT_CHANNELS);
                return inspector.inspect(SELECT_USERS);
            });

            // Assert: both statements are there, in that order.
            assertThat(statements).containsExactly(SELECT_CHANNELS, SELECT_USERS);
        }

        @Test
        @DisplayName("A statement of another thread during the request is not returned")
        void statementOfAnotherThread_isNotReturned() throws Exception {
            // Arrange
            // A scheduled job reads the outbox on a thread of its own.
            Thread scheduledJob = new Thread(() -> inspector.inspect(SELECT_OUTBOX));

            // Act: the job starts and ends while the request runs, so the overlap does not depend on timing.
            List<String> statements = RequestStatements.ranBy(() -> {
                inspector.inspect(SELECT_CHANNELS);
                scheduledJob.start();
                scheduledJob.join();
                return inspector.inspect(SELECT_USERS);
            });

            // Assert: only the request's own statements are there.
            assertThat(statements).containsExactly(SELECT_CHANNELS, SELECT_USERS);
        }

        @Test
        @DisplayName("A request without a statement is refused, so a missing inspector cannot pass as a count of zero")
        void noStatement_isRefused() {
            // Arrange, Act, Assert: the request answers without sending a statement.
            assertThatThrownBy(() -> RequestStatements.ranBy(() -> "answer"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("No statement was recorded on this thread");
        }

        @Test
        @DisplayName("A failing request passes its exception on unchanged")
        void failingRequest_passesItsExceptionOnUnchanged() {
            // Arrange: the request sends a statement and then fails.
            IOException failure = new IOException("request failed");

            // Act, Assert: the caller gets that very exception.
            assertThatThrownBy(() -> RequestStatements.ranBy(() -> {
                inspector.inspect(SELECT_CHANNELS);
                throw failure;
            })).isSameAs(failure);
        }

        @Test
        @DisplayName("A request after a failed one returns only its own statements")
        void requestAfterAFailedOne_returnsOnlyItsOwnStatements() throws Exception {
            // Arrange
            // An earlier request on this thread sent a statement and failed.
            catchThrowable(() -> RequestStatements.ranBy(() -> {
                inspector.inspect(SELECT_CHANNELS);
                throw new IOException("request failed");
            }));
            // A statement that belongs to no counted request follows.
            inspector.inspect(SELECT_OUTBOX);

            // Act
            List<String> statements = RequestStatements.ranBy(() -> inspector.inspect(SELECT_USERS));

            // Assert: neither the failed request's statement nor the one after it is there.
            assertThat(statements).containsExactly(SELECT_USERS);
        }

        @Test
        @DisplayName("A statement sent after the request has returned is not added to its statements")
        void statementAfterTheRequest_isNotAdded() throws Exception {
            // Arrange: a counted request reads the channels and returns.
            List<String> statements = RequestStatements.ranBy(() -> inspector.inspect(SELECT_CHANNELS));

            // Act: the same thread sends another statement, which belongs to no counted request.
            inspector.inspect(SELECT_OUTBOX);

            // Assert: the request still has only its own statement.
            assertThat(statements).containsExactly(SELECT_CHANNELS);
        }
    }

    @Nested
    @DisplayName("Passing a statement through to Hibernate")
    class Inspect {

        @Test
        @DisplayName("A statement of a recorded request is returned unchanged")
        void insideARecordedRequest_returnsTheStatementUnchanged() throws Exception {
            // Arrange, Act, Assert: the request itself checks what Hibernate would run.
            RequestStatements.ranBy(() -> assertThat(inspector.inspect(SELECT_CHANNELS)).isEqualTo(SELECT_CHANNELS));
        }

        @Test
        @DisplayName("A statement outside a recorded request is returned unchanged")
        void outsideARecordedRequest_returnsTheStatementUnchanged() {
            // Act: Hibernate sends a statement while no request is recorded.
            String statementToRun = inspector.inspect(SELECT_CHANNELS);

            // Assert: Hibernate runs the same statement.
            assertThat(statementToRun).isEqualTo(SELECT_CHANNELS);
        }
    }
}
