package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePolicyRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks policy lookups, the version a write is based on, the review interval and the
 * controls a policy links to.
 *
 * Bigger picture:
 * Holds the business rules of the policy register, so the policy services ask one place.
 * A policy that exists is in force; one no longer in force is soft deleted, so no
 * write depends on a lifecycle state. Every refusal is logged with the values it
 * concerns and thrown with its Kazan code; the policy text is never logged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class CompliancePolicyValidator {

    // Prefix that tags every log line of this validator.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CompliancePolicyValidator.class);

    // Reads live policies scoped by organization.
    private final CompliancePolicyRepository policyRepository;

    // Reads the controls of the organization a policy links to.
    private final ComplianceControlRepository controlRepository;

    // Logs each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the organization has the live policy and returns it. A policy of another organization or a deleted one
     * is a missing one, so its existence does not leak.
     *
     * Bigger picture:
     * Used by every policy read and write that names one policy. The lookup is scoped by organization, which keeps one
     * tenant from reading or changing another tenant's register.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId organization of the request
     * @param policyId ID of the policy
     * @return the policy
     * @throws NotFoundException if the organization has no live policy with the ID
     */
    public CompliancePolicy ensurePolicyExists(UUID organizationId, UUID policyId) {
        Optional<CompliancePolicy> policy = policyRepository.findByIdAndOrganizationId(policyId, organizationId);
        // Another organization's policy reads as missing, so its existence does not leak.
        if (policy.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, CompliancePolicyExceptionLogConstant.POLICY_NOT_FOUND,
                    policyId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_POLICY_FOUND,
                    Map.of(CompliancePolicyConstant.FIELD_POLICY_ID, policyId));
        }
        return policy.get();
    }

    /**
     * Purpose:
     * Ensures a client write of a policy is based on the version stored now.
     *
     * Bigger picture:
     * Two admins can open the same policy and save one after the other. Every client write sends the version it read;
     * when the stored version differs, someone changed the policy or its controls since, and the write is refused with
     * 409 instead of overwriting that change unseen. The error values carry the stored version, so the client can tell
     * the user to reload.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId organization of the request, for the log
     * @param policy the loaded policy
     * @param version the version the client sent
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_COMPLIANCE_POLICY_VERSION_OUTDATED} if the
     *         version differs from the stored one
     */
    public void ensureVersion(UUID organizationId, CompliancePolicy policy, long version) {
        // A different number means someone saved the policy after this client read it, so we refuse with 409.
        if (version != policy.getVersion()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, CompliancePolicyExceptionLogConstant.VERSION_OUTDATED,
                    policy.getId(), organizationId, version, policy.getVersion());
            Map<String, Object> errorValues = new HashMap<>();
            errorValues.put(CompliancePolicyConstant.FIELD_POLICY_ID, policy.getId().toString());
            errorValues.put(CompliancePolicyConstant.FIELD_VERSION, policy.getVersion());
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_POLICY_VERSION_OUTDATED, errorValues);
        }
    }

    /**
     * Purpose:
     * Ensures the review interval lies between 1 and 36 months.
     *
     * Bigger picture:
     * The next review date is derived from the interval on every creation, review and edit of a policy. The
     * request DTOs bound it too, but the check here also covers writes that do not come from a bound request, so the
     * service never computes a date the column check would refuse.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param reviewIntervalMonths the interval in months
     * @throws ValidationException with
     *         {@link ExceptionDomainKazanError#VAL_COMPLIANCE_POLICY_REVIEW_INTERVAL_OUT_OF_RANGE} if it is out of range
     */
    public void ensureReviewIntervalInRange(int reviewIntervalMonths) {
        // An interval inside the bounds passes.
        if (reviewIntervalMonths >= CompliancePolicyConstant.MIN_REVIEW_INTERVAL_MONTHS
                && reviewIntervalMonths <= CompliancePolicyConstant.MAX_REVIEW_INTERVAL_MONTHS) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                CompliancePolicyExceptionLogConstant.REVIEW_INTERVAL_OUT_OF_RANGE, reviewIntervalMonths,
                CompliancePolicyConstant.MIN_REVIEW_INTERVAL_MONTHS, CompliancePolicyConstant.MAX_REVIEW_INTERVAL_MONTHS);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_POLICY_REVIEW_INTERVAL_OUT_OF_RANGE,
                Map.of(CompliancePolicyConstant.FIELD_REVIEW_INTERVAL, reviewIntervalMonths));
    }

    /**
     * Purpose:
     * Ensures every ID is a control of the organization and returns those controls by number. Duplicate IDs count
     * once.
     *
     * Bigger picture:
     * Used before the controls of a policy are set, so a link never points at a control of another organization; the
     * join table itself does not check the organization. The missing IDs travel in the error values, so the client can
     * mark the wrong ones.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param organizationId organization of the request
     * @param controlIds the control IDs
     * @return the controls, by number; empty for no IDs
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_COMPLIANCE_CONTROL_NOT_FOUND} if an ID is
     *         no control of the organization, naming the IDs
     */
    public List<ComplianceControl> ensureControlsExist(UUID organizationId, Collection<UUID> controlIds) {
        Set<UUID> wanted = new LinkedHashSet<>(controlIds);
        List<ComplianceControl> controls = new ArrayList<>();
        // No IDs means no links to check, so the query is skipped.
        if (wanted.isEmpty()) {
            return controls;
        }
        controls = controlRepository.findByOrganizationIdAndIdInOrderByNumberAsc(organizationId, wanted);
        // Every distinct ID was found, so all of them are controls of the organization.
        if (controls.size() == wanted.size()) {
            return controls;
        }

        // Goal: the refusal names exactly the IDs that are no control of the organization.
        for (ComplianceControl control : controls) {
            // What stays in the wanted set after the loop is unknown to the organization.
            wanted.remove(control.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                CompliancePolicyExceptionLogConstant.POLICY_CONTROLS_NOT_FOUND, wanted, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_CONTROL_NOT_FOUND,
                Map.of(CompliancePolicyConstant.FIELD_CONTROL_IDS, new ArrayList<>(wanted)));
    }
}
