package com.korur.oba.connect.github.client;

// 1. Framework-level
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.dto.api.GithubApiReview;
import com.korur.oba.connect.github.dto.api.GithubApiReviewRequest;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.connect.github.helper.GithubErrorTranslator;
import com.korur.oba.connect.github.mapper.GithubPayloadMapper;
import com.korur.oba.connect.github.properties.GithubReviewerProperties;
import com.korur.oba.connect.github.validator.GithubReviewerValidator;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.github.constant.client.GithubReviewerClientLogConstant.*;

/**
 * Posts pull request reviews as the reviewer account, a GitHub user with write access to the repositories it
 * reviews, because GitHub counts an approval toward the merge rule only from such a user. It signs in with that
 * user's token from {@link GithubReviewerProperties}, which only this backend holds, never with an App
 * installation token like {@link GithubClient} and {@link GithubApprovalsClient}. The token is never logged and
 * never part of an exception or an answer.
 *
 * It decides no access: the caller has checked the agent, the repository and the pull request. Its own checks,
 * the token, the repository name and GitHub's answer, live in {@link GithubReviewerValidator}. A failure is
 * logged and thrown as a GHB error (see {@link GithubErrorTranslator}). Posting a review is not idempotent, so a
 * post is never repeated, and one without a definite answer throws {@link GithubOutcomeUnknownException}.
 */
public class GithubReviewerClient {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(GithubReviewerClient.class);

    private final RestClient restClient;
    private final GithubReviewerProperties properties;
    private final GithubPayloadMapper payloadMapper;
    private final GithubReviewerValidator githubReviewerValidator;
    private final LoggingService loggingService;

    /**
     * Creates the client.
     *
     * @param restClient              a client with the GitHub API base URL, its headers and timeouts
     * @param properties              the reviewer account's configuration
     * @param payloadMapper           maps GitHub's payloads
     * @param githubReviewerValidator checks the token, the repository name and GitHub's answer
     * @param loggingService          the logging service
     */
    public GithubReviewerClient(RestClient restClient, GithubReviewerProperties properties,
                                GithubPayloadMapper payloadMapper, GithubReviewerValidator githubReviewerValidator,
                                LoggingService loggingService) {
        this.restClient = restClient;
        this.properties = properties;
        this.payloadMapper = payloadMapper;
        this.githubReviewerValidator = githubReviewerValidator;
        this.loggingService = loggingService;
    }

    /**
     * Tells whether the reviewer account's token is set (see {@link GithubReviewerProperties#isTokenSet}).
     * {@link #createReview} may be called only when this is true.
     *
     * @return true when reviews can be posted
     */
    public boolean isTokenSet() {
        return properties.isTokenSet();
    }

    /**
     * Submits a review of a pull request on one commit, with its event and its text.
     *
     * GitHub stores the review only once it accepted the request, so an answer in the 4xx range or an unusable
     * repository name means no review was posted. Any other failure may come after GitHub stored it and throws
     * {@link GithubOutcomeUnknownException}.
     *
     * @param fullName the repository's "owner/name"
     * @param number   the pull request number
     * @param headSha  the commit the review was written on
     * @param event    "APPROVE", "REQUEST_CHANGES" or "COMMENT"
     * @param body     the review text, Markdown
     * @return the posted review
     * @throws InternalServerErrorException  {@link ExceptionDomainGithubError#INT_GITHUB_NOT_CONFIGURED} when the
     *                                       token is blank, {@link ExceptionInternalError#UNEXPECTED} when the
     *                                       repository name is not "owner/name"; both before anything is sent
     * @throws GithubOutcomeUnknownException when GitHub timed out, the connection broke, it answered with a server
     *                                       error or its answer held no review ID
     */
    public GithubReviewPayload createReview(String fullName, int number, String headSha, String event, String body) {
        // Without the token nothing can be posted, so nothing is sent.
        githubReviewerValidator.ensureTokenSet(fullName, number);
        // The review's address needs both the owner and the name.
        githubReviewerValidator.ensureOwnerAndName(fullName);
        // The owner and the name are two path variables, because one variable would encode the "/" between them.
        String[] repositoryName = fullName.split(GithubConstant.FULL_NAME_SEPARATOR, 2);
        // Post the review once, on the commit the reviewer read: a repeated post can leave two reviews.
        GithubApiReview review = postReview(repositoryName, number, new GithubApiReviewRequest(headSha, event, body));
        // An answer without the review's ID leaves open whether GitHub stored it.
        githubReviewerValidator.ensureReviewAnswered(review, fullName, number, headSha);
        loggingService.info(LOG_PREFIX, LogLayer.CLIENT, REVIEW_CREATED, review.id(), event, headSha, number,
                fullName);
        return payloadMapper.toReviewPayload(review);
    }

    /**
     * Sends the review with the reviewer account's token. Only an answer in the 4xx range proves GitHub stored
     * no review; a server error or a call without an answer may have stored one.
     */
    private GithubApiReview postReview(String[] repositoryName, int number, GithubApiReviewRequest request) {
        String fullName = repositoryName[0] + GithubConstant.FULL_NAME_SEPARATOR + repositoryName[1];
        try {
            return restClient.post()
                    .uri(GithubConstant.PATH_PULL_REQUEST_REVIEWS, repositoryName[0], repositoryName[1], number)
                    .headers((HttpHeaders headers) -> headers.setBearerAuth(properties.getToken().trim()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(GithubApiReview.class);
        } catch (RestClientResponseException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_STATUS, exception, fullName, number,
                    exception.getStatusCode().value());
            // A refusal proves no review was stored; anything else may have stored one.
            if (exception.getStatusCode().is4xxClientError()) {
                throw GithubErrorTranslator.fromResponse(exception);
            }
            throw new GithubOutcomeUnknownException();
        } catch (RestClientException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.CLIENT, CALL_FAILED_IO, exception, fullName, number);
            throw new GithubOutcomeUnknownException();
        }
    }
}
