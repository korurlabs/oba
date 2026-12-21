package com.korur.oba.shrine.mention.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.exception.ExceptionDomainMentionError;
import com.korur.oba.shrine.mention.helper.MentionProviderRegistry;
import com.korur.oba.shrine.mention.provider.MentionProvider;

/**
 * Purpose:
 * Pins that a mention target is accepted only when its app is open to the caller and its provider returns it.
 *
 * Bigger picture:
 * Every refusal answers 404 so a caller learns nothing about an object it may not read.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Validating a mention target")
class MentionValidatorUnitTest {

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The target the caller asks about.
    private final UUID targetId = UUID.randomUUID();

    // Answers which provider serves a type.
    @Mock
    private MentionProviderRegistry mentionProviderRegistry;

    // Must stay untouched for a type that belongs to no app.
    @Mock
    private AppAccessQueryService appAccessQueryService;

    // Takes the logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // Reads the target for the caller.
    @Mock
    private MentionProvider mentionProvider;

    // The acting user.
    private User user;

    // The validator under test.
    private MentionValidator validator;

    @BeforeEach
    void setUp() {
        user = User.builder().build();
        validator = new MentionValidator(mentionProviderRegistry, appAccessQueryService, loggingService);
    }

    @Nested
    @DisplayName("Ensuring a target is readable")
    class EnsureTargetReadable {

        @Test
        @DisplayName("A target its provider returns as readable passes")
        void readableTarget_passes() {
            // Arrange
            MentionTargetSummary summary = new MentionTargetSummary(MentionEntityType.USER, targetId, "Ada", "");
            when(mentionProviderRegistry.findProvider(MentionEntityType.USER)).thenReturn(mentionProvider);
            when(mentionProvider.resolveReadable(user, organizationId, List.of(targetId)))
                    .thenReturn(Map.of(targetId, summary));

            // Act and assert
            assertThatCode(() -> validator.ensureTargetReadable(
                    organizationId, user, MentionEntityType.USER, targetId)).doesNotThrowAnyException();
            verify(mentionProvider).resolveReadable(user, organizationId, List.of(targetId));
        }

        @Test
        @DisplayName("A target absent from the provider answer is refused as not found")
        void unreadableTarget_throwsNotFound() {
            // Arrange
            UUID otherId = UUID.randomUUID();
            MentionTargetSummary other = new MentionTargetSummary(MentionEntityType.USER, otherId, "Bob", "");
            when(mentionProviderRegistry.findProvider(MentionEntityType.USER)).thenReturn(mentionProvider);
            when(mentionProvider.resolveReadable(any(), any(), any())).thenReturn(Map.of(otherId, other));

            // Act and assert
            assertThatThrownBy(() -> validator.ensureTargetReadable(
                    organizationId, user, MentionEntityType.USER, targetId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("MEN_NOT_001"));
        }

        @Test
        @DisplayName("An empty provider answer is refused with the mention target error code")
        void emptyProviderAnswer_throwsNotMentionTargetFound() {
            // Arrange
            when(mentionProviderRegistry.findProvider(MentionEntityType.USER)).thenReturn(mentionProvider);
            when(mentionProvider.resolveReadable(any(), any(), any())).thenReturn(Map.of());

            // Act and assert
            assertThatThrownBy(() -> validator.ensureTargetReadable(
                    organizationId, user, MentionEntityType.USER, targetId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo(
                                    ExceptionDomainMentionError.NOT_MENTION_TARGET_FOUND.getCode()));
        }

        @Test
        @DisplayName("The provider is asked with the request organization and exactly the target id")
        void anyTarget_asksProviderWithOrganizationAndExactId() {
            // Arrange
            when(mentionProviderRegistry.findProvider(MentionEntityType.USER)).thenReturn(mentionProvider);
            when(mentionProvider.resolveReadable(any(), any(), any())).thenReturn(Map.of());

            // Act
            assertThatThrownBy(() -> validator.ensureTargetReadable(
                    organizationId, user, MentionEntityType.USER, targetId))
                    .isInstanceOf(NotFoundException.class);

            // Assert
            verify(mentionProvider).resolveReadable(eq(user), eq(organizationId), eq(List.of(targetId)));
        }

        @Test
        @DisplayName("A user target belongs to no app, so app access is never asked")
        void userTarget_neverAsksAppAccess() {
            // Arrange
            MentionTargetSummary summary = new MentionTargetSummary(MentionEntityType.USER, targetId, "Ada", "");
            when(mentionProviderRegistry.findProvider(MentionEntityType.USER)).thenReturn(mentionProvider);
            when(mentionProvider.resolveReadable(any(), any(), any())).thenReturn(Map.of(targetId, summary));

            // Act
            validator.ensureTargetReadable(organizationId, user, MentionEntityType.USER, targetId);

            // Assert
            verifyNoInteractions(appAccessQueryService);
        }

        @Test
        @DisplayName("A target in an app closed to the caller is refused as not found before its provider is asked")
        void targetInClosedApp_throwsNotFoundWithoutAskingProvider() {
            // Arrange
            when(appAccessQueryService.hasAppAccess(organizationId, user.getId(), App.KAZAN)).thenReturn(false);

            // Act and assert
            assertThatThrownBy(() -> validator.ensureTargetReadable(
                    organizationId, user, MentionEntityType.COMPLIANCE_POLICY, targetId))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo("MEN_NOT_001"));
            verify(appAccessQueryService).hasAppAccess(organizationId, user.getId(), App.KAZAN);
            verifyNoInteractions(mentionProviderRegistry, mentionProvider);
        }
    }
}
