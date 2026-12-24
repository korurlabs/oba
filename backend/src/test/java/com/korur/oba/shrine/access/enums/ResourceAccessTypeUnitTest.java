package com.korur.oba.shrine.access.enums;

// 1. Framework-level
import org.junit.jupiter.api.Test;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourceAccessTypeUnitTest {

    /**
     * Purpose:
     * Checks that a read needs the app's minimum role for every type except evidence, which names its own read role.
     *
     * Bigger picture:
     * Most attachments are readable by whoever may open the app; evidence is the one type that keeps Kazan guests
     * out, so it is pinned separately.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void minimumRole_read_isTheMinimumRoleOfTheAppButForEvidence() {
        for (ResourceAccessType type : ResourceAccessType.values()) {
            if (type == ResourceAccessType.CHAT_MESSAGE) {
                // A chat message names no app; both of its apps, Kazan and Chat, start at GUEST.
                assertEquals(App.KAZAN.getMinimumRole(), type.minimumRole(ResourceAccessAction.READ));
                assertEquals(App.CHAT.getMinimumRole(), type.minimumRole(ResourceAccessAction.READ));
            } else if (type != ResourceAccessType.EVIDENCE) {
                assertEquals(type.getApp().getMinimumRole(), type.minimumRole(ResourceAccessAction.READ),
                        "READ of " + type);
            }
        }
    }

    /**
     * Purpose:
     * Checks that evidence files are read by members and written or deleted by admins only.
     *
     * Bigger picture:
     * The file rules match the evidence item itself, which members read and only admins create or edit.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void minimumRole_evidence_keepsGuestsOutAndLetsOnlyAdminsWrite() {
        assertEquals(OrganizationMemberRole.MEMBER, ResourceAccessType.EVIDENCE.minimumRole(ResourceAccessAction.READ));
        assertEquals(OrganizationMemberRole.ADMIN, ResourceAccessType.EVIDENCE.minimumRole(ResourceAccessAction.WRITE));
        assertEquals(OrganizationMemberRole.ADMIN,
                ResourceAccessType.EVIDENCE.minimumRole(ResourceAccessAction.DELETE));
    }

    @Test
    void minimumRole_writeAndDelete_isTheWriteRole() {
        for (ResourceAccessType type : ResourceAccessType.values()) {
            OrganizationMemberRole writeRole = OrganizationMemberRole.MEMBER;
            if (type == ResourceAccessType.MAIL || type == ResourceAccessType.EVIDENCE) {
                writeRole = OrganizationMemberRole.ADMIN;
            }
            assertEquals(writeRole, type.minimumRole(ResourceAccessAction.WRITE), "WRITE of " + type);
            assertEquals(type.minimumRole(ResourceAccessAction.WRITE), type.minimumRole(ResourceAccessAction.DELETE),
                    "DELETE of " + type);
        }
    }

    @Test
    void minimumRole_guestAppsLetAGuestReadButNotWrite() {
        assertEquals(OrganizationMemberRole.GUEST, ResourceAccessType.TICKET.minimumRole(ResourceAccessAction.READ));
        assertEquals(OrganizationMemberRole.GUEST,
                ResourceAccessType.KALKAN_PAGE.minimumRole(ResourceAccessAction.READ));
        assertTrue(ResourceAccessType.TICKET.minimumRole(ResourceAccessAction.WRITE)
                .isAtLeast(OrganizationMemberRole.MEMBER));
    }

    @Test
    void constructorGuard_everyTypeWritesAtOrAboveTheAppMinimum() {
        // The enum constructor refuses a lower write role at class load, so a constant that loaded satisfies it.
        for (ResourceAccessType type : ResourceAccessType.values()) {
            for (ResourceAccessAction action : ResourceAccessAction.values()) {
                if (type.getApp() == null) {
                    assertTrue(type.minimumRole(action).isAtLeast(OrganizationMemberRole.GUEST), action + " of " + type);
                } else {
                    assertTrue(type.minimumRole(action).isAtLeast(type.getApp().getMinimumRole()),
                            action + " of " + type);
                }
            }
        }
    }

    @Test
    void getApp_mapsEachTypeToItsApp() {
        assertEquals(App.KAZAN, ResourceAccessType.TICKET.getApp());
        // A chat message belongs to Kazan or Chat by its channel, so the type names no app.
        assertNull(ResourceAccessType.CHAT_MESSAGE.getApp());
        assertEquals(App.KALKAN, ResourceAccessType.KALKAN_PAGE.getApp());
        assertEquals(App.OTAK, ResourceAccessType.MAIL.getApp());
        assertEquals(App.OTAK, ResourceAccessType.RELATION.getApp());
        assertEquals(App.OTAK, ResourceAccessType.CAMPAIGN_CONTENT.getApp());
        assertEquals(App.KAZAN, ResourceAccessType.EVIDENCE.getApp());
    }
}
