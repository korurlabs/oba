package com.korur.oba.apps.skills.repository.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.repository.constant.RepositoryConstant;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.helper.RemoteUrlHelper;
import com.korur.oba.apps.skills.repository.mock_data.RepositoryMocks;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

@ExtendWith(MockitoExtension.class)
class RepositoryValidatorUnitTest {

    private static final String REMOTE = "github.com/senseylabs/village";

    @Mock
    private LoggingService loggingService;

    private RepositoryValidator validator;
    private UUID organizationId;

    @BeforeEach
    void setUp() {
        validator = new RepositoryValidator(loggingService);
        organizationId = UUID.randomUUID();
    }

    @Nested
    @DisplayName("Refusing a remote Skills cannot read")
    class EnsureRemoteAccepted {

        @Test
        @DisplayName("A remote Skills cannot read is refused as a bad request that does not echo it, since it may carry a token")
        void unreadableRemote_isRefusedWithoutEchoingIt() {
            // Arrange: the remote carries a token and has only one path part, so it has no normal form.
            String normalizedRemoteUrl = RemoteUrlHelper.normalize("https://tok3n@github.com/only-one");

            // Act: the remote is checked.
            BadRequestException refusal = assertThrows(BadRequestException.class,
                    () -> validator.ensureRemoteAccepted(organizationId, normalizedRemoteUrl));

            // Assert: the refusal is a bad request that gives only the reason, so it does not carry the token.
            assertEquals("GEN_API_001", refusal.getErrorCode());
            assertEquals(Map.of("remoteUrl", RepositoryConstant.REMOTE_URL_INVALID_MESSAGE), refusal.getErrorValues());
            assertFalse(refusal.getErrorValues().toString().contains("tok3n"));
        }

        @Test
        @DisplayName("A remote in its normal form is accepted")
        void remoteInItsNormalForm_isAccepted() {
            // Arrange: an SSH remote, brought to its normal form.
            String normalizedRemoteUrl = RemoteUrlHelper.normalize("git@GitHub.com:senseylabs/Village.git");

            // Act and Assert: the remote passes the check.
            assertDoesNotThrow(() -> validator.ensureRemoteAccepted(organizationId, normalizedRemoteUrl));
        }
    }

    @Nested
    @DisplayName("Refusing a remote the organization already has")
    class EnsureRemoteNotAlreadyConnected {

        private final User actor = User.builder().id(UUID.randomUUID()).build();

        @ParameterizedTest(name = "{0}")
        @EnumSource(RepositoryStatus.class)
        @DisplayName("A remote the organization already has, active or archived, is refused with the repository and its status")
        void remoteAlreadyConnected_isRefusedNamingTheRepositoryAndItsStatus(RepositoryStatus status) {
            // Arrange: the organization already has the remote, in this status, so the connect added nothing.
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, status);

            // Act: the connect is checked.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureRemoteNotAlreadyConnected(actor, organizationId, 0, repository));

            // Assert: the refusal says the repository exists and names it and its status.
            assertEquals("SKL_VAL_019", refusal.getErrorCode());
            assertEquals(Map.of("repositoryId", repository.getId().toString(), "status", status.name()), refusal.getErrorValues());
        }

        @Test
        @DisplayName("A remote the connect has just added is accepted")
        void newlyAddedRemote_isAccepted() {
            // Arrange: the connect added the repository.
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ACTIVE);

            // Act and Assert: the connect passes the check.
            assertDoesNotThrow(() -> validator.ensureRemoteNotAlreadyConnected(actor, organizationId, 1, repository));
        }
    }

    @Nested
    @DisplayName("Refusing ingest into an archived repository")
    class EnsureRepositoryNotArchived {

        @Test
        @DisplayName("Ingest into an archived repository is refused, naming the repository")
        void archivedRepository_isRefusedNamingIt() {
            // Arrange: the repository is archived.
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ARCHIVED);

            // Act: the ingest is checked.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> validator.ensureRepositoryNotArchived(organizationId, repository));

            // Assert: the refusal says the repository is archived and names it.
            assertEquals("SKL_VAL_002", refusal.getErrorCode());
            assertEquals(Map.of("repositoryId", repository.getId().toString()), refusal.getErrorValues());
        }

        @Test
        @DisplayName("Ingest into an active repository is accepted")
        void activeRepository_isAccepted() {
            // Arrange: the repository is active.
            Repository repository = RepositoryMocks.repository(organizationId, REMOTE, RepositoryStatus.ACTIVE);

            // Act and Assert: the ingest passes the check.
            assertDoesNotThrow(() -> validator.ensureRepositoryNotArchived(organizationId, repository));
        }
    }
}
