package com.korur.oba.apps.kazan.compliance.collector;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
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
 * Purpose:
 * Finds the repositories the GitHub App can read and the organizations that own them, for the
 * discovery sync of {@link ComplianceAssetSource#GITHUB}.
 *
 * Bigger picture:
 * It needs the App's metadata permission only. A repository's numeric id is its external id, so a
 * rename keeps the find; archived repositories are found like any other and say so in their
 * detail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Component
@RequiredArgsConstructor
public class GithubDiscoveryCollector implements ComplianceDiscoveryCollector {

    // Tags every log line of this collector with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GithubDiscoveryCollector.class);

    // Lists the repositories the App can read and tells whether the App serves the organization.
    private final GithubClient githubClient;

    // Names the one organization the GitHub App is set up for.
    private final GithubProperties githubProperties;

    // Records the size of each run.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Names the source this collector reads.
     *
     * Bigger picture:
     * The sync picks the collector of a source by this value.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return {@link ComplianceAssetSource#GITHUB}
     */
    @Override
    public ComplianceAssetSource source() {
        return ComplianceAssetSource.GITHUB;
    }

    /**
     * Purpose:
     * Tells whether the GitHub App serves the organization.
     *
     * Bigger picture:
     * The sources list and a manual sync offer GitHub only when this is true.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization
     * @return true when the App is set up for it
     */
    @Override
    public boolean isAvailable(UUID organizationId) {
        return githubClient.isEnabledFor(organizationId);
    }

    /**
     * Purpose:
     * Lists the organization the GitHub App is set up for.
     *
     * Bigger picture:
     * The App is configured for one organization, so the daily job syncs GitHub for that one
     * only, or for none when the App is not configured.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @return the configured organization, or an empty list
     */
    @Override
    public List<UUID> listAvailableOrganizationIds() {
        // Without a configured App no organization can be read.
        if (!githubProperties.isConfigured()) {
            return List.of();
        }
        return List.of(githubProperties.getOrganizationId());
    }

    /**
     * Purpose:
     * Reads every repository the App can see and the organizations that own them.
     *
     * Bigger picture:
     * The organizations come first, then each repository once. A failing GitHub call propagates,
     * so the result is complete or absent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization, for which {@link #isAvailable} is true
     * @return every organization and repository found
     */
    @Override
    public ComplianceDiscoveryResult collect(UUID organizationId) {
        // Read every repository the App can see, page by page.
        List<GithubRepositoryMetadataPayload> repositories = githubClient.listRepositoryMetadata();
        // The organizations that own those repositories are finds of their own, listed first.
        List<ComplianceDiscoveredResource> finds = new ArrayList<>(findOwningOrganizations(repositories));
        // Each repository once, even when paging listed it twice.
        finds.addAll(findRepositoriesOnce(repositories));
        // Record how much the run found, to explain a sync that adds less than expected.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceDiscoveryCollectorLogConstant.GITHUB_COLLECTED,
                finds.size(), organizationId);
        return new ComplianceDiscoveryResult(ComplianceAssetSource.GITHUB, List.copyOf(finds));
    }

    /**
     * Purpose:
     * Lists the GitHub organizations that own the repositories, each once in the order first met.
     *
     * Bigger picture:
     * A repository of a personal account has no organization find.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param repositories the repositories the App can see
     * @return one find per owning organization
     */
    private static Collection<ComplianceDiscoveredResource> findOwningOrganizations(
            List<GithubRepositoryMetadataPayload> repositories) {
        Map<Long, ComplianceDiscoveredResource> organizations = new LinkedHashMap<>();
        // Look at the owner of every repository.
        for (GithubRepositoryMetadataPayload repository : repositories) {
            // Note an organization the first time one of its repositories is met; a user account is not one.
            if (ComplianceDiscoveryConstant.GITHUB_OWNER_TYPE_ORGANIZATION.equals(repository.ownerType())
                    && !organizations.containsKey(repository.ownerId())) {
                organizations.put(repository.ownerId(), describeTheOrganization(repository));
            }
        }
        return organizations.values();
    }

    /**
     * Purpose:
     * Lists each repository once, by its GitHub id, in the order first met.
     *
     * Bigger picture:
     * Page-number paging can list a repository twice when one is created or removed between two
     * pages; a second find of one id would make the stored write refuse the whole run.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param repositories the repositories the App can see
     * @return one find per repository
     */
    private static Collection<ComplianceDiscoveredResource> findRepositoriesOnce(
            List<GithubRepositoryMetadataPayload> repositories) {
        Map<Long, ComplianceDiscoveredResource> repositoriesById = new LinkedHashMap<>();
        // Look at every listed repository.
        for (GithubRepositoryMetadataPayload repository : repositories) {
            // Keep the first listing of an id; a repeat from a shifted page is the same repository.
            if (!repositoriesById.containsKey(repository.githubRepositoryId())) {
                repositoriesById.put(repository.githubRepositoryId(), describeTheRepository(repository));
            }
        }
        return repositoriesById.values();
    }

    /**
     * Purpose:
     * Describes the organization that owns a repository as a find.
     *
     * Bigger picture:
     * The owner's numeric id is the external id, so a renamed organization keeps its find.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param repository a repository the organization owns
     * @return the find of the organization
     */
    private static ComplianceDiscoveredResource describeTheOrganization(GithubRepositoryMetadataPayload repository) {
        return new ComplianceDiscoveredResource(ComplianceAssetResourceType.GITHUB_ORGANIZATION,
                String.valueOf(repository.ownerId()), repository.ownerLogin(), null, null, null, Map.of(), null,
                null);
    }

    /**
     * Purpose:
     * Describes a repository as a find.
     *
     * Bigger picture:
     * The repository's topics become its tags, and its visibility and archived state its detail,
     * so the reviewer sees them on the New tab.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param repository the repository GitHub listed
     * @return the find of the repository
     */
    private static ComplianceDiscoveredResource describeTheRepository(GithubRepositoryMetadataPayload repository) {
        Map<String, String> tags = new LinkedHashMap<>();
        // Each topic becomes a tag; GitHub topics carry no value, so all share one.
        for (String topic : repository.topics()) {
            tags.put(topic, ComplianceDiscoveryConstant.GITHUB_TOPIC_TAG_VALUE);
        }
        return new ComplianceDiscoveredResource(ComplianceAssetResourceType.GITHUB_REPOSITORY,
                String.valueOf(repository.githubRepositoryId()), repository.fullName(), null, null, null, tags,
                describeTheVisibility(repository), null);
    }

    /**
     * Purpose:
     * Describes the visibility of a repository, and whether it is archived, in one detail line.
     *
     * Bigger picture:
     * A public or archived repository changes how a reviewer rates it, so both show in the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param repository the repository GitHub listed
     * @return "private" or "public", followed by "archived" when it is
     */
    private static String describeTheVisibility(GithubRepositoryMetadataPayload repository) {
        String visibility;
        // A private repository says so; any other is public.
        if (repository.privateRepository()) {
            visibility = ComplianceDiscoveryConstant.DETAIL_PRIVATE;
        } else {
            visibility = ComplianceDiscoveryConstant.DETAIL_PUBLIC;
        }
        // An archived repository adds that to its visibility.
        if (repository.archived()) {
            return visibility + ComplianceDiscoveryConstant.DETAIL_SEPARATOR
                    + ComplianceDiscoveryConstant.DETAIL_ARCHIVED;
        }
        return visibility;
    }
}
