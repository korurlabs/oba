package com.korur.oba.apps.otak.fact.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.exception.ExceptionDomainOtakError;
import com.korur.oba.apps.otak.fact.constant.FactExceptionLogConstant;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.apps.otak.fact.enums.FactStatus;
import com.korur.oba.apps.otak.fact.enums.FactVisibility;
import com.korur.oba.apps.otak.fact.repository.FactRepository;
import com.korur.oba.apps.otak.fact.repository.FactVersionRepository;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Checks the owner, end date and open proposal of a fact, whether a version can still be approved or retired, and which
 * version may be read. Locks the fact that a version is added to or decided on; a read takes no lock.
 *
 * Bigger picture:
 * Holds the rules that need stored data or today's date, which the request can not check itself. The service calls it
 * before it stores a version or a decision, so a refused proposal or decision changes nothing, and before it returns a
 * version, so a reader never gets one that is not approved, has ended or, for public content, is internal.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-27
 */
@Component
@RequiredArgsConstructor
public class FactValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(FactValidator.class);

    private final FactRepository factRepository;
    private final FactVersionRepository factVersionRepository;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AgentValidator agentValidator;
    private final AppAccessValidator appAccessValidator;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Refuses an owner who is no active person with Otak access. An unknown user gets the answer of a non-member.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public void ensureOwnerIsActivePersonWithAccess(UUID organizationId, UUID ownerUserId) {
        Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId, ownerUserId);
        if (!agentValidator.isActivePersonMember(member.orElse(null))) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    FactExceptionLogConstant.FACT_OWNER_NOT_ACTIVE_PERSON, ownerUserId);
            throw new ValidationException(ExceptionDomainOtakError.VAL_FACT_OWNER_NOT_ACTIVE_PERSON);
        }
        appAccessValidator.ensureUsersHaveAppAccess(organizationId, App.OTAK, List.of(ownerUserId));
    }

    /**
     * Refuses an end date before today in UTC. Today itself is accepted.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public void ensureEndDateNotPast(LocalDate endDate) {
        LocalDate today = LocalDate.now(clock);
        if (endDate.isBefore(today)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    FactExceptionLogConstant.FACT_END_DATE_PAST, endDate, today);
            throw new ValidationException(ExceptionDomainOtakError.VAL_FACT_END_DATE_PAST);
        }
    }

    /**
     * Locks the fact until the transaction ends. Must be its first load there, or its counter could be stale.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public Fact ensureFactForUpdate(UUID organizationId, String key) {
        Optional<Fact> fact = factRepository.findByOrganizationIdAndKeyForUpdate(organizationId, key);
        if (fact.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, FactExceptionLogConstant.FACT_MISSING);
            throw new InternalServerErrorException(ExceptionInternalError.UNREACHABLE_CODE_PATH);
        }
        return fact.get();
    }

    /**
     * Refuses a second proposal while one waits for a decision. Reliable only while the caller holds the fact's lock.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public void ensureNoOpenProposal(UUID organizationId, UUID factId) {
        Optional<FactVersion> openProposal =
                factVersionRepository.findByFactIdAndOrganizationIdAndStatus(
                        factId, organizationId, FactStatus.PROPOSED);
        if (openProposal.isPresent()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, FactExceptionLogConstant.FACT_PROPOSAL_OPEN, factId);
            throw new ConflictException(ExceptionDomainOtakError.STA_FACT_PROPOSAL_OPEN);
        }
    }

    /**
     * Locks the fact of a version until the transaction ends, so decisions on one fact run in turn. Must be the first
     * load of the fact and the version there, or their state could be stale.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public Fact ensureFactOfVersionForUpdate(UUID organizationId, UUID versionId) {
        Optional<Fact> fact = factRepository.findByVersionIdAndOrganizationIdForUpdate(versionId, organizationId);
        if (fact.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    FactExceptionLogConstant.FACT_VERSION_NOT_FOUND, versionId);
            throw new NotFoundException(ExceptionDomainOtakError.NOT_FACT_VERSION_FOUND);
        }
        return fact.get();
    }

    /**
     * Loads a version of the organization. Its status is reliable only while the caller holds the fact's lock.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public FactVersion ensureVersionExists(UUID organizationId, UUID versionId) {
        Optional<FactVersion> version = factVersionRepository.findByIdAndOrganizationId(versionId, organizationId);
        if (version.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    FactExceptionLogConstant.FACT_VERSION_NOT_FOUND, versionId);
            throw new NotFoundException(ExceptionDomainOtakError.NOT_FACT_VERSION_FOUND);
        }
        return version.get();
    }

    /**
     * Refuses to approve a version that no longer waits for a decision: it is already approved, or retired for good.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public void ensureProposed(FactVersion version) {
        if (version.getStatus() != FactStatus.PROPOSED) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    FactExceptionLogConstant.FACT_VERSION_NOT_PROPOSED, version.getId(), version.getStatus());
            throw new ConflictException(ExceptionDomainOtakError.STA_FACT_VERSION_NOT_PROPOSED);
        }
    }

    /**
     * Refuses to retire a version twice, which would overwrite who retired it and when.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public void ensureNotRetired(FactVersion version) {
        if (version.getStatus() == FactStatus.RETIRED) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    FactExceptionLogConstant.FACT_VERSION_ALREADY_RETIRED, version.getId());
            throw new ConflictException(ExceptionDomainOtakError.STA_FACT_VERSION_RETIRED);
        }
    }

    /**
     * Loads the fact of a key to read it, without a lock. Another organization's fact is refused like an unknown key.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public Fact ensureFactExists(UUID organizationId, String key) {
        Optional<Fact> fact = factRepository.findByOrganizationIdAndKey(organizationId, key);
        if (fact.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, FactExceptionLogConstant.FACT_KEY_UNKNOWN);
            throw new NotFoundException(ExceptionDomainOtakError.NOT_FACT_FOUND);
        }
        return fact.get();
    }

    /**
     * Loads the approved version of a fact and refuses one that ended before today in UTC. Today itself is still valid.
     * A missing and an ended version get the same answer; only the log tells them apart.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public FactVersion ensureValidVersion(UUID organizationId, UUID factId) {
        Optional<FactVersion> approvedVersion =
                factVersionRepository.findByFactIdAndOrganizationIdAndStatus(
                        factId, organizationId, FactStatus.APPROVED);
        if (approvedVersion.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    FactExceptionLogConstant.FACT_NO_APPROVED_VERSION, factId);
            throw new NotFoundException(ExceptionDomainOtakError.NOT_FACT_VALID_VERSION_FOUND);
        }
        FactVersion version = approvedVersion.get();
        LocalDate today = LocalDate.now(clock);
        if (version.getEndDate().isBefore(today)) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    FactExceptionLogConstant.FACT_VERSION_ENDED, version.getId(), version.getEndDate(), today);
            throw new NotFoundException(ExceptionDomainOtakError.NOT_FACT_VALID_VERSION_FOUND);
        }
        return version;
    }

    /**
     * Refuses a version that is not public, with the answer of a fact without a valid version, so public content never
     * learns that an internal one exists.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public void ensurePublic(FactVersion version) {
        if (version.getVisibility() != FactVisibility.PUBLIC) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    FactExceptionLogConstant.FACT_VERSION_NOT_PUBLIC, version.getId());
            throw new NotFoundException(ExceptionDomainOtakError.NOT_FACT_VALID_VERSION_FOUND);
        }
    }
}
