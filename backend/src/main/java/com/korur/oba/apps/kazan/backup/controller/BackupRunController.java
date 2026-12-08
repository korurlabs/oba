package com.korur.oba.apps.kazan.backup.controller;

// 1. Framework-level
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 2. Third-party
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

import jakarta.validation.Valid;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.controller.BackupRunControllerLogConstant;
import com.korur.oba.apps.kazan.backup.constant.controller.BackupRunControllerResponseConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunListResponse;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.CustomResponse;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.annotation.RequiredUserAccess;
import com.korur.oba.dojo.util.ResponseUtil;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * REST controller for the backup runs Oba stored for an organization's backup sources. Members and
 * above may read them, guests may not; runs are written only by a sync.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/kazan/backup-runs")
@Tag(name = "Backup runs", description = "Backups seen in Azure for the organization's backup sources")
public class BackupRunController {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(BackupRunController.class);

    private final BackupRunQueryService runQueryService;
    private final LoggingService loggingService;

    /**
     * Lists one page of runs, newest first.
     */
    @GetMapping
    @RequiredUserAccess(OrganizationMemberRole.MEMBER)
    @Operation(summary = "List backup runs", description = "One page of the organization's backup runs, newest "
            + "start first. Optional filters, combined: sourceId, exact; startedBy; status; startedFrom keeps runs "
            + "started at or after, startedTo runs started before, both ISO-8601 instants. sortBy takes startedAt, "
            + "finishedAt, startedBy, status, externalName or syncedAt")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Successful operation"),
            @ApiResponse(responseCode = "400", description = "Missing or malformed X-Organization-ID header"),
            @ApiResponse(responseCode = "403", description = "GUEST role (ORG_SEC_003), no access to Kazan "
                    + "(APP_SEC_001), not a member, or membership or organization disabled (ORG_SEC_001, "
                    + "ORG_SEC_005)"),
            @ApiResponse(responseCode = "422", description = "Page below 1, amount outside 1 to 50, unknown "
                    + "startedBy or status, or a malformed source id or instant (GEN_VAL_001)"),
            @ApiResponse(responseCode = "500", description = "Internal server error")
    })
    public ResponseEntity<CustomResponse<List<BackupRunListResponse>>> listRuns(
            @RequestHeader(CommonConstant.HEADER_ORGANIZATION_ID) UUID organizationId,
            @Valid @ModelAttribute @ParameterObject BackupRunQueryRequest query) {
        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, BackupRunControllerLogConstant.RUN_LIST_REQUEST);

        Page<BackupRunListResponse> response = runQueryService.listRuns(organizationId, query);

        loggingService.observe(LOG_PREFIX, LogLayer.CONTROLLER, BackupRunControllerLogConstant.RUN_LIST_COMPLETED);

        return ResponseUtil.ok(BackupRunControllerResponseConstant.RESPONSE_RUN_LIST_RETRIEVED, response);
    }
}
