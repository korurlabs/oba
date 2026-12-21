package com.korur.oba.shrine.organization.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.organization.constant.exception.OrganizationExceptionLogConstant;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationEmailDomain;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationGuestEmailPolicy;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.exception.ExceptionDomainOrganizationError;

/**
 * Purpose:
 * Checks the rules of an organization's e-mail policy: the allowed domains and the guest policy.
 *
 * Bigger picture:
 * A policy change is refused here before anything is written, so a refused change leaves the stored domains,
 * the guest policy and the audit trail as they were.
 *
 * The same rules then admit or refuse an address whenever a person would gain a role (invitation, acceptance,
 * role raise, restore). An organization without allowed domains accepts every address. With domains, a MEMBER
 * or higher needs an address on one of them (exact match, no subdomains); a GUEST follows the guest policy.
 * Taking a role away is never checked, so an admin can always reduce an outsider's access. Logs carry the
 * domain, never the address.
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

    // Loads the organization, which holds the guest policy and its allowed domains.
    private final OrganizationValidator organizationValidator;
    // Records each check and each refusal before it is thrown.
    private final LoggingService loggingService;

    /**
     * Ensures the organization's e-mail policy admits the address for the role.
     *
     * @param organizationId the organization ID
     * @param email          the address of the person who would hold the role
     * @param role           the role the person would hold
     * @throws ValidationException ORG_VAL_004 for a MEMBER or higher outside the allowed domains, ORG_VAL_005 for
     *                             a GUEST outside them under ALLOWED_DOMAINS, ORG_VAL_006 for a GUEST under NO_GUESTS
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public void ensureEmailAllowedForRole(UUID organizationId, String email, OrganizationMemberRole role) {
        // Take the domain of the address, the only part of it that is logged.
        String emailDomain = selectEmailDomain(email);
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, OrganizationExceptionLogConstant.EMAIL_POLICY_CHECKING,
                emailDomain, role, organizationId);
        // Read the guest policy and the allowed domains in force now.
        Organization organization = organizationValidator.ensureOrganizationExists(organizationId);
        Set<String> allowedDomains = findAllowedDomains(organization);
        // Find the rule that refuses the address, if any, and refuse it.
        ExceptionDomainOrganizationError refusal = findRefusal(allowedDomains,
                organization.getGuestEmailPolicy(), emailDomain, role);
        if (refusal != null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, OrganizationExceptionLogConstant.EMAIL_POLICY_REFUSED,
                    organizationId, emailDomain, role, organization.getGuestEmailPolicy());
            throw new ValidationException(refusal);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.VALIDATOR, OrganizationExceptionLogConstant.EMAIL_POLICY_PASSED,
                emailDomain, role, organizationId);
    }

    /**
     * Ensures a role change that raises the member is admitted by the e-mail policy. A change to the same or a
     * lower role takes access away and always passes.
     *
     * @param organizationId the organization ID
     * @param member         the membership whose role changes, still holding its current role
     * @param newRole        the role the member would hold
     * @throws ValidationException as {@link #ensureEmailAllowedForRole} for a raise the policy refuses
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    public void ensureRoleRaiseAllowed(UUID organizationId, OrganizationMember member, OrganizationMemberRole newRole) {
        // Only a raise grants access, so only a raise reads the policy and the member's address.
        if (!member.getRole().isAtLeast(newRole)) {
            ensureEmailAllowedForRole(organizationId, member.getUser().getEmail(), newRole);
        }
    }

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

    private String selectEmailDomain(String email) {
        // The domain follows the last @, so a quoted local part holding an @ cannot pass as another domain.
        int lastAt = email.lastIndexOf('@');
        if (lastAt < 0) {
            return "";
        }
        return email.substring(lastAt + 1).toLowerCase(Locale.ROOT);
    }

    private Set<String> findAllowedDomains(Organization organization) {
        Set<String> allowedDomains = new HashSet<>();
        // The domain list is lazy, so every caller runs this check inside its transaction.
        for (OrganizationEmailDomain domain : organization.getEmailDomains()) {
            allowedDomains.add(domain.getDomain());
        }
        return allowedDomains;
    }

    private ExceptionDomainOrganizationError findRefusal(Set<String> allowedDomains,
            OrganizationGuestEmailPolicy guestPolicy, String emailDomain, OrganizationMemberRole role) {
        // Without domains the organization has no rule.
        if (allowedDomains.isEmpty()) {
            return null;
        }
        boolean onAllowedDomain = allowedDomains.contains(emailDomain);
        if (role != OrganizationMemberRole.GUEST) {
            if (onAllowedDomain) {
                return null;
            }
            return ExceptionDomainOrganizationError.VAL_MEMBER_EMAIL_DOMAIN_NOT_ALLOWED;
        }
        switch (guestPolicy) {
            case NO_GUESTS:
                return ExceptionDomainOrganizationError.VAL_GUESTS_NOT_ACCEPTED;
            case ALLOWED_DOMAINS:
                if (onAllowedDomain) {
                    return null;
                }
                return ExceptionDomainOrganizationError.VAL_GUEST_EMAIL_DOMAIN_NOT_ALLOWED;
            default:
                return null;
        }
    }
}
