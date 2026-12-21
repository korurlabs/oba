package com.korur.oba.shrine.organization.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.constant.exception.OrganizationExceptionLogConstant;
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;

/**
 * Purpose:
 * Checks the rules of an organization's e-mail policy: the allowed domains and the guest policy.
 *
 * Bigger picture:
 * A policy change is refused here before anything is written, so a refused change leaves the stored domains,
 * the guest policy and the audit trail as they were.
 *
 * The e-mail policy rules have a validator of their own because they are one unit that the policy endpoint,
 * invitations and membership changes all apply. Keeping them apart from OrganizationValidator keeps that
 * validator about the organization record itself.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class OrganizationEmailPolicyValidator {

    // Tags every log line of this validator with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(OrganizationEmailPolicyValidator.class);

    // Records each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Ensures every allowed domain is listed once, so each listed domain becomes one stored row and the
     * unique key of the table is never the first to refuse it.
     *
     * @param organizationId the organization whose policy changes
     * @param allowedDomains the allowed domains as sent, already in lower case
     * @throws ValidationException ORG_VAL_007 if a domain is listed more than once
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public void ensureDomainsListedOnce(UUID organizationId, List<String> allowedDomains) {
        Set<String> seenDomains = new HashSet<>();
        // Look at every listed domain in the order it was sent.
        for (String domain : allowedDomains) {
            // Set.add answers false for a domain already seen, which is the refused case.
            if (!seenDomains.add(domain)) {
                loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                        OrganizationExceptionLogConstant.EMAIL_POLICY_DOMAIN_DUPLICATE, organizationId, domain);
                throw new ValidationException(ExceptionDomainOrganizationError.VAL_EMAIL_DOMAIN_DUPLICATE);
            }
        }
    }

    /**
     * Ensures a guest policy that restricts guests comes with at least one allowed domain, because an empty
     * list means the organization has no rule and every domain is allowed.
     *
     * @param organizationId the organization whose policy changes
     * @param guestPolicy    the guest policy as sent
     * @param allowedDomains the allowed domains as sent
     * @throws ValidationException ORG_VAL_008 if the policy restricts guests and no domain is listed
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public void ensureGuestRestrictionHasDomains(UUID organizationId, OrganizationGuestEmailPolicy guestPolicy,
            List<String> allowedDomains) {
        // Only ANY_DOMAIN works without a domain; every other policy compares a guest's domain with the list.
        if (guestPolicy != OrganizationGuestEmailPolicy.ANY_DOMAIN && allowedDomains.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR,
                    OrganizationExceptionLogConstant.EMAIL_POLICY_GUEST_POLICY_NEEDS_DOMAINS, organizationId,
                    guestPolicy);
            throw new ValidationException(ExceptionDomainOrganizationError.VAL_GUEST_POLICY_NEEDS_DOMAINS);
        }
    }
}
