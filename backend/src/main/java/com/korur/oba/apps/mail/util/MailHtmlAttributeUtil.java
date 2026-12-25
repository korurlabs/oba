package com.korur.oba.apps.mail.util;

// 2. Third-party
import org.jsoup.nodes.Attribute;

// 3. Java SDK
import java.util.Locale;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailHtmlConstant;

/**
 * Decides what a tag of a mail may carry: how it looks, where a link leads and which picture is loaded.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class MailHtmlAttributeUtil {

    private MailHtmlAttributeUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Tells whether a tag may carry an attribute.
     *
     * @param tag              the name of the tag
     * @param attribute        the attribute with its value
     * @param showRemoteImages whether the reader asked for the pictures on other servers
     * @return whether it does nothing but what {@link MailHtmlConstant} names
     */
    public static boolean isAllowed(String tag, Attribute attribute, boolean showRemoteImages) {
        // As the address of a picture
        boolean isShown = isShownImage(attribute.getValue(), showRemoteImages);
        // As the address of a link
        boolean isLink = isLinkAddress(attribute.getValue());
        // Which of the two counts depends on the tag
        return isAllowedOnTag(tag, attribute, isShown, isLink);
    }

    /**
     * Tells whether a picture may be shown.
     *
     * @param address          its address
     * @param showRemoteImages whether the reader asked for the pictures on other servers
     * @return whether it came with the mail, or is on another server and wanted
     */
    public static boolean isShownImage(String address, boolean showRemoteImages) {
        // Capitals and spaces around it make no difference to a browser
        String source = address.trim().toLowerCase(Locale.ROOT);
        // Everything but a picture that came with the mail tells its owner who opened it, and when
        return mayLoad(source, showRemoteImages);
    }

    private static boolean mayLoad(String source, boolean showRemoteImages) {
        // Only these kinds can hold no script
        for (String embedded : MailHtmlConstant.EMBEDDED_IMAGES) {
            if (source.startsWith(embedded)) {
                return true;
            }
        }
        // Never without encryption, or everybody on the way sees it too
        return showRemoteImages && source.startsWith(MailHtmlConstant.IMAGE_PROTOCOL_SHOWN);
    }

    private static boolean isLinkAddress(String address) {
        String target = address.trim().toLowerCase(Locale.ROOT);
        // An address of any other kind can hold a script
        for (String protocol : MailHtmlConstant.LINK_PROTOCOLS) {
            if (target.startsWith(protocol + ":")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAllowedOnTag(String tag, Attribute attribute, boolean isShown, boolean isLink) {
        // These only say how something looks
        if (MailHtmlConstant.ALLOWED_ATTRIBUTES.contains(attribute.getKey())) {
            return true;
        }
        // Only a picture loads something
        if (MailHtmlConstant.TAG_IMAGE.equals(tag)) {
            return isShown && MailHtmlConstant.IMAGE_ADDRESS.equals(attribute.getKey());
        }
        // Only a link leads somewhere
        if (MailHtmlConstant.TAG_LINK.equals(tag)) {
            return attribute.getValue().equals(MailHtmlConstant.LINK_ATTRIBUTES.get(attribute.getKey()))
                    || (isLink && MailHtmlConstant.LINK_ADDRESS.equals(attribute.getKey()));
        }
        return false;
    }
}
