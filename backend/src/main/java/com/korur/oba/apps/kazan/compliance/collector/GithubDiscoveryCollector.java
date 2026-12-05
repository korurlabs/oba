package com.korur.oba.apps.kazan.compliance.collector;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDiscoveryConstant;
import com.korur.oba.apps.kazan.compliance.constant.collector.ComplianceDiscoveryCollectorLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveredResource;
import com.korur.oba.apps.kazan.compliance.dto.derived.ComplianceDiscoveryResult;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.dto.GithubRepositoryMetadataPayload;
import com.korur.oba.connect.github.properties.GithubProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Finds the repositories the GitHub App can read and the organizations that own them, with the
 * App's metadata permission only. A repository's numeric id is its external id, so a rename keeps
 * the find; archived repositories are found like any other and say so in their detail.
 */
@Component
@RequiredArgsConstructor
public class GithubDiscoveryCollector implements ComplianceDiscoveryCollector {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GithubDiscoveryCollector.class);

    private final GithubClient githubClient;
    private final GithubProperties githubProperties;
    private final LoggingService loggingService;

    @Override
    public ComplianceAssetSource source() {
        return ComplianceAssetSource.GITHUB;
    }

    @Override
    public boolean isAvailable(UUID organizationId) {
        return githubClient.isEnabledFor(organizationId);
    }

    @Override
    public List<UUID> listAvailableOrganizationIds() {
        if (!githubProperties.isConfigured()) {
            return List.of();
        }
        return List.of(githubProperties.getOrganizationId());
    }

    @Override
    public ComplianceDiscoveryResult collect(UUID organizationId) {
        List<GithubRepositoryMetadataPayload> repositories = githubClient.listRepositoryMetadata();
        Map<Long, ComplianceDiscoveredResource> organizations = new LinkedHashMap<>();
        List<ComplianceDiscoveredResource> resources = new ArrayList<>();
        for (GithubRepositoryMetadataPayload repository : repositories) {
            resources.add(toRepository(repository));
            if (ComplianceDiscoveryConstant.GITHUB_OWNER_TYPE_ORGANIZATION.equals(repository.ownerType())
                    && !organizations.containsKey(repository.ownerId())) {
                organizations.put(repository.ownerId(), toOrganization(repository));
            }
        }
        List<ComplianceDiscoveredResource> all = new ArrayList<>(organizations.values());
        all.addAll(resources);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceDiscoveryCollectorLogConstant.GITHUB_COLLECTED,
                all.size(), organizationId);
        return new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB, List.copyOf(all));
    }

    private static ComplianceDiscoveredResource toOrganization(GithubRepositoryMetadataPayload repository) {
        return new ComplianceDiscoveredResource(ComplianceAssetResourceType.GITHUB_ORGANIZATION,
                String.valueOf(repository.ownerId()), repository.ownerLogin(), null, null, null, Map.of(), null);
    }

    private static ComplianceDiscoveredResource toRepository(GithubRepositoryMetadataPayload repository) {
        Map<String, String> tags = new LinkedHashMap<>();
        for (String topic : repository.topics()) {
            tags.put(topic, ComplianceDiscoveryConstant.GITHUB_TOPIC_TAG_VALUE);
        }
        return new ComplianceDiscoveredResource(ComplianceAssetResourceType.GITHUB_REPOSITORY,
                String.valueOf(repository.githubRepositoryId()), repository.fullName(), null, null, null, tags,
                repositoryDetail(repository));
    }

    private static String repositoryDetail(GithubRepositoryMetadataPayload repository) {
        String visibility;
        if (repository.privateRepository()) {
            visibility = ComplianceDiscoveryConstant.DETAIL_PRIVATE;
        } else {
            visibility = ComplianceDiscoveryConstant.DETAIL_PUBLIC;
        }
        if (repository.archived()) {
            return visibility + ComplianceDiscoveryConstant.DETAIL_SEPARATOR
                    + ComplianceDiscoveryConstant.DETAIL_ARCHIVED;
        }
        return visibility;
    }
}
