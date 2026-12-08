package com.korur.oba.apps.kaya.release.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReleaseValidatorUnitTest {

    @Mock
    private PackQueryService packQueryService;
    @Mock
    private LoggingService loggingService;

    private ReleaseValidator validator;
    private UUID organizationId;
    private User actor;

    @BeforeEach
    void setUp() {
        validator = new ReleaseValidator(packQueryService, loggingService);
        organizationId = UUID.randomUUID();
        actor = User.builder().id(UUID.randomUUID()).build();
    }

    /** A pack of the organization without an approved version. */
    private Pack anUnapprovedPack(String name) {
        return Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name(name).build();
    }

    /** A pack of the organization with an approved version. */
    private Pack anApprovedPack(String name) {
        return Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name(name).currentVersionId(UUID.randomUUID()).build();
    }

    @Nested
    @DisplayName("Refusing a connect that has nothing approved to release")
    class EnsureAnyRequiredPackApproved {

        @Test
        @DisplayName("An organization without a required pack cannot connect a repository")
        void organizationWithoutARequiredPack_isRefused() {
            // Act: the owner connects a repository to an organization that requires no pack.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureAnyRequiredPackApproved(actor, organizationId, Set.of()));

            // Assert: the connect is refused as having nothing approved, without reading a pack.
            assertEquals("KAY_CFG_038", refusal.getErrorCode());
            verifyNoInteractions(packQueryService);
        }

        @Test
        @DisplayName("When no required pack nor any ancestor of one has an approved version, the connect is refused")
        void requiredPacksWithoutAnApprovedVersion_areRefused() {
            // Arrange: the organization requires two packs, neither of them approved, each without an ancestor.
            Pack first = anUnapprovedPack("first");
            Pack second = anUnapprovedPack("second");
            when(packQueryService.getChain(organizationId, first.getId())).thenReturn(List.of(first));
            when(packQueryService.getChain(organizationId, second.getId())).thenReturn(List.of(second));

            // Act: the owner connects a repository.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureAnyRequiredPackApproved(actor, organizationId, Set.of(first.getId(), second.getId())));

            // Assert: the connect is refused as having nothing approved.
            assertEquals("KAY_CFG_038", refusal.getErrorCode());
        }

        @Test
        @DisplayName("An approved version on a required pack is enough to connect a repository")
        void approvedRequiredPack_isEnoughToConnect() {
            // Arrange: the organization requires one approved pack without an ancestor.
            Pack required = anApprovedPack("required");
            when(packQueryService.getChain(organizationId, required.getId())).thenReturn(List.of(required));

            // Act and Assert: the connect passes the check.
            assertDoesNotThrow(() -> validator.ensureAnyRequiredPackApproved(actor, organizationId, Set.of(required.getId())));
        }

        @Test
        @DisplayName("An approved version on an ancestor of a required pack is enough to connect a repository")
        void approvedAncestorOfARequiredPack_isEnoughToConnect() {
            // Arrange: the organization requires a pack without an approved version, whose parent has one.
            Pack child = anUnapprovedPack("child");
            Pack parent = anApprovedPack("parent");
            when(packQueryService.getChain(organizationId, child.getId())).thenReturn(List.of(child, parent));

            // Act and Assert: the connect passes the check.
            assertDoesNotThrow(() -> validator.ensureAnyRequiredPackApproved(actor, organizationId, Set.of(child.getId())));
        }
    }
}
