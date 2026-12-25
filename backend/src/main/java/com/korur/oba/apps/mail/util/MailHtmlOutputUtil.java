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
        return isEveryNodeSafe(body, showRemoteImages);
    }

    /**
     * Tells whether a document takes more memory than a mail is worth. The parser repeats tags with all of their
     * attributes, and in memory the copies share them, so only a count shows what would be written.
     *
     * @param root the finished document
     * @return whether its words, tags and attributes together are too long
     */
    public static boolean isTooLong(Element root) {
        // Until the end of the document, or until it is too much
        long length = measureUpToLimit(root);
        // The limit itself still passes
        return length > MailHtmlConstant.DOCUMENT_MAX_LENGTH;
    }

    /**
     * Measures a tag with its attributes.
     *
     * @param element the tag
     * @return the characters of its name and of the names and values of its attributes
     */
    public static long measure(Element element) {
        // The names count too: a tag can have hundreds of attributes without a value
        long attributesLength = measureAttributes(element);
        // With the name of the tag itself
        return element.normalName().length() + attributesLength;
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

    private static boolean isEveryNodeSafe(Element body, boolean showRemoteImages) {
        // One that is not named is enough
        for (Iterator<Node> nodes = new NodeIterator<>(body, Node.class); nodes.hasNext(); ) {
            Node node = nodes.next();
            // Words are escaped when they are written; every other content, a CDATA section too, goes out as it is
            if (!(node instanceof Element) && (!(node instanceof TextNode) || node instanceof CDataNode)) {
                return false;
            }
            // The body itself is not written
            if (node instanceof Element element && element != body) {
                // Inside a drawing or a formula the same tag means something else
                if (!MailHtmlConstant.ALLOWED_TAGS.contains(element.tagName())
                        || !Parser.NamespaceHtml.equals(element.tag().namespace())) {
                    return false;
                }
                // Each attribute by itself
                for (Attribute attribute : element.attributes()) {
                    if (!MailHtmlAttributeUtil.isAllowed(element.tagName(), attribute, showRemoteImages)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static long measureUpToLimit(Element root) {
        long length = 0;
        // Going on after the limit would only take time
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
        return length;
    }

    private static long measureAttributes(Element element) {
        long length = 0;
        // In the order they were written
        for (Attribute attribute : element.attributes()) {
            length += attribute.getKey().length() + attribute.getValue().length();
        }
        return length;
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
                throw new IOException(MailHtmlConstant.OUTPUT_FULL);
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
