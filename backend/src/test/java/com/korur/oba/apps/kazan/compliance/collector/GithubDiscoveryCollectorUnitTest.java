package com.korur.oba.apps.kazan.compliance.collector;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveredResource;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubRepositoryMetadataPayload;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.properties.GithubProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the GitHub discovery: it runs only for the organization the GitHub App is configured for, turns an owning
 * organization into one find and each repository into a find with its visibility, archive state and topics, lists a
 * repository once even when paging lists it twice, and fails the run when the list was cut short.
 *
 * Bigger picture:
 * A cut-short list would make every repository after the cut look missing, so the run fails instead of storing it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@DisplayName("GitHub discovery")
class GithubDiscoveryCollectorUnitTest {

    // Reads the repositories the GitHub App can see.
    private final GithubClient githubClient = mock(GithubClient.class);

    // Says which organization the GitHub App belongs to.
    private final GithubProperties githubProperties = mock(GithubProperties.class);

    // The collector under test.
    private final GithubDiscoveryCollector collector =
            new GithubDiscoveryCollector(githubClient, githubProperties, mock(LoggingService.class));

    // The organization whose GitHub estate is read.
    private final UUID organizationId = UUID.randomUUID();

    /**
     * Purpose:
     * Builds the metadata of one repository of the example owner.
     *
     * Bigger picture:
     * Tests vary the fields that decide the repository's find and whether its owner becomes a find.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param id                the GitHub repository id
     * @param fullName          the owner and repository name
     * @param privateRepository whether the repository is private
     * @param archived          whether the repository is archived
     * @param topics            the repository topics
     * @param ownerId           the GitHub id of the owner
     * @param ownerType         Organization or User
     * @return the repository metadata
     */
    private static GithubRepositoryMetadataPayload aRepository(long id, String fullName, boolean privateRepository,
                                                               boolean archived, List<String> topics,
                                                               long ownerId, String ownerType) {
        return new GithubRepositoryMetadataPayload(id, fullName, privateRepository, archived, topics, ownerId,
                "example-org", ownerType);
    }

    @Nested
    @DisplayName("Which provider the collector reads")
    class Source {

        @Test
        @DisplayName("The GitHub collector reports its finds as GitHub finds")
        void always_isGithub() {
            // Act and Assert: the collector names GitHub as its source.
            assertThat(collector.source()).isEqualTo(ComplianceAssetSource.GITHUB);
        }
    }

    @Nested
    @DisplayName("Whether GitHub discovery can run for an organization")
    class IsAvailable {

        @Test
        @DisplayName("GitHub discovery runs only for an organization the GitHub App is enabled for")
        void enabledOrganization_isAvailable() {
            // Arrange: GitHub is enabled for this organization only.
            when(githubClient.isEnabledFor(organizationId)).thenReturn(true);

            // Act and Assert: this organization can be discovered, another cannot.
            assertThat(collector.isAvailable(organizationId)).isTrue();
            assertThat(collector.isAvailable(UUID.randomUUID())).isFalse();
        }
    }

    @Nested
    @DisplayName("Which organizations the daily run reads")
    class ListAvailableOrganizationIds {

        @Test
        @DisplayName("A configured GitHub App reads the organization it is configured for")
        void configured_isTheConfiguredOrganization() {
            // Arrange: the GitHub App is configured for the organization.
            when(githubProperties.isConfigured()).thenReturn(true);
            when(githubProperties.getOrganizationId()).thenReturn(organizationId);

            // Act and Assert: that organization is the only one read.
            assertThat(collector.listAvailableOrganizationIds()).containsExactly(organizationId);
        }

        @Test
        @DisplayName("Without a configured GitHub App no organization is read")
        void notConfigured_readsNoOrganization() {
            // Arrange: the GitHub App is not configured.
            when(githubProperties.isConfigured()).thenReturn(false);

            // Act and Assert: no organization is read.
            assertThat(collector.listAvailableOrganizationIds()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Reading the organization's GitHub estate")
    class Collect {

        @Test
        @DisplayName("The owning organization is one find, and each repository keeps its visibility, archive state and topics")
        void organizationRepositories_becomeOneOwnerAndOneFindEach() {
            // Arrange: a private repository with topics and an archived public one, both of one organization.
            when(githubClient.listRepositoryMetadata()).thenReturn(List.of(
                    aRepository(11L, "example-org/oba", true, false, List.of("backend", "java"), 9L, "Organization"),
                    aRepository(12L, "example-org/old-site", false, true, List.of(), 9L, "Organization")));

            // Act: the collector reads GitHub.
            ComplianceDiscoveryResult githubDiscovery = collector.collect(organizationId);

            // Assert: a GitHub run with the organization and both repositories.
            assertThat(githubDiscovery.source()).isEqualTo(ComplianceAssetSource.GITHUB);
            assertThat(githubDiscovery.resources()).hasSize(3);
            // Assert: the organization comes first, under its GitHub id and login.
            ComplianceDiscoveredResource organization = githubDiscovery.resources().get(0);
            assertThat(organization.resourceType()).isEqualTo(ComplianceAssetResourceType.GITHUB_ORGANIZATION);
            assertThat(organization.externalId()).isEqualTo("9");
            assertThat(organization.resourceName()).isEqualTo("example-org");
            // Assert: the private repository keeps its name, visibility and topics, and has no subscription.
            ComplianceDiscoveredResource oba = githubDiscovery.resources().get(1);
            assertThat(oba.resourceType()).isEqualTo(ComplianceAssetResourceType.GITHUB_REPOSITORY);
            assertThat(oba.externalId()).isEqualTo("11");
            assertThat(oba.resourceName()).isEqualTo("example-org/oba");
            assertThat(oba.detail()).isEqualTo("private");
            assertThat(oba.tags()).containsEntry("backend", "").containsEntry("java", "");
            assertThat(oba.subscriptionId()).isNull();
            // Assert: the archived repository says it is public and archived.
            ComplianceDiscoveredResource oldSite = githubDiscovery.resources().get(2);
            assertThat(oldSite.detail()).isEqualTo("public · archived");
        }

        @Test
        @DisplayName("A repository that paging lists twice is one find, so the stored write is never refused for it")
        void repositoryListedTwice_isOneFind() {
            // Arrange: a repository that shifted into the next page and is listed on both.
            when(githubClient.listRepositoryMetadata()).thenReturn(List.of(
                    aRepository(11L, "example-org/oba", true, false, List.of(), 9L, "Organization"),
                    aRepository(12L, "example-org/docs", false, false, List.of(), 9L, "Organization"),
                    aRepository(11L, "example-org/oba", true, false, List.of(), 9L, "Organization")));

            // Act: the collector reads GitHub.
            ComplianceDiscoveryResult githubDiscovery = collector.collect(organizationId);

            // Assert: the organization and each repository once, in the order first listed.
            assertThat(githubDiscovery.resources()).extracting(ComplianceDiscoveredResource::externalId)
                    .containsExactly("9", "11", "12");
        }

        @Test
        @DisplayName("A repository owned by a person adds no organization find")
        void personalOwner_addsNoOrganization() {
            // Arrange: one repository owned by a user account.
            when(githubClient.listRepositoryMetadata()).thenReturn(List.of(
                    aRepository(11L, "someone/fork", false, false, List.of(), 5L, "User")));

            // Act: the collector reads GitHub.
            ComplianceDiscoveryResult githubDiscovery = collector.collect(organizationId);

            // Assert: only the repository is found.
            assertThat(githubDiscovery.resources()).hasSize(1);
            assertThat(githubDiscovery.resources().get(0).resourceType())
                    .isEqualTo(ComplianceAssetResourceType.GITHUB_REPOSITORY);
        }

        @Test
        @DisplayName("A repository list cut short fails the run, so no repository is marked missing by mistake")
        void listCutShort_failsTheRun() {
            // Arrange: GitHub stops listing before the end.
            when(githubClient.listRepositoryMetadata())
                    .thenThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_REPOSITORY_LIST_TRUNCATED));

            // Act and Assert: the run fails with the provider error.
            assertThrows(BadGatewayException.class, () -> collector.collect(organizationId));
        }
    }
}
