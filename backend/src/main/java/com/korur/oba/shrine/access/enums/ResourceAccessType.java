package com.korur.oba.shrine.access.enums;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.access.constant.exception.AccessExceptionLogConstant;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * The kind of entity whose access is checked when an endpoint names it only by type and id, such as the
 * parent of an attachment.
 *
 * Each type belongs to one app and carries the organization role a write needs. A read needs the app's
 * {@link App#getMinimumRole()}, so a guest who may open the app can read what the type's own rules let the
 * guest see, unless the type names a higher read role, as evidence does to keep it from guests. A type
 * whose entities belong to different apps one by one names no app, and its type rules check each entity's
 * app. A new
 * constant does not compile until the switch of
 * {@link com.korur.oba.shrine.access.service.impl.ResourceAccessQueryServiceImpl} handles it, so no type is
 * reachable without access rules.
 */
public enum ResourceAccessType {

    // A Kazan ticket, reached through the organization of its board.
    TICKET(App.KAZAN, OrganizationMemberRole.MEMBER),

    // A chat message, reached through its channel. The daily updates and pull requests channels belong to
    // Kazan and every other channel to Chat, so the channel rule checks the app, and every app's minimum role
    // is GUEST.
    CHAT_MESSAGE(OrganizationMemberRole.GUEST, OrganizationMemberRole.MEMBER),

    // A Kalkan documentation page, reached through its root's level.
    KALKAN_PAGE(App.KALKAN, OrganizationMemberRole.MEMBER),

    // An Otak mail, reached through the outreach that sends it. Only an admin writes, as only an admin
    // creates or edits an outreach.
    MAIL(App.OTAK, OrganizationMemberRole.ADMIN),

    // An Otak relation; every member who may open Otak edits it, so every such member writes its files too.
    RELATION(App.OTAK, OrganizationMemberRole.MEMBER),

    // An Otak campaign content; every member who may open Otak edits it, so every such member writes its images too.
    CAMPAIGN_CONTENT(App.OTAK, OrganizationMemberRole.MEMBER),

    // A Kazan compliance evidence item. Every member who may open Kazan reads its files, a guest none, as for
    // the evidence list; only an admin writes, as only an admin creates or edits evidence.
    EVIDENCE(App.KAZAN, OrganizationMemberRole.MEMBER, OrganizationMemberRole.ADMIN);

    private final App app;

    // The lowest organization role that may read; the app's minimum role unless the type names a higher one.
    private final OrganizationMemberRole readRole;

    private final OrganizationMemberRole writeRole;

    /**
     * @param app       the app the entity belongs to
     * @param writeRole the lowest organization role that may write or delete
     * @throws IllegalArgumentException if the write role is below the app's minimum role, which would let a
     *                                  member write data of an app the member cannot open
     */
    ResourceAccessType(App app, OrganizationMemberRole writeRole) {
        this(app, app.getMinimumRole(), writeRole);
    }

    /**
     * Purpose:
     * Builds a type whose read needs a higher role than the app's minimum, such as
     * evidence, which guests of Kazan must not read.
     *
     * Bigger picture:
     * Both guards run when the enum loads, so a constant that would let a member reach
     * data of an app the member cannot open, or write what the member cannot read, stops
     * the application at startup instead of opening a hole.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param app       the app the entity belongs to
     * @param readRole  the lowest organization role that may read
     * @param writeRole the lowest organization role that may write or delete
     * @throws IllegalArgumentException if the read role is below the app's minimum role, or the write role
     *                                  below the read role, which would let a member reach data of an app the
     *                                  member cannot open, or write what the member cannot read
     */
    ResourceAccessType(App app, OrganizationMemberRole readRole, OrganizationMemberRole writeRole) {
        if (!readRole.isAtLeast(app.getMinimumRole())) {
            throw new IllegalArgumentException(
                    AccessExceptionLogConstant.RESOURCE_READ_ROLE_BELOW_APP_MINIMUM.formatted(readRole, app));
        }
        if (!writeRole.isAtLeast(readRole)) {
            throw new IllegalArgumentException(
                    AccessExceptionLogConstant.RESOURCE_WRITE_ROLE_BELOW_READ_ROLE.formatted(writeRole, readRole));
        }
        this.app = app;
        this.readRole = readRole;
        this.writeRole = writeRole;
    }

    /**
     * Purpose:
     * Builds a type whose entities belong to different apps one by one, such as a chat message, which
     * belongs to Kazan or Chat by its channel.
     *
     * Bigger picture:
     * The type names no app, so its type rules must check each entity's app; the role checks before them
     * ask only for the role. The write role guard still runs when the enum loads.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param readRole  the lowest organization role that may read
     * @param writeRole the lowest organization role that may write or delete
     * @throws IllegalArgumentException if the write role is below the read role
     */
    ResourceAccessType(OrganizationMemberRole readRole, OrganizationMemberRole writeRole) {
        if (!writeRole.isAtLeast(readRole)) {
            throw new IllegalArgumentException(
                    AccessExceptionLogConstant.RESOURCE_WRITE_ROLE_BELOW_READ_ROLE.formatted(writeRole, readRole));
        }
        this.app = null;
        this.readRole = readRole;
        this.writeRole = writeRole;
    }

    /**
     * Returns the app the entity belongs to.
     *
     * @return the app, or null when the entities belong to different apps and the type rules check it
     */
    public App getApp() {
        return app;
    }

    /**
     * Returns the lowest organization role the action needs on this type.
     *
     * @param action the action
     * @return the read role for {@link ResourceAccessAction#READ}, the write role otherwise
     */
    public OrganizationMemberRole minimumRole(ResourceAccessAction action) {
        return switch (action) {
            case READ -> readRole;
            case WRITE, DELETE -> writeRole;
        };
    }
}
