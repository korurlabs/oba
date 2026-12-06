package com.korur.oba.shrine.storage.enums;

// 1. Framework-level
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.access.enums.ResourceAccessType;
import com.korur.oba.shrine.storage.enums.common.StorageEntityType;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StorageEntityTypeUnitTest {

    @Test
    void findResourceAccessType_attachableTypes_mapToTheirAccessType() {
        assertEquals(Optional.of(ResourceAccessType.TICKET), StorageEntityType.TICKET.findResourceAccessType());
        assertEquals(Optional.of(ResourceAccessType.CHAT_MESSAGE),
                StorageEntityType.CHAT_MESSAGE.findResourceAccessType());
        assertEquals(Optional.of(ResourceAccessType.KALKAN_PAGE),
                StorageEntityType.KALKAN_PAGE.findResourceAccessType());
        assertEquals(Optional.of(ResourceAccessType.MAIL), StorageEntityType.MAIL.findResourceAccessType());
        assertEquals(Optional.of(ResourceAccessType.RELATION), StorageEntityType.RELATION.findResourceAccessType());
        assertEquals(Optional.of(ResourceAccessType.CAMPAIGN_CONTENT),
                StorageEntityType.CAMPAIGN_CONTENT.findResourceAccessType());
    }

    @Test
    void isUniqueContentPerEntity_mailRelationCampaignContentAndKalkanPage_areTrueOthersFalse() {
        assertTrue(StorageEntityType.MAIL.isUniqueContentPerEntity());
        assertTrue(StorageEntityType.CAMPAIGN_CONTENT.isUniqueContentPerEntity());
        assertTrue(StorageEntityType.RELATION.isUniqueContentPerEntity());
        assertTrue(StorageEntityType.KALKAN_PAGE.isUniqueContentPerEntity());
        assertTrue(StorageEntityType.EVIDENCE.isUniqueContentPerEntity());
        assertFalse(StorageEntityType.TICKET.isUniqueContentPerEntity());
        assertFalse(StorageEntityType.CHAT_MESSAGE.isUniqueContentPerEntity());
    }

    @Test
    void isUniqueContentAcrossType_mailRelationAndCampaignContent_areFalse() {
        assertFalse(StorageEntityType.MAIL.isUniqueContentAcrossType());
        assertFalse(StorageEntityType.CAMPAIGN_CONTENT.isUniqueContentAcrossType());
        assertFalse(StorageEntityType.RELATION.isUniqueContentAcrossType());
        assertFalse(StorageEntityType.EVIDENCE.isUniqueContentAcrossType());
    }

    /**
     * Purpose:
     * Pins the seven entity types and their order.
     *
     * Bigger picture:
     * The values mirror the PostgreSQL enum shrine_storage_entity_type_enum, so a type added on one side only fails
     * here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void values_areTheSevenEntityTypes() {
        assertArrayEquals(new StorageEntityType[] {StorageEntityType.TICKET, StorageEntityType.CHAT_MESSAGE,
                        StorageEntityType.KALKAN_PAGE, StorageEntityType.MAIL, StorageEntityType.RELATION,
                        StorageEntityType.CAMPAIGN_CONTENT, StorageEntityType.EVIDENCE},
                StorageEntityType.values());
    }

    /**
     * Purpose:
     * Checks that every entity type except evidence names the access rules that guard its attachments.
     *
     * Bigger picture:
     * A type without access rules has its uploads refused, so only a type that is meant to refuse them may lack one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void findResourceAccessType_everyTypeButEvidence_isPresent() {
        for (StorageEntityType type : StorageEntityType.values()) {
            if (type != StorageEntityType.EVIDENCE) {
                assertTrue(type.findResourceAccessType().isPresent(), type.name());
            }
        }
    }

    /**
     * Purpose:
     * Checks that evidence names no access rules yet.
     *
     * Bigger picture:
     * Evidence files must stay unreachable until rules exist that tie them to their organization, and the missing
     * rules are what refuses their uploads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void findResourceAccessType_evidence_isEmptySoItsUploadsAreRefused() {
        assertFalse(StorageEntityType.EVIDENCE.findResourceAccessType().isPresent());
    }
}
