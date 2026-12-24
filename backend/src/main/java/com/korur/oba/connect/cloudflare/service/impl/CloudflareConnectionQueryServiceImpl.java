package com.korur.oba.connect.cloudflare.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.cloudflare.constant.service.CloudflareConnectionQueryServiceLogConstant;
import com.korur.oba.connect.cloudflare.dto.CloudflarePosturePrincipal;
import com.korur.oba.connect.cloudflare.dto.response.CloudflareConnectionResponse;
import com.korur.oba.connect.cloudflare.entity.CloudflareConnection;
import com.korur.oba.connect.cloudflare.mapper.CloudflareConnectionMapper;
import com.korur.oba.connect.cloudflare.repository.CloudflareConnectionRepository;
import com.korur.oba.connect.cloudflare.service.CloudflareConnectionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Reads an organization's Cloudflare connection; see {@link CloudflareConnectionQueryService}.
 *
 * Bigger picture:
 * The admin's read goes through the organization of the request, so another organization's connection is
 * never listed. The posture lookup has no organization of its own: there the Access application decides it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CloudflareConnectionQueryServiceImpl implements CloudflareConnectionQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CloudflareConnectionQueryServiceImpl.class);

    private final CloudflareConnectionRepository cloudflareConnectionRepository;
    private final CloudflareConnectionMapper cloudflareConnectionMapper;
    private final LoggingService loggingService;

    @Override
    public List<CloudflareConnectionResponse> listConnections(UUID organizationId) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                CloudflareConnectionQueryServiceLogConstant.CONNECTIONS_LISTING);
        // The organization has at most one connection.
        Optional<CloudflareConnection> connection = cloudflareConnectionRepository.findByOrganizationId(organizationId);
        // The list holds that one connection's response, or nothing.
        List<CloudflareConnectionResponse> responses = buildConnectionResponses(connection);
        // Record how many came back.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                CloudflareConnectionQueryServiceLogConstant.CONNECTIONS_LISTED, responses.size());
        return responses;
    }

    @Override
    public Optional<CloudflarePosturePrincipal> findAccessApplication(String teamDomain, String audTag) {
        // Record what was asked, without the values, which identify the organization's Cloudflare account.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                CloudflareConnectionQueryServiceLogConstant.ORGANIZATION_FINDING);
        // Both values must match one connection; the tag alone is unique, the team domain pins its issuer.
        Optional<CloudflareConnection> connection = cloudflareConnectionRepository.findByAudTagAndTeamDomain(
                audTag, teamDomain);
        // The matched connection becomes the caller of the posture API.
        Optional<CloudflarePosturePrincipal> caller = buildPosturePrincipal(connection);
        // Record whether an organization was found.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                CloudflareConnectionQueryServiceLogConstant.ORGANIZATION_FOUND, caller.isPresent());
        return caller;
    }

    /**
     * Purpose:
     * Turns the connection an Access application matched into the caller of the posture API.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param connection the matched connection, or empty
     * @return the caller, empty when no connection matched
     */
    private Optional<CloudflarePosturePrincipal> buildPosturePrincipal(Optional<CloudflareConnection> connection) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                CloudflareConnectionQueryServiceLogConstant.PRINCIPAL_BUILDING, connection.isPresent());
        Optional<CloudflarePosturePrincipal> caller = Optional.empty();
        // No matching connection means no caller.
        if (connection.isPresent()) {
            caller = Optional.of(cloudflareConnectionMapper.toPosturePrincipal(connection.get()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                CloudflareConnectionQueryServiceLogConstant.PRINCIPAL_BUILT, caller.isPresent());
        return caller;
    }

    private List<CloudflareConnectionResponse> buildConnectionResponses(Optional<CloudflareConnection> connection) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                CloudflareConnectionQueryServiceLogConstant.RESPONSES_BUILDING, connection.isPresent());
        List<CloudflareConnectionResponse> responses = new ArrayList<>();
        // An organization without a connection gets an empty list.
        if (connection.isPresent()) {
            responses.add(cloudflareConnectionMapper.toResponse(connection.get()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                CloudflareConnectionQueryServiceLogConstant.RESPONSES_BUILT, responses.size());
        return responses;
    }
}
