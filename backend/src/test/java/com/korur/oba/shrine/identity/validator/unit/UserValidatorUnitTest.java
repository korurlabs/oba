package com.korur.oba.shrine.identity.validator.unit;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

// 2. Third-party

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK

// 4. Internal
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.constant.UserConstant;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.exception.ExceptionDomainIdentityError;
import com.korur.oba.shrine.identity.repository.UserRepository;
import com.korur.oba.shrine.identity.validator.UserValidator;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class UserValidatorUnitTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private UserValidator userValidator;

    @Test
    void ensureKeycloakIdNotDeleted_deletedRow_throwsForbiddenException() {
        // Arrange
        String keycloakId = "kc-deleted";
        when(userRepository.existsDeletedByKeycloakId(keycloakId)).thenReturn(true);

        // Act
        ForbiddenException exception = assertThrows(ForbiddenException.class,
                () -> userValidator.ensureKeycloakIdNotDeleted(keycloakId));

        // Assert
        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
        assertEquals(ExceptionDomainIdentityError.SEC_USER_DELETED.getCode(), exception.getErrorCode());
        assertEquals("IDN_SEC_001", exception.getErrorCode());
        assertEquals(keycloakId, exception.getErrorValues().get(UserConstant.FIELD_USER_KEYCLOAK_ID));
    }

    @Test
    void ensureKeycloakIdNotDeleted_noDeletedRow_passes() {
        // Arrange
        String keycloakId = "kc-live-or-unknown";
        when(userRepository.existsDeletedByKeycloakId(keycloakId)).thenReturn(false);

        // Act & Assert
        assertDoesNotThrow(() -> userValidator.ensureKeycloakIdNotDeleted(keycloakId));
        verify(userRepository).existsDeletedByKeycloakId(keycloakId);
        verifyNoInteractions(loggingService);
    }

    @Nested
    @DisplayName("Linking a sign-in to the user who has its email address")
    class EnsureUserBelongsToKeycloakAccount {

        @Test
        @DisplayName("A person without a Keycloak account yet may be linked")
        void userWithoutKeycloakId_passes() {
            // Arrange
            User user = User.builder().email("person@example.com").build();

            // Act & Assert
            assertDoesNotThrow(() -> userValidator.ensureUserBelongsToKeycloakAccount(user, "kc-1"));
        }

        @Test
        @DisplayName("A person may sign in with their own Keycloak account")
        void sameKeycloakId_passes() {
            // Arrange
            User user = User.builder().email("person@example.com").keycloakId("kc-1").build();

            // Act & Assert
            assertDoesNotThrow(() -> userValidator.ensureUserBelongsToKeycloakAccount(user, "kc-1"));
        }

        @Test
        @DisplayName("A token without a subject still finds the person by email")
        void tokenWithoutSubject_passes() {
            // Arrange
            User user = User.builder().email("person@example.com").keycloakId("kc-1").build();

            // Act & Assert
            assertDoesNotThrow(() -> userValidator.ensureUserBelongsToKeycloakAccount(user, null));
        }

        @Test
        @DisplayName("A user of another Keycloak account is refused, without saying whose it is")
        void otherKeycloakId_throwsConflict() {
            // Arrange
            User user = User.builder().email("person@example.com").keycloakId("kc-1").build();

            // Act
            ConflictException exception = assertThrows(ConflictException.class,
                    () -> userValidator.ensureUserBelongsToKeycloakAccount(user, "kc-2"));

            // Assert
            assertEquals("IDN_STA_004", exception.getErrorCode());
        }

        @Test
        @DisplayName("An agent is never linked to a sign-in")
        void agent_throwsConflict() {
            // Arrange
            User agent = User.builder().email("agent@agents.oba.invalid").kind(UserKind.AGENT).build();

            // Act
            ConflictException exception = assertThrows(ConflictException.class,
                    () -> userValidator.ensureUserBelongsToKeycloakAccount(agent, "kc-1"));

            // Assert
            assertEquals("IDN_STA_004", exception.getErrorCode());
        }
    }
}
