package com.korur.oba.apps.kalkan.page.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kalkan.page.constant.KalkanPageConstant;
import com.korur.oba.apps.kalkan.page.constant.helper.KalkanPageHelperLogConstant;
import com.korur.oba.apps.kalkan.page.entity.KalkanPageTranslation;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Joins the bodies of a page's languages into the one text its mentions are read from.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class KalkanPageHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KalkanPageHelper.class);

    private final LoggingService loggingService;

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
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, KalkanPageHelperLogConstant.BODIES_JOINING,
                translations.size());
        // Close the code blocks a language left open, so they hide no mention of the next language.
        List<String> closedBodies = buildBodiesWithClosedCodeBlocks(translations);
        // Put every language on its own lines, so two bodies never form a mention together.
        String joinedText = String.join(KalkanPageConstant.MENTION_BODY_SEPARATOR, closedBodies);
        // Record how much text the mentions are read from.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, KalkanPageHelperLogConstant.BODIES_JOINED,
                closedBodies.size(), joinedText.length());
        return joinedText;
    }

    // The body of each translation in the given order, with a code block that was left open closed at its end.
    private List<String> buildBodiesWithClosedCodeBlocks(List<KalkanPageTranslation> translations) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, KalkanPageHelperLogConstant.CLOSED_BODIES_BUILDING,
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
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, KalkanPageHelperLogConstant.CLOSED_BODIES_BUILT,
                closedBodies.size(), bodiesWithAddedFence);
        return closedBodies;
    }
}
