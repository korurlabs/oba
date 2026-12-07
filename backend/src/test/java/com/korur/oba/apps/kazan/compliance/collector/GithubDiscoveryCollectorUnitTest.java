package com.korur.oba.apps.kazan.compliance.collector;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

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

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GithubDiscoveryCollectorUnitTest {

    private final GithubClient githubClient = mock(GithubClient.class);
    private final GithubProperties githubProperties = mock(GithubProperties.class);
    private final GithubDiscoveryCollector collector =
            new GithubDiscoveryCollector(githubClient, githubProperties, mock(LoggingService.class));

    private final UUID organizationId = UUID.randomUUID();

    private static GithubRepositoryMetadataPayload repository(long id, String fullName, boolean privateRepository,
                                                              boolean archived, List<String> topics,
                                                              long ownerId, String ownerType) {
        return new GithubRepositoryMetadataPayload(id, fullName, privateRepository, archived, topics, ownerId,
                "example-org", ownerType);
    }

    @Test
    void source_isGithub() {
        assertThat(collector.source()).isEqualTo(ComplianceAssetSource.GITHUB);
    }

    @Test
    void isAvailable_followsTheGithubGate() {
        when(githubClient.isEnabledFor(organizationId)).thenReturn(true);

        assertThat(collector.isAvailable(organizationId)).isTrue();
        assertThat(collector.isAvailable(UUID.randomUUID())).isFalse();
    }

    @Test
    void listAvailableOrganizationIds_configured_isTheConfiguredOrganization() {
        when(githubProperties.isConfigured()).thenReturn(true);
        when(githubProperties.getOrganizationId()).thenReturn(organizationId);

        assertThat(collector.listAvailableOrganizationIds()).containsExactly(organizationId);
    }

    @Test
    void listAvailableOrganizationIds_notConfigured_isEmpty() {
        when(githubProperties.isConfigured()).thenReturn(false);

        assertThat(collector.listAvailableOrganizationIds()).isEmpty();
    }

    @Test
    void collect_ownerBecomesOneOrganizationAndRepositoriesKeepArchivedAndTopics() {
        when(githubClient.listRepositoryMetadata()).thenReturn(List.of(
                repository(11L, "example-org/oba", true, false, List.of("backend", "java"), 9L, "Organization"),
                repository(12L, "example-org/old-site", false, true, List.of(), 9L, "Organization")));

        ComplianceDiscoveryResult result = collector.collect(organizationId);

        assertThat(result.source()).isEqualTo(ComplianceAssetSource.GITHUB);
        assertThat(result.resources()).hasSize(3);
        ComplianceDiscoveredResource organization = result.resources().get(0);
        assertThat(organization.resourceType()).isEqualTo(ComplianceAssetResourceType.GITHUB_ORGANIZATION);
        assertThat(organization.externalId()).isEqualTo("9");
        assertThat(organization.resourceName()).isEqualTo("example-org");
        ComplianceDiscoveredResource oba = result.resources().get(1);
        assertThat(oba.resourceType()).isEqualTo(ComplianceAssetResourceType.GITHUB_REPOSITORY);
        assertThat(oba.externalId()).isEqualTo("11");
        assertThat(oba.resourceName()).isEqualTo("example-org/oba");
        assertThat(oba.detail()).isEqualTo("private");
        assertThat(oba.tags()).containsEntry("backend", "").containsEntry("java", "");
        assertThat(oba.subscriptionId()).isNull();
        ComplianceDiscoveredResource oldSite = result.resources().get(2);
        assertThat(oldSite.detail()).isEqualTo("public · archived");
    }

    @Test
    @DisplayName("A repository that paging lists twice is one find, so the stored write is never refused for it")
    void collect_repositoryListedTwice_isOneFind() {
        // Arrange: a repository that shifted into the next page and is listed on both.
        when(githubClient.listRepositoryMetadata()).thenReturn(List.of(
                repository(11L, "example-org/oba", true, false, List.of(), 9L, "Organization"),
                repository(12L, "example-org/docs", false, false, List.of(), 9L, "Organization"),
                repository(11L, "example-org/oba", true, false, List.of(), 9L, "Organization")));

        // Act: the collector reads GitHub.
        ComplianceDiscoveryResult result = collector.collect(organizationId);

        // Assert: the organization and each repository once, in the order first listed.
        assertThat(result.resources()).extracting(ComplianceDiscoveredResource::externalId)
                .containsExactly("9", "11", "12");
    }

    @Test
    void collect_userOwner_isNoOrganization() {
        when(githubClient.listRepositoryMetadata()).thenReturn(List.of(
                repository(11L, "someone/fork", false, false, List.of(), 5L, "User")));

        ComplianceDiscoveryResult result = collector.collect(organizationId);

        assertThat(result.resources()).hasSize(1);
        assertThat(result.resources().get(0).resourceType()).isEqualTo(ComplianceAssetResourceType.GITHUB_REPOSITORY);
    }

    @Test
    void collect_truncatedList_throws() {
        when(githubClient.listRepositoryMetadata())
                .thenThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_REPOSITORY_LIST_TRUNCATED));

        assertThrows(BadGatewayException.class, () -> collector.collect(organizationId));
    }
}
