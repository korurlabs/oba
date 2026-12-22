package com.korur.oba.apps.kazan.ticket.validator;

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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketExpirationRequest;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
@DisplayName("Checking the expiration details of a ticket write")
class TicketExpirationValidatorUnitTest {

    @Mock
    private ComplianceAssetQueryService assetQueryService;

    @Mock
    private LoggingService loggingService;

    private TicketExpirationValidator validator;

    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        validator = new TicketExpirationValidator(assetQueryService, loggingService);
    }

    private static TicketExpirationRequest certificateOn(UUID assetId) {
        return new TicketExpirationRequest(TicketExpirationType.CERTIFICATE, Instant.parse("2027-03-31T21:59:59Z"),
                90, 12, assetId);
    }

    private static void assertRefusedWith(ExceptionDomainKazanError error, Runnable write) {
        assertThatThrownBy(write::run)
                .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                        .isEqualTo(error.getCode()));
    }

    @Nested
    @DisplayName("Checking that the expiration details fit the ticket type")
    class EnsureExpirationDetailsMatchType {

        @ParameterizedTest
        @EnumSource(value = TicketType.class, mode = EnumSource.Mode.EXCLUDE, names = "EXPIRATION")
        @DisplayName("A ticket of another type with expiration details is refused")
        void otherTypeWithDetails_throwsNotAllowed(TicketType type) {
            // Act and Assert
            assertRefusedWith(ExceptionDomainKazanError.VAL_TICKET_EXPIRATION_NOT_ALLOWED,
                    () -> validator.ensureExpirationDetailsMatchType(type, certificateOn(null)));
        }

        @Test
        @DisplayName("A ticket of another type without expiration details passes")
        void otherTypeWithoutDetails_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureExpirationDetailsMatchType(TicketType.BUG, null))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An EXPIRATION ticket without expiration details is refused")
        void expirationWithoutDetails_throwsRequired() {
            // Act and Assert
            assertRefusedWith(ExceptionDomainKazanError.VAL_TICKET_EXPIRATION_REQUIRED,
                    () -> validator.ensureExpirationDetailsMatchType(TicketType.EXPIRATION, null));
        }

        @Test
        @DisplayName("An EXPIRATION ticket with its expiration details passes")
        void expirationWithDetails_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureExpirationDetailsMatchType(TicketType.EXPIRATION,
                    certificateOn(null))).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Checking the asset that expires")
    class EnsureAssetUsable {

        @Test
        @DisplayName("An active inventory asset of the organization passes")
        void linkableAsset_passes() {
            // Arrange: the compliance domain finds the asset linkable.
            UUID assetId = UUID.randomUUID();
            when(assetQueryService.getLinkableEntitiesByIds(organizationId, List.of(assetId)))
                    .thenReturn(List.of(new ComplianceAsset()));

            // Act and Assert
            assertThatCode(() -> validator.ensureAssetUsable(organizationId, certificateOn(assetId)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An asset of another organization, or one not in the active inventory, is refused")
        void assetNotLinkable_throwsAssetNotFound() {
            // Arrange: the compliance domain finds nothing linkable for the ID.
            UUID assetId = UUID.randomUUID();
            when(assetQueryService.getLinkableEntitiesByIds(organizationId, List.of(assetId))).thenReturn(List.of());

            // Act and Assert
            assertRefusedWith(ExceptionDomainKazanError.VAL_TICKET_EXPIRATION_ASSET_NOT_FOUND,
                    () -> validator.ensureAssetUsable(organizationId, certificateOn(assetId)));
        }

        @Test
        @DisplayName("Expiration details without an asset need no read")
        void noAsset_asksNothing() {
            // Act
            validator.ensureAssetUsable(organizationId, certificateOn(null));
            validator.ensureAssetUsable(organizationId, null);

            // Assert
            verifyNoInteractions(assetQueryService);
        }
    }

    @Nested
    @DisplayName("Checking an asset an update names")
    class EnsureChangedAssetUsable {

        @Test
        @DisplayName("The asset the ticket already names stays without a check, also once retired")
        void sameAsset_asksNothing() {
            // Arrange: the update sends back the stored asset.
            UUID assetId = UUID.randomUUID();
            TicketExpiration stored = TicketExpiration.builder().assetId(assetId).build();

            // Act
            validator.ensureChangedAssetUsable(organizationId, certificateOn(assetId), stored);

            // Assert
            verifyNoInteractions(assetQueryService);
        }

        @Test
        @DisplayName("A new asset that is not linkable is refused")
        void changedAssetNotLinkable_throwsAssetNotFound() {
            // Arrange: the update swaps the stored asset for one the organization cannot link.
            UUID newAsset = UUID.randomUUID();
            TicketExpiration stored = TicketExpiration.builder().assetId(UUID.randomUUID()).build();
            when(assetQueryService.getLinkableEntitiesByIds(organizationId, List.of(newAsset))).thenReturn(List.of());

            // Act and Assert
            assertRefusedWith(ExceptionDomainKazanError.VAL_TICKET_EXPIRATION_ASSET_NOT_FOUND,
                    () -> validator.ensureChangedAssetUsable(organizationId, certificateOn(newAsset), stored));
        }
    }

    @Nested
    @DisplayName("Checking that a ticket has expiry reminders to read")
    class EnsureExpirationTicket {

        @Test
        @DisplayName("An EXPIRATION ticket with its expiration details passes")
        void expirationTicket_passes() {
            // Arrange
            Ticket ticket = Ticket.builder().type(TicketType.EXPIRATION)
                    .expiration(TicketExpiration.builder().expiresAt(Instant.parse("2027-03-31T21:59:59Z")).build())
                    .build();

            // Act and Assert
            assertThatCode(() -> validator.ensureExpirationTicket(ticket)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(value = TicketType.class, mode = EnumSource.Mode.EXCLUDE, names = "EXPIRATION")
        @DisplayName("A ticket of another type is refused with KAZ_VAL_119")
        void otherType_throwsNotExpiration(TicketType type) {
            // Arrange
            Ticket ticket = Ticket.builder().type(type).build();

            // Act and Assert
            assertRefusedWith(ExceptionDomainKazanError.VAL_TICKET_NOT_EXPIRATION,
                    () -> validator.ensureExpirationTicket(ticket));
        }

        @Test
        @DisplayName("An EXPIRATION ticket without expiration details is refused with KAZ_VAL_119")
        void expirationWithoutDetails_throwsNotExpiration() {
            // Arrange
            Ticket ticket = Ticket.builder().type(TicketType.EXPIRATION).build();

            // Act and Assert
            assertRefusedWith(ExceptionDomainKazanError.VAL_TICKET_NOT_EXPIRATION,
                    () -> validator.ensureExpirationTicket(ticket));
        }
    }
}
