package com.korur.oba.apps.kalkan.page.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.page.constant.KalkanPageConstant;
import com.korur.oba.apps.kalkan.page.constant.service.KalkanPageServiceLogConstant;
import com.korur.oba.apps.kalkan.page.dto.projection.KalkanPageTitleProjection;
import com.korur.oba.apps.kalkan.page.entity.KalkanPage;
import com.korur.oba.apps.kalkan.page.entity.KalkanPageTranslation;
import com.korur.oba.apps.kalkan.page.enums.KalkanLocale;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Sets the relations {@link KalkanPageMapper} leaves out: the organization, parent and root of a
 * page, the page of a translation, and the acting user; resolves the names and paths the
 * responses show; and joins the bodies of a page's languages into the one text its mentions are
 * read from.
 */
@Component
@RequiredArgsConstructor
public class KalkanPageMapperHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KalkanPageMapperHelper.class);

    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    // -------------Relations-----------//

    /**
     * Builds a new page under a parent, or a new root page when the parent is null. A child
     * carries its parent's root, so access to it is one lookup.
     *
     * @param organizationId the organization of the request
     * @param parent         the live parent; null for a root page
     * @param slug           the slug
     * @param position       the order among the siblings
     * @param compliance     the compliance mark
     * @param userId         the creating user
     * @return the unsaved page
     */
    public KalkanPage newPage(UUID organizationId, KalkanPage parent, String slug, int position, boolean compliance,
                              UUID userId) {
        return KalkanPage.builder()
                .organizationId(organizationId)
                .parent(parent)
                .rootId(parent == null ? null : parent.getAccessRootId())
                .slug(slug)
                .position(position)
                .compliance(compliance)
                .createdById(userId)
                .updatedById(userId)
                .build();
    }

    /**
     * Sets the page and the creating user of a new translation.
     *
     * @param translation the translation from {@link KalkanPageMapper#toTranslationEntity}
     * @param page        its page
     * @param userId      the creating user
     */
    public void setCreateRelations(KalkanPageTranslation translation, KalkanPage page, UUID userId) {
        translation.setPage(page);
        translation.setCreatedById(userId);
        translation.setUpdatedById(userId);
    }

    /**
     * Moves a page under a new parent and its root.
     *
     * @param page   the page
     * @param parent the new live parent
     */
    public void setParent(KalkanPage page, KalkanPage parent) {
        page.setParent(parent);
        page.setRootId(parent.getAccessRootId());
    }

    // -------------Display-----------//

    /**
     * The path of slugs from the root to the page. The ancestors are loaded with the page, so this
     * runs no query.
     *
     * @param page a live page
     * @return the slugs joined by a slash
     */
    public String pathOf(KalkanPage page) {
        List<String> slugs = new ArrayList<>();
        for (KalkanPage current = page; current != null; current = current.getParent()) {
            slugs.add(current.getSlug());
        }
        Collections.reverse(slugs);
        return String.join(KalkanPageConstant.PATH_SEPARATOR, slugs);
    }

    /**
     * The number of levels from the root to the page, a root counting as one.
     *
     * @param page a live page
     * @return the page's depth
     */
    public int depthOf(KalkanPage page) {
        int depth = 0;
        for (KalkanPage current = page; current != null; current = current.getParent()) {
            depth++;
        }
        return depth;
    }

    /**
     * The display names of users in one query: the full name, else the email, as the other apps
     * show members.
     *
     * @param userIds the users
     * @return the name per user found
     */
    public Map<UUID, String> displayNames(Collection<UUID> userIds) {
        Map<UUID, String> names = new HashMap<>();
        if (userIds.isEmpty()) {
            return names;
        }
        for (User user : userQueryService.getUserEntitiesByIds(userIds.stream().distinct().toList())) {
            names.put(user.getId(), displayNameOf(user));
        }
        return names;
    }

    /**
     * Groups title rows by page, each page's titles in locale order.
     *
     * @param rows the title rows of one or more pages
     * @return the titles per page that has at least one
     */
    public Map<UUID, Map<KalkanLocale, String>> titlesByPage(Collection<KalkanPageTitleProjection> rows) {
        Map<UUID, Map<KalkanLocale, String>> titles = new HashMap<>();
        for (KalkanPageTitleProjection row : rows) {
            titles.computeIfAbsent(row.getPageId(), id -> new EnumMap<>(KalkanLocale.class))
                    .put(row.getLocale(), row.getTitle());
        }
        return titles;
    }

    /**
     * The one title a list shows for a page: the one in the requested locale, else the first in
     * locale order, so a page written in one language only still shows a title.
     *
     * @param titles the page's titles in locale order; null when it has none
     * @param locale the requested locale; null to take the first title
     * @return the title; null when the page has no title
     */
    public String titleIn(Map<KalkanLocale, String> titles, KalkanLocale locale) {
        if (titles == null || titles.isEmpty()) {
            return null;
        }
        if (locale != null && titles.containsKey(locale)) {
            return titles.get(locale);
        }
        return titles.values().iterator().next();
    }

    // -------------Mentions-----------//

    /**
     * Purpose:
     * Joins the bodies of a page's languages into one text, so the mentions of all languages are
     * read together.
     *
     * Bigger picture:
     * A code block left open in one language is closed first, because it would otherwise hide the
     * mentions of the languages after it. The text serves only to read mentions: it is never stored,
     * shown or logged.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param translations the page's translations in locale order
     * @return the bodies in the given order, each on its own lines; empty when there is no translation
     */
    public String joinBodies(List<KalkanPageTranslation> translations) {
        // Record how many languages are read; the text itself stays out of the logs.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, KalkanPageServiceLogConstant.BODIES_JOINING,
                translations.size());
        // Close the code blocks a language left open, so they hide no mention of the next language.
        List<String> closedBodies = buildBodiesWithClosedCodeBlocks(translations);
        // Put every language on its own lines, so two bodies never form a mention together.
        String joinedText = String.join(KalkanPageConstant.MENTION_BODY_SEPARATOR, closedBodies);
        // Record how much text the mentions are read from.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, KalkanPageServiceLogConstant.BODIES_JOINED,
                closedBodies.size(), joinedText.length());
        return joinedText;
    }

    // The body of each translation in the given order, with a code block that was left open closed at its end.
    private List<String> buildBodiesWithClosedCodeBlocks(List<KalkanPageTranslation> translations) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, KalkanPageServiceLogConstant.CLOSED_BODIES_BUILDING,
                translations.size());
        List<String> closedBodies = new ArrayList<>();
        int bodiesWithAddedFence = 0;
        // Look at the body of every language, in the given order.
        for (KalkanPageTranslation translation : translations) {
            String body = translation.getBody();
            // A translation without a body mentions nobody, so it reads as an empty text.
            if (body == null) {
                body = "";
            }
            // Each fence opens a code block or closes the open one, so the last fence tells whether one stays open.
            boolean codeBlockIsOpen = false;
            int fencePosition = body.indexOf(KalkanPageConstant.MENTION_CODE_FENCE);
            // Go from fence to fence; the search continues after a fence, so no backtick counts for two.
            while (fencePosition >= 0) {
                codeBlockIsOpen = !codeBlockIsOpen;
                fencePosition = body.indexOf(KalkanPageConstant.MENTION_CODE_FENCE,
                        fencePosition + KalkanPageConstant.MENTION_CODE_FENCE.length());
            }
            // Close a block that is still open on a new line, so it ends with the body of its own language.
            if (codeBlockIsOpen) {
                body = body + KalkanPageConstant.MENTION_BODY_SEPARATOR + KalkanPageConstant.MENTION_CODE_FENCE;
                bodiesWithAddedFence++;
            }
            closedBodies.add(body);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, KalkanPageServiceLogConstant.CLOSED_BODIES_BUILT,
                closedBodies.size(), bodiesWithAddedFence);
        return closedBodies;
    }

    private static String displayNameOf(User user) {
        UserProfile profile = user.getProfile();
        String firstName = profile == null || profile.getFirstName() == null ? "" : profile.getFirstName().trim();
        String lastName = profile == null || profile.getLastName() == null ? "" : profile.getLastName().trim();
        String name = (firstName + KalkanPageConstant.NAME_SEPARATOR + lastName).trim();
        return name.isEmpty() ? user.getEmail() : name;
    }
}
