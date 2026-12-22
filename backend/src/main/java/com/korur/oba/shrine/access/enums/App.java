package com.korur.oba.shrine.access.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Locale;
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.access.constant.AccessConstant;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * An app of the Oba platform that an organization grants to its members.
 *
 * The constant names are the values of the PostgreSQL type shrine_app_grant_app_enum, and each name is
 * the upper-cased package segment of the app under com.korur.oba.apps, so a request handler maps to its
 * app by its package. An app package without a constant has no app, and the access check refuses it, so a
 * new app stays closed until it has a constant and grants.
 *
 * An app whose code lives in a shared package outside com.korur.oba.apps, as {@link #ARU} does in
 * com.korur.oba.shrine.document, is found by {@link #fromSharedPackage(String)}, so its handlers are closed
 * to a member without the app all the same.
 *
 * The minimum role keeps an app out of reach of a member below it even when a grant names the member,
 * for example {@link #KAYA} for a {@link OrganizationMemberRole#GUEST}.
 */
public enum App {

    // Workflow management app: boards, tickets, chat and daily updates.
    KAZAN(OrganizationMemberRole.GUEST),

    // Agents log and agent configuration of Claude Code sessions.
    KAYA(OrganizationMemberRole.MEMBER),

    // ISMS documentation pages; a guest can be given read access to a page.
    KALKAN(OrganizationMemberRole.GUEST),

    // Relations, their contacts and activities; no endpoint is open to a guest.
    OTAK(OrganizationMemberRole.MEMBER),

    // The documents app: documents, document folders and document templates; no endpoint is open to a guest.
    ARU(OrganizationMemberRole.MEMBER),

    // The chat app: channels, direct messages, spaces and voice channels; open to a guest, as Kazan is.
    CHAT(OrganizationMemberRole.GUEST);

    private final OrganizationMemberRole minimumRole;

    App(OrganizationMemberRole minimumRole) {
        this.minimumRole = minimumRole;
    }

    /**
     * Returns the lowest organization role that can open this app.
     *
     * @return the minimum role
     */
    public OrganizationMemberRole getMinimumRole() {
        return minimumRole;
    }

    /**
     * Finds the app of a package segment under com.korur.oba.apps, such as "kazan" for
     * com.korur.oba.apps.kazan.board.
     *
     * @param segment the package segment after com.korur.oba.apps, in any case
     * @return the app whose name is the upper-cased segment, or empty when the segment is null, blank or no app
     */
    public static Optional<App> fromAppPackage(String segment) {
        if (segment == null || segment.isBlank()) {
            return Optional.empty();
        }
        String name = segment.toUpperCase(Locale.ROOT);
        for (App app : values()) {
            if (app.name().equals(name)) {
                return Optional.of(app);
            }
        }
        return Optional.empty();
    }

    /**
     * Finds the app that a handler package outside com.korur.oba.apps belongs to, such as {@link #ARU} for
     * com.korur.oba.shrine.document.controller.document.
     *
     * @param handlerPackage the package name of a request handler
     * @return the app the shared package belongs to, or empty when the package is null or belongs to no app
     */
    public static Optional<App> fromSharedPackage(String handlerPackage) {
        if (handlerPackage == null) {
            return Optional.empty();
        }
        if (handlerPackage.equals(AccessConstant.ARU_PACKAGE)
                || handlerPackage.startsWith(AccessConstant.ARU_PACKAGE + ".")) {
            return Optional.of(ARU);
        }
        return Optional.empty();
    }
}
