package com.korur.oba.apps.mail.util;

// 2. Third-party
import org.jsoup.SerializationException;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.CDataNode;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.NodeIterator;
import org.jsoup.nodes.TextNode;
import org.jsoup.parser.Parser;

// 3. Java SDK
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailHtmlConstant;

/**
 * The last look at the HTML of a mail before it goes to the browser. It does not trust the filter before it: a trick
 * that nobody knows yet must end here as HTML that is not shown, and never as a script or a full memory.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class MailHtmlOutputUtil {

    private static final String OUTPUT_FULL = "The HTML is too long to write";

    private MailHtmlOutputUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Tells whether a document holds nothing but words and what {@link MailHtmlConstant} names.
     *
     * @param body             the document as it would be written
     * @param showRemoteImages whether the reader asked for the pictures on other servers
     * @return false for any other tag, attribute, address or kind of content
     */
    public static boolean isSafe(Element body, boolean showRemoteImages) {
        // Everything in it, whatever the filter did with it
        for (Iterator<Node> nodes = new NodeIterator<>(body, Node.class); nodes.hasNext(); ) {
            Node node = nodes.next();
            // The body itself is not written
            if (node != body && !isSafeNode(node, showRemoteImages)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tells whether a document takes more memory than a mail is worth. The parser repeats tags with all of their
     * attributes, and in memory the copies share them, so only a count shows what would be written.
     *
     * @param root the finished document
     * @return whether its words, tags and attributes together are too long
     */
    public static boolean isTooLong(Element root) {
        long length = 0;
        // Until the end of the document, or until it is too much
        for (Iterator<Node> nodes = new NodeIterator<>(root, Node.class); nodes.hasNext()
                && length <= MailHtmlConstant.DOCUMENT_MAX_LENGTH; ) {
            Node node = nodes.next();
            // Words are written once, a tag with everything it carries
            if (node instanceof TextNode words) {
                length += words.getWholeText().length();
            } else if (node instanceof Element element) {
                length += measure(element);
            }
        }
        return length > MailHtmlConstant.DOCUMENT_MAX_LENGTH;
    }

    /**
     * Measures a tag with its attributes.
     *
     * @param element the tag
     * @return the characters of its name and of the names and values of its attributes
     */
    public static long measure(Element element) {
        long length = element.normalName().length();
        // The names count too: a tag can have hundreds of attributes without a value
        for (Attribute attribute : element.attributes()) {
            length += attribute.getKey().length() + attribute.getValue().length();
        }
        return length;
    }

    /**
     * Writes a document, and stops when it is too long, so no HTML fills the memory.
     *
     * @param body the document
     * @return the HTML inside it, or empty when it did not fit
     */
    public static Optional<String> write(Element body) {
        LimitedOutput output = new LimitedOutput();
        try {
            // The words are escaped here
            body.html(output);
            return Optional.of(output.toString());
        } catch (SerializationException exception) {
            // rule-10-no-op -- reason: only a full output throws, and the caller reports HTML that is not shown.
            return Optional.empty();
        }
    }

    /**
     * Tells whether a tag may carry an attribute.
     *
     * @param tag              the name of the tag
     * @param attribute        the attribute with its value
     * @param showRemoteImages whether the reader asked for the pictures on other servers
     * @return whether it does nothing but what {@link MailHtmlConstant} names
     */
    public static boolean isSafeAttribute(String tag, Attribute attribute, boolean showRemoteImages) {
        // These only say how something looks
        if (MailHtmlConstant.ALLOWED_ATTRIBUTES.contains(attribute.getKey())) {
            return true;
        }
        // Only a picture loads something
        if (MailHtmlConstant.TAG_IMAGE.equals(tag)) {
            return MailHtmlConstant.IMAGE_ADDRESS.equals(attribute.getKey())
                    && isShownImage(attribute.getValue(), showRemoteImages);
        }
        // Only a link leads somewhere
        if (MailHtmlConstant.TAG_LINK.equals(tag)) {
            return attribute.getValue().equals(MailHtmlConstant.LINK_ATTRIBUTES.get(attribute.getKey()))
                    || (MailHtmlConstant.LINK_ADDRESS.equals(attribute.getKey())
                    && isLinkAddress(attribute.getValue()));
        }
        return false;
    }

    /**
     * Tells whether a picture may be shown.
     *
     * @param address          its address
     * @param showRemoteImages whether the reader asked for the pictures on other servers
     * @return whether it came with the mail, or is on another server and wanted
     */
    public static boolean isShownImage(String address, boolean showRemoteImages) {
        String source = address.trim().toLowerCase(Locale.ROOT);
        // A picture that came with the mail tells nobody anything
        for (String embedded : MailHtmlConstant.EMBEDDED_IMAGES) {
            if (source.startsWith(embedded)) {
                return true;
            }
        }
        // Everything else tells its owner who opened the mail, and when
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

    private static boolean isSafeNode(Node node, boolean showRemoteImages) {
        // Words are escaped when they are written; every other content, a CDATA section too, goes out as it is
        if (!(node instanceof Element element)) {
            return node instanceof TextNode && !(node instanceof CDataNode);
        }
        // Inside a drawing or a formula the same tag means something else
        if (!MailHtmlConstant.ALLOWED_TAGS.contains(element.tagName())
                || !Parser.NamespaceHtml.equals(element.tag().namespace())) {
            return false;
        }
        // One that is not named is enough
        for (Attribute attribute : element.attributes()) {
            if (!isSafeAttribute(element.tagName(), attribute, showRemoteImages)) {
                return false;
            }
        }
        return true;
    }

    // Collects what is written and refuses to grow beyond the limit.
    private static final class LimitedOutput implements Appendable {

        private final StringBuilder written = new StringBuilder();

        @Override
        public Appendable append(CharSequence characters) throws IOException {
            return append(characters, 0, characters.length());
        }

        @Override
        public Appendable append(CharSequence characters, int start, int end) throws IOException {
            // Before it is added, because adding it is what takes the memory
            if (written.length() + (end - start) > MailHtmlConstant.OUTPUT_MAX_LENGTH) {
                throw new IOException(OUTPUT_FULL);
            }
            written.append(characters, start, end);
            return this;
        }

        @Override
        public Appendable append(char character) throws IOException {
            return append(String.valueOf(character), 0, 1);
        }

        @Override
        public String toString() {
            return written.toString();
        }
    }
}
