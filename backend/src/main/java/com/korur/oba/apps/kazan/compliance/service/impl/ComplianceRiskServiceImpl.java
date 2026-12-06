package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceRiskServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceLinkReplacement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceRiskService}: the writes to an organization's risk
 * register.
 *
 * Bigger picture:
 * A create checks the request and the assets first, then takes the next number from
 * the organization's risk counter, whose upsert holds the settings row lock until
 * the transaction ends, and reads the prefix after that lock. Number and key are set
 * before the risk is first flushed; a create that fails rolls its number back. The
 * database generates the score on every write and Hibernate reads it back, so the
 * answer carries the new score and level. The organization ADMIN role is checked
 * once per request by the access interceptor, and a risk or asset of another
 * organization reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceRiskServiceImpl implements ComplianceRiskService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskServiceImpl.class);

    // Saves and deletes the organization's risks.
    private final ComplianceRiskRepository riskRepository;

    // Copies the request fields onto a new or existing risk.
    private final ComplianceRiskMapper riskMapper;

    // Checks that the risk exists and that its approval and acceptance are consistent.
    private final ComplianceRiskValidator riskValidator;

    // Resolves the asset IDs of a create and links them to the new risk.
    private final ComplianceRiskMapperHelper riskMapperHelper;

    // Builds the answer of a write in the same shape as a register row.
    private final ComplianceRiskQueryService riskQueryService;

    // Hands out the next risk number under the settings row lock.
    private final ComplianceSettingService settingService;

    // Reads the risk key prefix in force for the organization.
    private final ComplianceSettingQueryService settingQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Creates a risk of the organization on its assets, with the next key of its risk counter.
     *
     * Step 1 - Validate the assessment and the assets:
     * The request is mapped to a new risk, whose approval and acceptance are checked.
     * One {@link ComplianceRiskMapperHelper#replaceAssets} call links the requested
     * assets, and every asset ID must name an asset of the organization. All of this
     * happens before any number is taken, so a refused request never uses up a number.
     *
     * Step 2 - Take the next number and build the key:
     * The number comes from the organization's risk counter, whose upsert holds the
     * settings row lock until the transaction ends, so two creates at once never get the
     * same number. The prefix is read after that lock and the key is formatted with
     * Locale.ROOT, so its digits stay ASCII whatever the server's locale.
     *
     * Step 3 - Store the risk:
     * Organization, number, key, creator and last editor are set before the
     * first flush, so the row is never written without them. The database generates
     * the score and Hibernate reads it back.
     *
     * Step 4 - Log the create and return the risk:
     * The create is logged with its key, score and asset count, and the answer has the
     * same shape as a register row, with the level of the new score.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who creates the risk
     * @param organizationId the organization of the request
     * @param request        the risk fields and the IDs of its assets
     * @return the created risk
     */
    @Override
    @Transactional
    public ComplianceRiskResponse createRisk(User user, UUID organizationId, ComplianceRiskCreateRequest request) {
        // 1. Validate the assessment and the assets
        ComplianceRisk risk = riskMapper.toEntity(request);
        validateAssessment(risk);
        ComplianceLinkReplacement<ComplianceAsset> assets = riskMapperHelper.replaceAssets(organizationId, risk,
                request.assetIds());

        // 2. Take the next number and build the key
        int number = settingService.nextRiskNumber(organizationId);
        String prefix = settingQueryService.getRiskKeyPrefix(organizationId);

        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceRiskConstant.KEY_FORMAT, prefix, number);

        // 3. Store the risk
        risk.setOrganizationId(organizationId);
        risk.setNumber(number);
        risk.setKey(key);
        risk.setCreatedBy(user);
        risk.setUpdatedBy(user);
        risk = riskRepository.saveAndFlush(risk);

        // 4. Log the create and return the risk
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_CREATED, risk.getId(), organizationId, key,
                risk.getScore(), assets.linked().size());

        return riskQueryService.toResponse(organizationId, risk);
    }

    /**
     * Purpose:
     * Replaces the fields of a risk of the organization; the key, the number and the
     * links to assets, requirements and vulnerabilities stay.
     *
     * Bigger picture:
     * The approval and acceptance are checked on the resulting fields, so an approved
     * risk always names its date and approvers and an accepted one its justification.
     * The database recomputes the score, so the answer carries the new level. The
     * version the client read must be the stored one, checked by
     * {@link ComplianceRiskValidator#ensureVersion}, so an edit from an older screen is
     * refused with 409 instead of overwriting a newer change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the new risk fields and the version they are based on
     * @return the updated risk
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the risk changed since
     *         the client read it
     */
    @Override
    @Transactional
    public ComplianceRiskResponse updateRisk(User user, UUID organizationId, UUID riskId,
                                             ComplianceRiskUpdateRequest request) {
        // Load the risk of this organization; a risk of another organization or a deleted one answers 404.
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        // Refuse the edit when someone saved the risk or its links after this client read it, so no change is lost.
        riskValidator.ensureVersion(organizationId, risk, request.version());

        // Copy the new fields and check approval and acceptance on the result, so a refused request changes nothing.
        // The asset, requirement and vulnerability links stay as they are: they change only through the link PUTs,
        // so a field edit made from an older screen never drops a link someone added meanwhile.
        riskMapper.updateEntity(risk, request);
        validateAssessment(risk);
        risk.setUpdatedBy(user);
        risk = riskRepository.saveAndFlush(risk);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_UPDATED, riskId, organizationId, risk.getScore());

        return riskQueryService.toResponse(organizationId, risk);
    }

    /**
     * Purpose:
     * Soft deletes a risk of the organization.
     *
     * Bigger picture:
     * Only the risk row is marked deleted. The rows of the three join tables it owns
     * stay but are no longer read, so the register's history stays complete; the
     * number is never reused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who deletes
     * @param organizationId the organization of the request
     * @param riskId         the risk
     */
    @Override
    @Transactional
    public void deleteRisk(User user, UUID organizationId, UUID riskId) {
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);

        // Marks only the risk as deleted. A JPA delete would also remove the rows of
        // the three join tables the risk owns.
        riskRepository.deleteByIdWithoutRelations(risk.getId());

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_DELETED, riskId, organizationId);
    }

    /**
     * Purpose:
     * Checks the approval and the acceptance of a risk whose fields the request has
     * just set.
     *
     * Bigger picture:
     * Runs on the mapped entity rather than the request, so a create and an update are
     * checked by the same rules on the values that will be stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param risk the risk with the request's fields
     */
    private void validateAssessment(ComplianceRisk risk) {
        riskValidator.validateApproval(risk.getApproval(), risk.getApprovedOn(), risk.getApprovedBy());
        riskValidator.validateAcceptance(risk.getTreatment(), risk.getAcceptanceJustification());
    }
}
