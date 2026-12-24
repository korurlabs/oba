package com.korur.oba.connect.cloudflare.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;
import com.korur.oba.connect.cloudflare.fixture.CloudflareConnectionTestData;
import com.korur.oba.connect.cloudflare.repository.CloudflareConnectionRepository;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the Cloudflare connection table and its repository against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * One connection per organization, one organization per Access application and the posture lookup live in
 * the database, so a mock cannot show them. Each test makes its own organizations and uses random AUD tags,
 * so a database shared with other tests is not disturbed. The organization condition of the locking lookup is
 * what keeps one organization from changing or deleting another's connection, so it is shown here too.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
class CloudflareConnectionRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private CloudflareConnectionRepository cloudflareConnectionRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private Organization organization;
    private Organization otherOrganization;

    @BeforeEach
    void setUp() {
        organization = createOrganization();
        otherOrganization = createOrganization();
    }

    // A random AUD tag in the stored format, so tests never share one.
    private static String aRandomAudTag() {
        return (UUID.randomUUID().toString() + UUID.randomUUID().toString()).replace("-", "");
    }

    private static CloudflareConnection aConnection(Organization owningOrganization, String audTag) {
        return CloudflareConnection.builder()
                .teamDomain(CloudflareConnectionTestData.TEAM_DOMAIN)
                .audTag(audTag)
                .organizationId(owningOrganization.getId())
                .build();
    }

    @Nested
    @DisplayName("Saving a connection")
    class SaveAndFlush {

        @Test
        @DisplayName("A second connection of one organization is refused")
        void secondConnectionOfOneOrganization_isRefused() {
            // Arrange: the organization already has a connection.
            cloudflareConnectionRepository.saveAndFlush(aConnection(organization, aRandomAudTag()));

            // Act: a second connection of the same organization is saved.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> cloudflareConnectionRepository.saveAndFlush(aConnection(organization, aRandomAudTag())));

            // Assert: the one-per-organization constraint refused it.
            assertTrue(refusal.getMostSpecificCause().getMessage()
                    .contains("cloudflare_connections_organization_id_uk"));
        }

        @Test
        @DisplayName("One Access application cannot be connected by two organizations")
        void sameApplicationForTwoOrganizations_isRefused() {
            // Arrange: one organization connected the application.
            String audTag = aRandomAudTag();
            cloudflareConnectionRepository.saveAndFlush(aConnection(organization, audTag));

            // Act: another organization connects the same application.
            DataIntegrityViolationException refusal = assertThrows(DataIntegrityViolationException.class,
                    () -> cloudflareConnectionRepository.saveAndFlush(aConnection(otherOrganization, audTag)));

            // Assert: the one-organization-per-application constraint refused it.
            assertTrue(refusal.getMostSpecificCause().getMessage().contains("cloudflare_connections_aud_tag_uk"));
        }
    }

    @Nested
    @DisplayName("findByAudTagAndTeamDomain")
    class FindByAudTagAndTeamDomain {

        @Test
        @DisplayName("The tag and team domain of a connection resolve to it, another team's do not")
        void matchingPair_resolvesOrganization() {
            // Arrange: the organization connected an application.
            String audTag = aRandomAudTag();
            cloudflareConnectionRepository.saveAndFlush(aConnection(organization, audTag));

            // Act: look it up with the right and with another team domain.
            Optional<CloudflareConnection> found = cloudflareConnectionRepository.findByAudTagAndTeamDomain(audTag,
                    CloudflareConnectionTestData.TEAM_DOMAIN);
            Optional<CloudflareConnection> foreign = cloudflareConnectionRepository.findByAudTagAndTeamDomain(audTag,
                    CloudflareConnectionTestData.OTHER_TEAM_DOMAIN);

            // Assert: only the matching pair resolves, to the organization's connection.
            assertTrue(found.isPresent());
            assertEquals(organization.getId(), found.get().getOrganizationId());
            assertTrue(foreign.isEmpty());
        }
    }

    @Nested
    @DisplayName("findByIdAndOrganizationIdForUpdate")
    class FindByIdAndOrganizationIdForUpdate {

        @Test
        @DisplayName("The lock finds the organization's own connection and not one of another organization")
        void connectionOfOtherOrganization_isNotLocked() {
            // Arrange: the organization has a connection; the lock needs a transaction.
            CloudflareConnection connection = cloudflareConnectionRepository.saveAndFlush(
                    aConnection(organization, aRandomAudTag()));
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);

            // Act: the organization and another organization each lock it by its ID.
            Optional<CloudflareConnection> own = transaction.execute((TransactionStatus status) ->
                    cloudflareConnectionRepository.findByIdAndOrganizationIdForUpdate(connection.getId(),
                            organization.getId()));
            Optional<CloudflareConnection> other = transaction.execute((TransactionStatus status) ->
                    cloudflareConnectionRepository.findByIdAndOrganizationIdForUpdate(connection.getId(),
                            otherOrganization.getId()));

            // Assert: only the owning organization gets the connection.
            assertEquals(connection.getId(), own.orElseThrow().getId());
            assertTrue(other.isEmpty());
        }
    }

    @Nested
    @DisplayName("findByAudTag")
    class FindByAudTag {

        @Test
        @DisplayName("A stored AUD tag finds its connection, an unknown one finds nothing")
        void storedTag_isFound_unknownTag_isNot() {
            // Arrange: the organization connected an application.
            String audTag = aRandomAudTag();
            CloudflareConnection connection = cloudflareConnectionRepository.saveAndFlush(
                    aConnection(organization, audTag));

            // Act: look up the stored tag and a tag no organization connected.
            Optional<CloudflareConnection> found = cloudflareConnectionRepository.findByAudTag(audTag);
            Optional<CloudflareConnection> unknown = cloudflareConnectionRepository.findByAudTag(aRandomAudTag());

            // Assert: only the stored tag finds the connection.
            assertEquals(connection.getId(), found.orElseThrow().getId());
            assertTrue(unknown.isEmpty());
        }
    }
}
