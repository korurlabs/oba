package com.korur.oba.apps.kazan.pullrequestapproval.properties;

// 1. Framework-level
import org.springframework.boot.context.properties.ConfigurationProperties;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalConstant;

/**
 * Configuration properties for pull request approvals.
 * Bound from application.properties with prefix "oba.kazan.pull-request-approvals".
 *
 * The default is an empty list, so an environment that sets nothing refuses
 * every approval rather than approving in a repository nobody chose.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = PullRequestApprovalConstant.PROPERTIES_PREFIX)
public class PullRequestApprovalProperties {

    /**
     * Repositories, as "owner/name", whose pull requests Kazan approves. Only
     * these repositories carry the "Kazan approvals" App, which posts the check.
     */
    private List<String> repositories = new ArrayList<>();

    /**
     * How far back the first round of the approval check alerts reads a
     * repository's closed pull requests, before the repository has a mark.
     * Later rounds read from the mark, however long oba was down.
     */
    private Duration checkAlertInitialLookback = Duration.ofHours(24);
}
