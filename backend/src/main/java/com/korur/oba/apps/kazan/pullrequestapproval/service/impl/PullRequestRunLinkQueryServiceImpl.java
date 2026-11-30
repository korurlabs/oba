package com.korur.oba.apps.kazan.pullrequestapproval.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkQueryService;

/**
 * Implementation of the agent run lookup of a pull request.
 *
 * No agent run records the pull request it opens yet, so no pull request is
 * linked to one and the answer is always empty: the agent owner check then
 * has nothing to compare, while the author, pusher and commit author checks
 * still apply.
 */
@Service
public class PullRequestRunLinkQueryServiceImpl implements PullRequestRunLinkQueryService {

    @Override
    public Optional<PullRequestRunLink> findRunLink(UUID organizationId, String repositoryFullName, int number) {
        return Optional.empty();
    }
}
