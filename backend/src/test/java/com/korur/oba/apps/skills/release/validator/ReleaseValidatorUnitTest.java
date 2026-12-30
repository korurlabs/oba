package com.korur.oba.apps.skills.release.validator;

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
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.lenient;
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
    class EnsureAnyPackApproved {

        @Test
        @DisplayName("A connect that composes no pack cannot connect a repository")
        void connectComposingNoPack_isRefused() {
            // Act: the owner connects a repository that composes no pack, required or chosen.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of()));

            // Assert: the connect is refused as having nothing approved, without reading a pack.
            assertEquals("KAY_CFG_038", refusal.getErrorCode());
            verifyNoInteractions(packQueryService);
        }

        @Test
        @DisplayName("When no composed pack nor any ancestor of one has an approved version, the connect is refused")
        void composedPacksWithoutAnApprovedVersion_areRefused() {
            // Arrange: the connect composes two packs, neither of them approved, each without an ancestor.
            Pack first = anUnapprovedPack("first");
            Pack second = anUnapprovedPack("second");
            when(packQueryService.getChain(organizationId, first.getId())).thenReturn(List.of(first));
            when(packQueryService.getChain(organizationId, second.getId())).thenReturn(List.of(second));

            // Act: the owner connects a repository.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of(first.getId(), second.getId())));

            // Assert: the connect is refused as having nothing approved.
            assertEquals("KAY_CFG_038", refusal.getErrorCode());
        }

        @Test
        @DisplayName("An approved version on a composed pack is enough to connect a repository")
        void approvedComposedPack_isEnoughToConnect() {
            // Arrange: the connect composes one approved pack without an ancestor.
            Pack required = anApprovedPack("required");
            when(packQueryService.getChain(organizationId, required.getId())).thenReturn(List.of(required));

            // Act and Assert: the connect passes the check.
            assertDoesNotThrow(() -> validator.ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of(required.getId())));
        }

        @Test
        @DisplayName("An approved version on an ancestor of a composed pack is enough to connect a repository")
        void approvedAncestorOfAComposedPack_isEnoughToConnect() {
            // Arrange: the connect composes a pack without an approved version, whose parent has one.
            Pack child = anUnapprovedPack("child");
            Pack parent = anApprovedPack("parent");
            when(packQueryService.getChain(organizationId, child.getId())).thenReturn(List.of(child, parent));

            // Act and Assert: the connect passes the check.
            assertDoesNotThrow(() -> validator.ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of(child.getId())));
        }

        @Test
        @DisplayName("An approved chosen pack is enough to connect when the organization requires no pack")
        void approvedChosenPackWithoutARequiredPack_isEnoughToConnect() {
            // Arrange: the only composed pack is one the owner chose, and it is approved.
            Pack chosen = anApprovedPack("chosen");
            when(packQueryService.getChain(organizationId, chosen.getId())).thenReturn(List.of(chosen));

            // Act and Assert: the connect passes the check.
            assertDoesNotThrow(() -> validator.ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of(chosen.getId())));
        }

        @Test
        @DisplayName("An approved chosen pack is enough even when the required pack has no approved version")
        void approvedChosenPackBesideAnUnapprovedRequiredPack_isEnoughToConnect() {
            // Arrange: the connect composes an unapproved required pack and an approved chosen pack.
            Pack required = anUnapprovedPack("required");
            Pack chosen = anApprovedPack("chosen");
            lenient().when(packQueryService.getChain(organizationId, required.getId())).thenReturn(List.of(required));
            lenient().when(packQueryService.getChain(organizationId, chosen.getId())).thenReturn(List.of(chosen));

            // Act and Assert: the connect passes the check.
            assertDoesNotThrow(() -> validator.ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId,
                    Set.of(required.getId(), chosen.getId())));
        }

        @Test
        @DisplayName("An approved ancestor of a chosen pack is enough to connect when the organization requires no pack")
        void approvedAncestorOfAChosenPack_isEnoughToConnect() {
            // Arrange: the only composed pack is a chosen one without an approved version, whose parent has one.
            Pack chosen = anUnapprovedPack("chosen");
            Pack parent = anApprovedPack("parent");
            when(packQueryService.getChain(organizationId, chosen.getId())).thenReturn(List.of(chosen, parent));

            // Act and Assert: the connect passes the check.
            assertDoesNotThrow(() -> validator.ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of(chosen.getId())));
        }

        @Test
        @DisplayName("A chosen pack without an approved version, beside an unapproved required pack, is refused")
        void unapprovedChosenPackBesideAnUnapprovedRequiredPack_isRefused() {
            // Arrange: the connect composes a required and a chosen pack, neither approved nor with an approved ancestor.
            Pack required = anUnapprovedPack("required");
            Pack chosen = anUnapprovedPack("chosen");
            when(packQueryService.getChain(organizationId, required.getId())).thenReturn(List.of(required));
            when(packQueryService.getChain(organizationId, chosen.getId())).thenReturn(List.of(chosen));

            // Act: the owner connects a repository.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> validator.ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, Set.of(required.getId(), chosen.getId())));

            // Assert: the connect is refused as having nothing approved.
            assertEquals("KAY_CFG_038", refusal.getErrorCode());
        }
    }
}
