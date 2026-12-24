package com.korur.oba.shrine.mention.enums;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.access.enums.App;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Purpose:
 * Pins which kinds of entity can take part in a mention, which app each belongs to and how each can be
 * mentioned.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-21
 */
@DisplayName("The kinds of entity that can mention or be mentioned")
class MentionEntityTypeUnitTest {

    /**
     * Purpose:
     * Groups the checks of the list of mentionable entity types.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Listing the mentionable entity types")
    class Values {

        /**
         * Purpose:
         * Pins the mentionable entity types and their order.
         *
         * Bigger picture:
         * The type is stored as text in a column with no check on its values, so a type added or removed
         * in code only is caught here.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A user, a ticket, a compliance policy, a relation, a document and a Kalkan page are the kinds of entity that can take part in a mention")
        void allTypes_areUserTicketCompliancePolicyRelationDocumentThenKalkanPage() {
            // Arrange: the expected list holds the user type, the ticket type, the compliance policy type, the relation type, the document type, then the Kalkan page type.
            MentionEntityType[] expectedTypes = new MentionEntityType[] {MentionEntityType.USER,
                    MentionEntityType.TICKET, MentionEntityType.COMPLIANCE_POLICY, MentionEntityType.RELATION,
                    MentionEntityType.DOCUMENT, MentionEntityType.KALKAN_PAGE};

            // Act: the mentionable types are listed in declaration order.
            MentionEntityType[] mentionableTypes = MentionEntityType.values();

            // Assert: the list is exactly these six types, in this order.
            assertArrayEquals(expectedTypes, mentionableTypes);
        }
    }

    /**
     * Purpose:
     * Groups the checks of the app an entity type belongs to.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Finding the app an entity type belongs to")
    class FindApp {

        /**
         * Purpose:
         * Checks that a user belongs to no app.
         *
         * Bigger picture:
         * Users exist across apps, so a user mention needs no app access rule.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A user belongs to no app, so a user mention needs no app access rule")
        void user_belongsToNoApp() {
            // Arrange: the entity type is a user.
            MentionEntityType userType = MentionEntityType.USER;

            // Act: the app of the user type is looked up.
            Optional<App> userApp = userType.findApp();

            // Assert: no app is found.
            assertEquals(Optional.empty(), userApp);
        }

        @Test
        @DisplayName("A ticket belongs to Kazan, so a ticket mention needs Kazan access")
        void ticket_belongsToKazan() {
            // Arrange: the entity type is a ticket.
            MentionEntityType ticketType = MentionEntityType.TICKET;

            // Act: the app of the ticket type is looked up.
            Optional<App> ticketApp = ticketType.findApp();

            // Assert: the app is Kazan.
            assertEquals(Optional.of(App.KAZAN), ticketApp);
        }

        @Test
        @DisplayName("A compliance policy belongs to Kazan, so a policy mention needs Kazan access")
        void compliancePolicy_belongsToKazan() {
            // Arrange: the entity type is a compliance policy.
            MentionEntityType policyType = MentionEntityType.COMPLIANCE_POLICY;

            // Act: the app of the policy type is looked up.
            Optional<App> policyApp = policyType.findApp();

            // Assert: the app is Kazan.
            assertEquals(Optional.of(App.KAZAN), policyApp);
        }

        @Test
        @DisplayName("A relation belongs to Otak, so a relation mention needs Otak access")
        void relation_belongsToOtak() {
            // Arrange: the entity type is a relation.
            MentionEntityType relationType = MentionEntityType.RELATION;

            // Act: the app of the relation type is looked up.
            Optional<App> relationApp = relationType.findApp();

            // Assert: the app is Otak.
            assertEquals(Optional.of(App.OTAK), relationApp);
        }

        @Test
        @DisplayName("A document belongs to Drive, so a document mention needs Drive access")
        void document_belongsToDrive() {
            // Arrange: the entity type is a document.
            MentionEntityType documentType = MentionEntityType.DOCUMENT;

            // Act: the app of the document type is looked up.
            Optional<App> documentApp = documentType.findApp();

            // Assert: the app is Drive.
            assertEquals(Optional.of(App.DRIVE), documentApp);
        }

        @Test
        @DisplayName("A Kalkan page belongs to Kalkan, so a page mention needs Kalkan access")
        void kalkanPage_belongsToKalkan() {
            // Arrange: the entity type is a Kalkan page.
            MentionEntityType pageType = MentionEntityType.KALKAN_PAGE;

            // Act: the app of the page type is looked up.
            Optional<App> pageApp = pageType.findApp();

            // Assert: the app is Kalkan.
            assertEquals(Optional.of(App.KALKAN), pageApp);
        }
    }

    /**
     * Purpose:
     * Groups the checks of whether an entity type can be mentioned through a typed token.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("Telling whether an entity type can be mentioned through a typed token")
    class IsTokenTarget {

        /**
         * Purpose:
         * Checks that a user is not mentioned through a typed token.
         *
         * Bigger picture:
         * A user is mentioned only through a user mention of the form of an at sign and an id.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A user is never mentioned through a typed token, only through a user mention")
        void user_isNotATokenTarget() {
            // Arrange: the entity type is a user.
            MentionEntityType userType = MentionEntityType.USER;

            // Act: the type is asked whether a typed token can point at it.
            boolean tokenTarget = userType.isTokenTarget();

            // Assert: a typed token cannot point at a user.
            assertFalse(tokenTarget);
        }

        @Test
        @DisplayName("A ticket is mentioned through a typed token")
        void ticket_isATokenTarget() {
            // Arrange: the entity type is a ticket.
            MentionEntityType ticketType = MentionEntityType.TICKET;

            // Act: the type is asked whether a typed token can point at it.
            boolean tokenTarget = ticketType.isTokenTarget();

            // Assert: a typed token can point at a ticket.
            assertTrue(tokenTarget);
        }

        @Test
        @DisplayName("A compliance policy is mentioned through a typed token")
        void compliancePolicy_isATokenTarget() {
            // Arrange: the entity type is a compliance policy.
            MentionEntityType policyType = MentionEntityType.COMPLIANCE_POLICY;

            // Act: the type is asked whether a typed token can point at it.
            boolean tokenTarget = policyType.isTokenTarget();

            // Assert: a typed token can point at a policy.
            assertTrue(tokenTarget);
        }

        @Test
        @DisplayName("A relation is mentioned through a typed token")
        void relation_isATokenTarget() {
            // Arrange: the entity type is a relation.
            MentionEntityType relationType = MentionEntityType.RELATION;

            // Act: the type is asked whether a typed token can point at it.
            boolean tokenTarget = relationType.isTokenTarget();

            // Assert: a typed token can point at a relation.
            assertTrue(tokenTarget);
        }

        @Test
        @DisplayName("A document is mentioned through a typed token")
        void document_isATokenTarget() {
            // Arrange: the entity type is a document.
            MentionEntityType documentType = MentionEntityType.DOCUMENT;

            // Act: the type is asked whether a typed token can point at it.
            boolean tokenTarget = documentType.isTokenTarget();

            // Assert: a typed token can point at a document.
            assertTrue(tokenTarget);
        }

        @Test
        @DisplayName("A Kalkan page is mentioned through a typed token")
        void kalkanPage_isATokenTarget() {
            // Arrange: the entity type is a Kalkan page.
            MentionEntityType pageType = MentionEntityType.KALKAN_PAGE;

            // Act: the type is asked whether a typed token can point at it.
            boolean tokenTarget = pageType.isTokenTarget();

            // Assert: a typed token can point at a Kalkan page.
            assertTrue(tokenTarget);
        }
    }
}
