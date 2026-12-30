package com.korur.oba.apps.skills.agentwork.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;

// 2. Third-party
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.dto.internal.AgentReviewRepositoryInternal;
import com.korur.oba.apps.skills.agentwork.util.RepositoryPathUtil;

/**
 * Who may post pull request reviews through the reviewer account, and where. Bound from application.properties
 * with prefix "oba.skills.agent-reviews" and read by
 * {@link com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator}. The agent and the repositories are
 * empty by default, and then every agent review is refused.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = AgentReviewConstant.PROPERTIES_PREFIX)
public class AgentReviewProperties {

    /**
     * The user id of the one agent whose machine token may post reviews. An approval of the reviewer account
     * counts toward the merge rule, so no other agent may speak for it.
     */
    private UUID agentUserId;

    /**
     * The repositories the reviewer agent may review, as configured. GitHub names are compared ignoring case.
     *
     * An entry is "owner/name" for a whole repository, or "owner/name:folder" for one folder of it, such as
     * "korurlabs/example:apps/web". With a folder the agent reviews only pull requests that stay inside it and
     * decides only plans whose whole file scope is the folder or below it; any other plan waits for an administrator.
     * For such an entry Skills turns automatic merge on only where the rules of the default branch are sufficient.
     */
    private List<String> repositories = new ArrayList<>();

    /**
     * The entries of {@link #repositories} that are not blank, taken apart. It has no getter or setter, so
     * that no setting can fill it past the checks of {@link #setRepositories}.
     */
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private List<AgentReviewRepositoryInternal> listedRepositories = new ArrayList<>();

    /**
     * How long the sweep waits after an ask for the reviewer agent's review of a head before it asks again,
     * long enough for a routine session to read the pull request and post its verdict.
     *
     * A head without a recorded ask gets the same wait from the moment Skills recorded it, so a longer wait also
     * delays the review of a head whose GitHub delivery was lost.
     */
    private Duration refireWait = Duration.ofMinutes(30);

    /**
     * How often one head is asked for at most, the GitHub delivery's ask included when it was recorded; an ask
     * that came before Skills had the row of the pull request is not counted. A head that got no
     * verdict after that many asks is left to a person, so a reviewer that keeps failing does not use up the
     * routine's fires.
     */
    private int maxFiresPerHead = 3;

    /**
     * Reads the review list. A wrong entry with a folder, or one beside it that could be a part of it, stops the
     * start, so a folder is never taken for the whole repository or for another folder.
     *
     * @param repositories the entries, each "owner/name" or "owner/name:folder"
     * @throws IllegalArgumentException when a folder entry cannot be read, when an entry beside one is not
     *                                  "owner/name", or when a repository with a folder is listed more than once
     */
    public void setRepositories(List<String> repositories) {
        // Take every entry apart; a folder that cannot be read is refused.
        List<AgentReviewRepositoryInternal> readRepositories = readEntries(repositories);
        // Without a folder an entry that is no repository is allowed, so whether one is listed is known first.
        boolean folderListed = isAnyFolderListed(readRepositories);
        // A comma in a folder name cuts the entry in two, and the rest of the name shows up as an entry of its own.
        ensureEntriesNameRepositories(folderListed, readRepositories);
        // Two entries for one repository would leave open which part of it the agent may review.
        ensureFolderRepositoriesListedOnce(readRepositories);
        // Only now does the list count, as configured and taken apart.
        this.repositories = repositories;
        this.listedRepositories = readRepositories;
    }

    /**
     * Finds the entry of a repository in the review list, the first one when it is listed twice. GitHub names are
     * compared ignoring case, as GitHub does.
     *
     * @param repository the repository as "owner/name", or null
     * @return its entry, with the folder it is limited to if any; empty when it is not listed or null
     */
    public Optional<AgentReviewRepositoryInternal> findListedRepository(String repository) {
        // The caller decides what a folder means for it, so the whole entry is handed over.
        return Optional.ofNullable(selectEntryOfRepository(repository));
    }

    private List<AgentReviewRepositoryInternal> readEntries(List<String> entries) {
        // A missing list lists no repository.
        if (entries == null) {
            return List.of();
        }
        List<AgentReviewRepositoryInternal> readRepositories = new ArrayList<>();
        // Read the entries in their order, because the first one of a repository counts.
        for (String entry : entries) {
            // An empty entry, as a comma at the end leaves one, names nothing and so hides nothing.
            if (entry == null || entry.isBlank()) {
                continue;
            }
            int separatorIndex = entry.indexOf(AgentReviewConstant.REPOSITORY_FOLDER_SEPARATOR);
            // Without a folder the entry is the whole repository; one that is no repository matches none.
            if (separatorIndex < 0) {
                readRepositories.add(new AgentReviewRepositoryInternal(entry.trim(), null));
                continue;
            }
            String fullName = entry.substring(0, separatorIndex).trim();
            String folder = entry.substring(separatorIndex + 1).trim();
            // A folder that is guessed at could let the agent decide about files nobody gave it.
            if (!AgentReviewConstant.REPOSITORY_FULL_NAME.matcher(fullName).matches()
                    || !RepositoryPathUtil.isRepositoryPath(folder)) {
                throw new IllegalArgumentException(AgentReviewConstant.FOLDER_ENTRY_INVALID.formatted(entry));
            }
            // One trailing slash only marks a directory, so it is no part of the folder's name.
            if (folder.endsWith(AgentRunConstant.PATH_SEPARATOR)) {
                folder = folder.substring(0, folder.length() - 1);
            }
            readRepositories.add(new AgentReviewRepositoryInternal(fullName, folder));
        }
        return readRepositories;
    }

    private boolean isAnyFolderListed(List<AgentReviewRepositoryInternal> readRepositories) {
        // Look at every entry until one names a folder.
        for (AgentReviewRepositoryInternal listed : readRepositories) {
            // One folder is enough to hold the whole list to the stricter rules.
            if (listed.folder() != null) {
                return true;
            }
        }
        return false;
    }

    private void ensureEntriesNameRepositories(boolean folderListed,
                                               List<AgentReviewRepositoryInternal> readRepositories) {
        // Without a folder an entry that is no repository does no harm: it matches none.
        if (!folderListed) {
            return;
        }
        // Look at every entry, because the rest of a cut folder name can stand anywhere.
        for (AgentReviewRepositoryInternal listed : readRepositories) {
            // An entry that is no repository may be the rest of a folder name.
            if (!AgentReviewConstant.REPOSITORY_FULL_NAME.matcher(listed.fullName()).matches()) {
                throw new IllegalArgumentException(
                        AgentReviewConstant.ENTRY_BESIDE_FOLDER_INVALID.formatted(listed.fullName()));
            }
        }
    }

    private void ensureFolderRepositoriesListedOnce(List<AgentReviewRepositoryInternal> readRepositories) {
        // Look at every entry that names a folder.
        for (AgentReviewRepositoryInternal limited : readRepositories) {
            // A whole repository may be listed twice, because both entries mean the same.
            if (limited.folder() == null) {
                continue;
            }
            // Look for a second entry of its repository; GitHub ignores case in a name.
            for (AgentReviewRepositoryInternal listed : readRepositories) {
                // Compared by identity, because the same text listed twice makes two equal entries.
                if (listed != limited && listed.fullName().equalsIgnoreCase(limited.fullName())) {
                    throw new IllegalArgumentException(
                            AgentReviewConstant.FOLDER_REPOSITORY_REPEATED.formatted(limited.fullName()));
                }
            }
        }
    }

    private AgentReviewRepositoryInternal selectEntryOfRepository(String repository) {
        // No repository is on no list.
        if (repository == null) {
            return null;
        }
        // Look at every entry until one is for the repository.
        for (AgentReviewRepositoryInternal listed : listedRepositories) {
            // GitHub ignores case in a name, and a space around it means nothing.
            if (listed.fullName().equalsIgnoreCase(repository.trim())) {
                return listed;
            }
        }
        return null;
    }
}
