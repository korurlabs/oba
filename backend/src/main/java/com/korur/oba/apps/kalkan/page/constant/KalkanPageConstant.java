package com.korur.oba.apps.kalkan.page.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Field names, error value keys and tree limits of the page domain.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class KalkanPageConstant {

    private KalkanPageConstant() {
    }

    // --- Error value keys ---
    public static final String FIELD_PAGE_ID = "pageId";
    public static final String FIELD_REVISION_ID = "revisionId";
    public static final String FIELD_DELETED_PAGE_ID = "deletedPageId";
    public static final String FIELD_PARENT_ID = "parentId";
    public static final String FIELD_SLUG = "slug";
    public static final String FIELD_PATH = "path";
    public static final String FIELD_LOCALE = "locale";
    public static final String FIELD_VERSION = "version";
    public static final String FIELD_REASON = "reason";
    public static final String FIELD_MAX_DEPTH = "maxDepth";
    public static final String FIELD_UPDATED_BY_ID = "updatedById";
    public static final String FIELD_UPDATED_BY_NAME = "updatedByName";
    public static final String FIELD_UPDATED_AT = "updatedAt";

    // --- Move refusal reasons ---
    public static final String REASON_OWN_SUBTREE = "OWN_SUBTREE";
    public static final String REASON_TOO_DEEP = "TOO_DEEP";
    public static final String REASON_PAGE_TO_TOP = "PAGE_TO_TOP";

    // --- Slugs and paths ---
    /**
     * A slug starts with a letter or digit and may hold dots, so control ids such as A.5.1 and
     * file-like names such as 05_KALKAN_DOCS stay as they are. The database checks the same pattern.
     */
    public static final String SLUG_PATTERN = "^[A-Za-z0-9][A-Za-z0-9._-]{0,99}$";

    /**
     * A path is one to ten slugs joined by a slash, without a leading or trailing slash, so the
     * depth limit holds for every path a push names.
     */
    public static final String PATH_PATTERN =
            "^[A-Za-z0-9][A-Za-z0-9._-]{0,99}(/[A-Za-z0-9][A-Za-z0-9._-]{0,99}){0,9}$";
    public static final String PATH_SEPARATOR = "/";

    /**
     * Root slugs the web app's own routes use, so a root page named like one could never be opened.
     * Compared without regard to case.
     */
    public static final Set<String> RESERVED_ROOT_SLUGS = Set.of("api", "onboarding", "invitations");

    /**
     * The most levels a tree may have, a root counting as level one.
     */
    public static final int MAX_DEPTH = 10;

    // --- Recent pages ---
    /**
     * The fewest and the most recently changed pages one request may ask for, so the list stays a
     * quick read and its query a bounded one.
     */
    public static final int RECENT_MIN_LIMIT = 1;
    public static final int RECENT_MAX_LIMIT = 100;
    public static final int RECENT_DEFAULT_LIMIT = 20;

    // --- Title search ---
    /**
     * The wildcard of a LIKE pattern, put around the escaped search text.
     */
    public static final String LIKE_WILDCARD = "%";

    /**
     * The characters LIKE reads as wildcards, and the escape character itself.
     */
    public static final String LIKE_SPECIAL_CHARACTERS_PATTERN = "([\\\\%_])";

    /**
     * Prefixes each matched special character with the escape character.
     */
    public static final String LIKE_ESCAPED_REPLACEMENT = "\\\\$1";

    /**
     * The most pages one title search returns, so its query stays bounded.
     */
    public static final int TITLE_SEARCH_MAX_AMOUNT = 50;

    /**
     * The longest search text a title search reads, equal to the length of the title column, since
     * a longer text can match no title.
     */
    public static final int TITLE_SEARCH_MAX_LENGTH = 200;

    // --- Mentions ---
    /**
     * The page route inside the Kalkan web app; the page id follows it.
     */
    public static final String MENTION_TARGET_PATH_PREFIX = "/pages/";

    /**
     * The most pages the mention picker shows for one search.
     */
    public static final int MENTION_SEARCH_MAX_AMOUNT = 20;

    /**
     * The roles that read every page of the organization without a grant on its root, so they may
     * read a mention of any page.
     */
    public static final Set<OrganizationMemberRole> MENTION_READER_ROLES_WITHOUT_GRANT =
            Set.of(OrganizationMemberRole.OWNER);

    /**
     * Stands between the bodies of a page's languages when they are read for mentions as one text,
     * so the end of one body and the start of the next never form a mention or a code fence together.
     */
    public static final String MENTION_BODY_SEPARATOR = "\n";

    /**
     * Opens and closes a fenced code block. A block left open hides every mention up to the end of
     * the text, so a body with an odd number of fences is closed with one more before the next
     * language's body follows.
     */
    public static final String MENTION_CODE_FENCE = "```";

    // --- Display ---
    public static final String NAME_SEPARATOR = " ";
}
