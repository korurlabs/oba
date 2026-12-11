package com.korur.oba.connect.github.mock_data;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

// 4. Internal
import com.korur.oba.connect.github.properties.GithubProperties;

/**
 * Webhook configuration, signatures and delivery bodies shaped as GitHub's webhook payloads
 * (https://docs.github.com/en/webhooks/webhook-events-and-payloads), trimmed to the fields read
 * plus a few that are not, so unknown fields are proven harmless.
 */
public final class GithubWebhookMocks {

    // The example secret of https://docs.github.com/en/webhooks/using-webhooks/validating-webhook-deliveries.
    public static final String DOC_SECRET = "It's a Secret to Everybody";
    public static final String DOC_PAYLOAD = "Hello, World!";
    public static final String DOC_SIGNATURE =
            "sha256=757107ea0eb2509fc211221cce984b8a37570b6d7586c22c46f4379c8b043e17";

    public static final String SECRET = "webhook-secret-for-tests";
    public static final String INSTALLATION_ID = GithubMocks.INSTALLATION_ID;
    public static final String FULL_NAME = "acme/shop";
    public static final String DELIVERY_ID = "72d3162e-cc78-11e3-81ab-4c9367dc0958";

    private GithubWebhookMocks() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Webhook configuration without the App's private key: deliveries are accepted, calls are not.
     */
    public static GithubProperties webhookProperties(String secret, UUID organizationId) {
        GithubProperties properties = new GithubProperties();
        properties.setInstallationId(INSTALLATION_ID);
        properties.setOrganizationId(organizationId);
        properties.setWebhookSecret(secret);
        return properties;
    }

    /**
     * Signs a body as GitHub does: "sha256=" and the HMAC-SHA256 hex digest under the secret.
     */
    public static String sign(String secret, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException(exception);
        }
    }

    public static byte[] bytes(String body) {
        return body.getBytes(StandardCharsets.UTF_8);
    }

    private static String envelope(String action, String installationId, String parts) {
        return """
                {"action":"%s","installation":{"id":%s,"node_id":"MDIz"},
                 "repository":{"id":42,"full_name":"%s","private":true,"default_branch":"main"},
                 "sender":{"login":"ada-dev","type":"User","id":7},
                 %s}
                """.formatted(action, installationId, FULL_NAME, parts);
    }

    private static String pullRequestPart(String mergedAt) {
        // A pull request without a merge time is still open; one with a merge time is closed by that merge.
        String state = "open";
        String mergedAtJson = "null";
        if (mergedAt != null) {
            state = "closed";
            mergedAtJson = "\"" + mergedAt + "\"";
        }
        return """
                "pull_request":{"number":17,"title":"Fix the menu","state":"%s","draft":false,
                 "merged_at":%s,"updated_at":"2026-11-29T09:00:00Z","user":{"login":"kazan-agent","type":"User"},
                 "author_association":"MEMBER","head":{"repo":{"id":42,"full_name":"%s","private":true},
                  "ref":"fix/ACME-17-menu","sha":"head-sha-1","label":"acme:fix/ACME-17-menu"},
                 "base":{"ref":"main","sha":"base-sha-1",
                  "repo":{"id":42,"full_name":"%s","private":true,"default_branch":"main"}},
                 "html_url":"https://github.com/x"}
                """.formatted(state, mergedAtJson, FULL_NAME, FULL_NAME);
    }

    public static String pullRequest(String action, String mergedAt) {
        return envelope(action, INSTALLATION_ID, "\"number\":17," + pullRequestPart(mergedAt));
    }

    public static String pullRequestOfInstallation(long installationId) {
        return envelope("opened", Long.toString(installationId), "\"number\":17," + pullRequestPart(null));
    }

    public static String review() {
        return envelope("submitted", INSTALLATION_ID, """
                "review":{"id":901,"user":{"login":"reviewer-one","type":"User"},"body":"Please rename it",
                 "state":"changes_requested","commit_id":"head-sha-1",
                 "html_url":"https://github.com/acme/shop/pull/17#pullrequestreview-901",
                 "submitted_at":"2026-11-29T09:10:00Z","author_association":"MEMBER"},
                """ + pullRequestPart(null));
    }

    public static String reviewComment() {
        return envelope("created", INSTALLATION_ID, """
                "comment":{"id":5001,"pull_request_review_id":901,"in_reply_to_id":null,
                 "user":{"login":"reviewer-one","type":"User"},"body":"Off by one here","path":"src/menu.ts",
                 "line":12,"commit_id":"head-sha-1",
                 "html_url":"https://github.com/acme/shop/pull/17#discussion_r5001",
                 "created_at":"2026-11-29T09:11:00Z"},
                """ + pullRequestPart(null));
    }

    public static String issueComment(boolean onPullRequest) {
        String pullRequest = onPullRequest
                ? ",\"pull_request\":{\"url\":\"https://api.github.com/repos/x/pulls/17\",\"merged_at\":null}"
                : "";
        return envelope("created", INSTALLATION_ID, """
                "issue":{"number":17,"title":"Fix the menu","state":"open","updated_at":"2026-11-29T09:00:00Z",
                 "user":{"login":"kazan-agent","type":"User"}%s},
                "comment":{"id":7001,"user":{"login":"github-actions[bot]","type":"Bot"},"body":"Deployed",
                 "html_url":"https://github.com/acme/shop/pull/17#issuecomment-7001",
                 "created_at":"2026-11-29T09:12:00Z","author_association":"NONE"}
                """.formatted(pullRequest));
    }

    public static String workflowRun() {
        return envelope("completed", INSTALLATION_ID, """
                "workflow_run":{"id":30433642,"name":"CI","path":".github/workflows/ci.yml","event":"pull_request",
                 "status":"completed","conclusion":"failure","head_sha":"head-sha-1",
                 "head_branch":"fix/ACME-17-menu","run_attempt":2,
                 "head_repository":{"id":1296269,"full_name":"acme/shop","private":true},
                 "pull_requests":[{"number":17,"head":{"ref":"fix/ACME-17-menu","sha":"head-sha-1"}}],
                 "html_url":"https://github.com/acme/shop/actions/runs/30433642",
                 "created_at":"2026-11-29T09:00:00Z","updated_at":"2026-11-29T09:20:00Z"},
                "workflow":{"id":161335,"name":"CI"}
                """);
    }
}
