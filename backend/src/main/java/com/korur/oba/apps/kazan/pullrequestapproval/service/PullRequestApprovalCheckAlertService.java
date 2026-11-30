package com.korur.oba.apps.kazan.pullrequestapproval.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Command service for the alerts on "Kazan human approval" checks that no stored approval
 * explains.
 */
public interface PullRequestApprovalCheckAlertService {

    /**
     * Reads the head commit of every open pull request of one repository, and of every pull
     * request closed since the repository's mark, and the approval check runs of the approvals App
     * on it, and raises one incident for each passing check run that no stored approval explains.
     * A check run is explained by the approval whose ID it carries as its external ID, in the same
     * organization and repository and on the same commit; the check run ID Kazan stored is not
     * compared, since two completions of one approval may each post a check. A head with more
     * check runs than are read raises one incident of its own. A check run or head that already
     * raised an incident raises none again.
     *
     * Each incident is recorded and reported in one transaction, so an incident that could not
     * be reported is tried again on the next call. A GitHub failure is thrown to the caller. Only
     * a call that read the repository without an exception moves the mark to the instant it
     * started; before the first such call, the closed pull requests of the configured initial
     * lookback are read.
     *
     * @param organizationId     organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name", as the approval list spells it
     * @return the number of incidents raised by this call
     */
    int reconcileChecks(UUID organizationId, String repositoryFullName);
}
