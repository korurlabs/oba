package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.dd.plist.NSDictionary;
import com.dd.plist.NSObject;
import com.dd.plist.PropertyListFormatException;
import com.dd.plist.XMLPropertyListParser;
import lombok.RequiredArgsConstructor;
import org.w3c.dom.Document;
import org.w3c.dom.DocumentType;
import org.w3c.dom.Node;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

// 4. Internal
import com.korur.oba.connect.apple.constant.helper.AppleMdmPlistHelperLogConstant;
import com.korur.oba.connect.apple.constant.validator.AppleMdmRequestValidatorLogConstant;
import com.korur.oba.connect.apple.validator.AppleMdmRequestValidator;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Reads the property list a Mac sends to the MDM endpoints.
 *
 * Bigger picture:
 * The body comes from the network, so the XML parser is built here and locked down rather than taken
 * from the plist library: no external entity, no external DTD, no XInclude, and a document type is
 * accepted only as Apple writes it, a bare reference with no declarations of its own, so no entity can
 * be declared at all. Every Mac sends that standard document type line, which is why it is not refused
 * outright. A binary plist is refused because the MDM client sends XML and a second parser would be a
 * second attack surface, and the nesting cap bounds what the body limit leaves.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleMdmPlistHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleMdmPlistHelper.class);
    // Every binary property list starts with these bytes.
    private static final byte[] BINARY_PLIST_MAGIC = "bplist".getBytes(StandardCharsets.US_ASCII);
    // An MDM message is a flat dictionary with a few nested arrays; 32 levels leaves ample room and keeps a
    // crafted body from building a deep tree.
    private static final int MAX_NESTING_DEPTH = 32;
    private static final String FEATURE_EXTERNAL_GENERAL_ENTITIES = "http://xml.org/sax/features/external-general-entities";
    private static final String FEATURE_EXTERNAL_PARAMETER_ENTITIES =
            "http://xml.org/sax/features/external-parameter-entities";
    private static final String FEATURE_LOAD_EXTERNAL_DTD = "http://apache.org/xml/features/nonvalidating/load-external-dtd";

    private final AppleMdmRequestValidator appleMdmRequestValidator;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Reads a Mac's message body as a property list dictionary, or refuses it with 400.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param body the raw request body
     * @return the message dictionary
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException APL_API_017 when the body is
     *         binary, malformed, declares entities, nests too deep or is not a dictionary
     */
    public NSDictionary readMessage(byte[] body) {
        // Record what was asked, by size only: the body can carry secrets of the Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.MESSAGE_READING,
                body.length);
        // The MDM client sends XML, so a binary property list is refused before any parsing.
        appleMdmRequestValidator.ensureMessageReadable(isXmlMessage(body),
                AppleMdmRequestValidatorLogConstant.REASON_BINARY_PLIST);
        // Parse with the locked-down parser.
        Document document = parseDocument(body);
        appleMdmRequestValidator.ensureMessageReadable(document != null,
                AppleMdmRequestValidatorLogConstant.REASON_MALFORMED_XML);
        // A document type may only reference Apple's DTD; one that declares anything could declare entities.
        appleMdmRequestValidator.ensureMessageReadable(isDocumentTypeBare(document),
                AppleMdmRequestValidatorLogConstant.REASON_ENTITY_DECLARATIONS);
        // Keep a crafted body from building a deep tree.
        appleMdmRequestValidator.ensureMessageReadable(isNestingBounded(document),
                AppleMdmRequestValidatorLogConstant.REASON_TOO_DEEP);
        // Every MDM message is a dictionary at the top.
        NSDictionary message = convertToDictionary(document);
        appleMdmRequestValidator.ensureMessageReadable(message != null,
                AppleMdmRequestValidatorLogConstant.REASON_NOT_A_DICTIONARY);
        // Record the outcome by key count only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.MESSAGE_READ,
                message.count());
        return message;
    }

    /**
     * Purpose:
     * Tells whether the body is not a binary property list.
     *
     * @param body the raw request body
     * @return false when the body starts with the binary plist magic
     */
    private static boolean isXmlMessage(byte[] body) {
        if (body.length < BINARY_PLIST_MAGIC.length) {
            return true;
        }
        byte[] start = Arrays.copyOf(body, BINARY_PLIST_MAGIC.length);
        return !Arrays.equals(start, BINARY_PLIST_MAGIC);
    }

    /**
     * Purpose:
     * Parses the body with a parser that resolves nothing outside the document.
     *
     * Bigger picture:
     * Secure processing caps entity expansion, the external entity and DTD features are off and any
     * entity the parser still asks for resolves to an empty source, so nothing is fetched from a file or
     * the network. The error handler raises errors, so the parser prints nothing to the console.
     *
     * @param body the raw request body
     * @return the document, or null when the body is not well-formed XML
     */
    private Document parseDocument(byte[] body) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature(FEATURE_EXTERNAL_GENERAL_ENTITIES, false);
            factory.setFeature(FEATURE_EXTERNAL_PARAMETER_ENTITIES, false);
            factory.setFeature(FEATURE_LOAD_EXTERNAL_DTD, false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            factory.setNamespaceAware(false);
            factory.setValidating(false);
            factory.setIgnoringComments(true);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setEntityResolver((publicId, systemId) -> new InputSource(new StringReader("")));
            builder.setErrorHandler(new RaisingErrorHandler());
            return builder.parse(new ByteArrayInputStream(body));
        } catch (SAXException | IOException e) {
            // The parser's message can quote the body, so only the class is logged.
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.MESSAGE_UNPARSABLE,
                    e.getClass().getSimpleName());
            return null;
        } catch (ParserConfigurationException e) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.PARSER_UNAVAILABLE, e);
            throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
        }
    }

    /**
     * Purpose:
     * Tells whether the document has no document type, or one without declarations of its own.
     *
     * @param document the parsed document
     * @return false when the document type carries an internal subset
     */
    private static boolean isDocumentTypeBare(Document document) {
        DocumentType documentType = document.getDoctype();
        if (documentType == null) {
            return true;
        }
        String internalSubset = documentType.getInternalSubset();
        return internalSubset == null || internalSubset.isBlank();
    }

    /**
     * Purpose:
     * Tells whether no element of the document lies deeper than the cap.
     *
     * @param document the parsed document
     * @return false when an element is nested deeper than {@link #MAX_NESTING_DEPTH}
     */
    private static boolean isNestingBounded(Document document) {
        Deque<Node> pendingNodes = new ArrayDeque<>();
        Deque<Integer> pendingDepths = new ArrayDeque<>();
        pendingNodes.push(document.getDocumentElement());
        pendingDepths.push(1);
        while (!pendingNodes.isEmpty()) {
            Node node = pendingNodes.pop();
            int depth = pendingDepths.pop();
            if (depth > MAX_NESTING_DEPTH) {
                return false;
            }
            Node child = node.getFirstChild();
            while (child != null) {
                if (child.getNodeType() == Node.ELEMENT_NODE) {
                    pendingNodes.push(child);
                    pendingDepths.push(depth + 1);
                }
                child = child.getNextSibling();
            }
        }
        return true;
    }

    /**
     * Purpose:
     * Turns the document into the property list dictionary at its top.
     *
     * @param document the parsed document
     * @return the dictionary, or null when the document is not a property list dictionary
     */
    private NSDictionary convertToDictionary(Document document) {
        try {
            NSObject root = XMLPropertyListParser.parse(document);
            if (root instanceof NSDictionary dictionary) {
                return dictionary;
            }
            return null;
        } catch (PropertyListFormatException | IOException | RuntimeException e) {
            // The library's message can quote a value of the body, so only the class is logged.
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.MESSAGE_UNPARSABLE,
                    e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Purpose:
     * Raises every parser error, so a malformed body ends the parse instead of being printed and
     * skipped.
     */
    private static final class RaisingErrorHandler implements ErrorHandler {

        @Override
        public void warning(SAXParseException exception) {
            // rule-10-no-op -- reason: a warning does not stop the parse, and the well-formedness errors that
            // matter arrive through error and fatalError, which raise
        }

        @Override
        public void error(SAXParseException exception) throws SAXException {
            throw exception;
        }

        @Override
        public void fatalError(SAXParseException exception) throws SAXException {
            throw exception;
        }
    }
}
