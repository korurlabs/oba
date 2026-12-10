package com.korur.oba.connect.github.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

// 2. Third-party
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.api.GithubApiDelivery;
import com.korur.oba.connect.github.dto.api.GithubApiIssueComment;
import com.korur.oba.connect.github.dto.api.GithubApiPullRequest;
import com.korur.oba.connect.github.dto.api.GithubApiReviewComment;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubIssueCommentEvent;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.dto.event.GithubPullRequestReviewEvent;
import com.korur.oba.connect.github.dto.event.GithubReviewCommentEvent;
import com.korur.oba.connect.github.dto.event.GithubWorkflowRunEvent;
import com.korur.oba.connect.github.dto.response.GithubWebhookResponse;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.mapper.GithubPayloadMapper;
import com.korur.oba.connect.github.properties.GithubProperties;
import com.korur.oba.connect.github.service.GithubWebhookService;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.github.constant.service.GithubWebhookServiceLogConstant.*;

/**
 * Reads the deliveries of the five subscribed events and publishes their neutral events. The
 * payload shapes are GitHub's, from https://docs.github.com/en/webhooks/webhook-events-and-payloads.
 * A delivery is published once per receipt; GitHub sends a redelivery with the same delivery id,
 * which the event carries, so a listener can tell a repeat.
 */
@Service
@RequiredArgsConstructor
public class GithubWebhookServiceImpl implements GithubWebhookService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GithubWebhookServiceImpl.class);

    private static final String PART_ROOT = "an object body";
    private static final String PART_INSTALLATION = "installation";
    private static final String PART_REPOSITORY = "repository";
    private static final String PART_SENDER = "sender";
    private static final String PART_PULL_REQUEST = "pull_request with head and base";
    private static final String PART_REVIEW = "review";
    private static final String PART_COMMENT = "comment";
    private static final String PART_ISSUE = "issue";
    private static final String PART_WORKFLOW_RUN = "workflow_run";

    private final ObjectMapper objectMapper;
    private final GithubProperties githubProperties;
    private final GithubPayloadMapper payloadMapper;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final LoggingService loggingService;

    /**
     * Reads and publishes one delivery; see the interface for the contract.
     */
    @Override
    public GithubWebhookResponse receiveDelivery(UUID organizationId, String event, String deliveryId, byte[] body) {
        requireDeliveryId(deliveryId, event);
        if (!isSubscribed(event)) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DELIVERY_IGNORED_EVENT, deliveryId, event);
            return new GithubWebhookResponse(event, false);
        }
        JsonNode root = readRoot(body, event, deliveryId);
        GithubApiDelivery delivery = read(root, GithubApiDelivery.class, PART_ROOT, event, deliveryId);
        require(delivery.installation(), PART_INSTALLATION, event, deliveryId);
        String installationId = String.valueOf(delivery.installation().id());
        if (!installationId.equals(githubProperties.getInstallationId().trim())) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, DELIVERY_IGNORED_INSTALLATION, deliveryId, event,
                    installationId);
            return new GithubWebhookResponse(event, false);
        }
        require(delivery.repository() == null ? null : delivery.repository().fullName(), PART_REPOSITORY, event,
                deliveryId);
        require(delivery.sender(), PART_SENDER, event, deliveryId);
        GithubDeliveryContext context = new GithubDeliveryContext(organizationId, deliveryId, delivery.action(),
                delivery.repository().fullName(), delivery.sender().login(), delivery.sender().type());

        Optional<Object> published = switch (event) {
            case GithubConstant.EVENT_PULL_REQUEST -> Optional.of(buildPullRequestEvent(context, delivery));
            case GithubConstant.EVENT_PULL_REQUEST_REVIEW -> Optional.of(reviewEvent(context, delivery));
            case GithubConstant.EVENT_PULL_REQUEST_REVIEW_COMMENT -> Optional.of(reviewCommentEvent(context, delivery, root));
            case GithubConstant.EVENT_ISSUE_COMMENT -> issueCommentEvent(context, delivery, root);
            default -> Optional.of(workflowRunEvent(context, delivery));
        };
        if (published.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DELIVERY_IGNORED_NOT_PULL_REQUEST, deliveryId, event);
            return new GithubWebhookResponse(event, false);
        }
        applicationEventPublisher.publishEvent(published.get());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DELIVERY_PUBLISHED, deliveryId, event, context.action(),
                context.repositoryFullName(), published.get().getClass().getSimpleName());
        return new GithubWebhookResponse(event, true);
    }

    private GithubPullRequestEvent buildPullRequestEvent(GithubDeliveryContext context, GithubApiDelivery delivery) {
        GithubApiPullRequest pullRequest = requirePullRequest(delivery, GithubConstant.EVENT_PULL_REQUEST, context);
        String defaultBranch = null;
        // A base that names its repository names the default branch too; without one, no merge counts as a merge
        // into the default branch.
        if (pullRequest.base().repo() != null) {
            defaultBranch = pullRequest.base().repo().defaultBranch();
        }
        String authorLogin = null;
        // A delivery may leave out who opened the pull request; the event then names no author.
        if (pullRequest.user() != null) {
            authorLogin = pullRequest.user().login();
        }
        String headRepository = null;
        // The head of a pull request from a deleted fork names no repository; the event then names none.
        if (pullRequest.head().repo() != null) {
            headRepository = pullRequest.head().repo().fullName();
        }
        return new GithubPullRequestEvent(context, pullRequest.number(), pullRequest.head().sha(),
                pullRequest.head().ref(), pullRequest.base().ref(), authorLogin, pullRequest.mergedAt() != null,
                delivery.before(), defaultBranch, pullRequest.draft(), pullRequest.authorAssociation(),
                headRepository);
    }

    private GithubPullRequestReviewEvent reviewEvent(GithubDeliveryContext context, GithubApiDelivery delivery) {
        GithubApiPullRequest pullRequest =
                requirePullRequest(delivery, GithubConstant.EVENT_PULL_REQUEST_REVIEW, context);
        require(delivery.review(), PART_REVIEW, GithubConstant.EVENT_PULL_REQUEST_REVIEW, context.deliveryId());
        return new GithubPullRequestReviewEvent(context, pullRequest.number(), pullRequest.head().sha(),
                payloadMapper.toReviewPayload(delivery.review()));
    }

    private GithubReviewCommentEvent reviewCommentEvent(GithubDeliveryContext context, GithubApiDelivery delivery,
                                                        JsonNode root) {
        GithubApiPullRequest pullRequest =
                requirePullRequest(delivery, GithubConstant.EVENT_PULL_REQUEST_REVIEW_COMMENT, context);
        GithubApiReviewComment comment = read(root.get(PART_COMMENT), GithubApiReviewComment.class, PART_COMMENT,
                GithubConstant.EVENT_PULL_REQUEST_REVIEW_COMMENT, context.deliveryId());
        return new GithubReviewCommentEvent(context, pullRequest.number(), pullRequest.head().sha(),
                payloadMapper.toReviewCommentPayload(comment));
    }

    /**
     * Every pull request is an issue, and its conversation comments arrive as issue_comment; the
     * issue's pull_request part tells them from comments on plain issues, which raise nothing.
     */
    private Optional<Object> issueCommentEvent(GithubDeliveryContext context, GithubApiDelivery delivery,
                                               JsonNode root) {
        require(delivery.issue(), PART_ISSUE, GithubConstant.EVENT_ISSUE_COMMENT, context.deliveryId());
        if (delivery.issue().pullRequest() == null) {
            return Optional.empty();
        }
        GithubApiIssueComment comment = read(root.get(PART_COMMENT), GithubApiIssueComment.class, PART_COMMENT,
                GithubConstant.EVENT_ISSUE_COMMENT, context.deliveryId());
        return Optional.of(new GithubIssueCommentEvent(context, delivery.issue().number(),
                payloadMapper.toIssueCommentPayload(comment)));
    }

    private GithubWorkflowRunEvent workflowRunEvent(GithubDeliveryContext context, GithubApiDelivery delivery) {
        require(delivery.workflowRun(), PART_WORKFLOW_RUN, GithubConstant.EVENT_WORKFLOW_RUN, context.deliveryId());
        return new GithubWorkflowRunEvent(context, payloadMapper.toWorkflowRunPayload(delivery.workflowRun()));
    }

    private GithubApiPullRequest requirePullRequest(GithubApiDelivery delivery, String event,
                                                    GithubDeliveryContext context) {
        GithubApiPullRequest pullRequest = delivery.pullRequest();
        boolean complete = pullRequest != null && pullRequest.head() != null && pullRequest.base() != null;
        require(complete ? pullRequest : null, PART_PULL_REQUEST, event, context.deliveryId());
        return pullRequest;
    }

    private static boolean isSubscribed(String event) {
        return GithubConstant.EVENT_PULL_REQUEST.equals(event)
                || GithubConstant.EVENT_PULL_REQUEST_REVIEW.equals(event)
                || GithubConstant.EVENT_PULL_REQUEST_REVIEW_COMMENT.equals(event)
                || GithubConstant.EVENT_ISSUE_COMMENT.equals(event)
                || GithubConstant.EVENT_WORKFLOW_RUN.equals(event);
    }

    private JsonNode readRoot(byte[] body, String event, String deliveryId) {
        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JacksonException exception) {
            throw unreadable(PART_ROOT, event, deliveryId, exception);
        }
        if (root == null || !root.isObject()) {
            throw unreadable(PART_ROOT, event, deliveryId);
        }
        return root;
    }

    private <T> T read(JsonNode node, Class<T> type, String part, String event, String deliveryId) {
        if (node == null || !node.isObject()) {
            throw unreadable(part, event, deliveryId);
        }
        try {
            return objectMapper.treeToValue(node, type);
        } catch (JacksonException | IllegalArgumentException exception) {
            throw unreadable(part, event, deliveryId, exception);
        }
    }

    private void require(Object part, String partName, String event, String deliveryId) {
        if (part == null) {
            throw unreadable(partName, event, deliveryId);
        }
    }

    /**
     * Refuses a delivery whose id is not GitHub's GUID, logging only its length, since the value is
     * not covered by the signature and may be anything up to the server's header limit. The 400 shows
     * the delivery as failed in the App's delivery log.
     */
    private void requireDeliveryId(String deliveryId, String event) {
        if (deliveryId == null || !GithubConstant.DELIVERY_ID_PATTERN.matcher(deliveryId).matches()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, DELIVERY_ID_INVALID, event,
                    deliveryId == null ? 0 : deliveryId.length());
            throw new BadRequestException(ExceptionDomainGithubError.API_GITHUB_DELIVERY_ID_INVALID);
        }
    }

    /**
     * Logs which part is missing, never the body, and answers 400 so the delivery shows as failed
     * in the App's delivery log.
     */
    private BadRequestException unreadable(String part, String event, String deliveryId) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, DELIVERY_UNREADABLE, deliveryId, event, part);
        return new BadRequestException(ExceptionDomainGithubError.API_GITHUB_DELIVERY_UNREADABLE);
    }

    /**
     * As {@link #unreadable(String, String, String)}, with the parser's exception as the cause of the
     * log line.
     */
    private BadRequestException unreadable(String part, String event, String deliveryId, Exception cause) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, DELIVERY_UNREADABLE, deliveryId, event, part, cause);
        return new BadRequestException(ExceptionDomainGithubError.API_GITHUB_DELIVERY_UNREADABLE);
    }
}
