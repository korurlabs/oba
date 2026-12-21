package com.korur.oba.shrine.organization.enums;

/**
 * What the e-mail address of a GUEST must meet in an organization that lists allowed e-mail domains.
 * Members, admins and owners always need a listed domain once the organization lists one; an organization
 * that lists none allows every address, whatever this policy says.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public enum OrganizationGuestEmailPolicy {

    // A guest may use an address on any domain.
    ANY_DOMAIN,

    // A guest needs an address on one of the allowed domains, as a member does.
    ALLOWED_DOMAINS,

    // The organization does not invite guests at all.
    NO_GUESTS
}
