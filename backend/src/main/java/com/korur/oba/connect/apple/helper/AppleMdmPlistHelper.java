package com.korur.oba.connect.apple.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSData;
import com.dd.plist.NSDictionary;
import com.dd.plist.NSNumber;
import com.dd.plist.NSObject;
import com.dd.plist.NSString;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Deque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.HexFormat;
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
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.dto.DeviceCommandDelivery;
import com.korur.oba.shrine.device.dto.DeviceConnectMessage;
import com.korur.oba.shrine.device.dto.DeviceInformationReport;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppReport;
import com.korur.oba.shrine.device.dto.DeviceSecurityReport;
import com.korur.oba.shrine.device.dto.DeviceErrorChainEntry;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;
import com.korur.oba.shrine.device.enums.DeviceConnectStatus;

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
 * @updated 2026-12-22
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

    // The longest value each column that stores a check-in value holds; a longer value is refused, never cut.
    private static final int MAX_TOPIC_LENGTH = 255;
    private static final int MAX_IDENTIFIER_LENGTH = 64;
    private static final int MAX_MODEL_LENGTH = 100;
    private static final int MAX_VERSION_LENGTH = 32;
    private static final int MAX_NAME_LENGTH = 255;
    // declaration/{class}/ in front of an identifier as long as its column.
    private static final int MAX_ENDPOINT_LENGTH = 512;
    // A status report can be no larger than the body that carries it.
    private static final int MAX_STATUS_REPORT_BYTES = 1024 * 1024;
    // The push token column holds 255 hex characters; an APNs token is 32 bytes today.
    private static final int MAX_PUSH_TOKEN_BYTES = 127;
    private static final String KEY_MESSAGE_TYPE = "MessageType";
    private static final String KEY_TOPIC = "Topic";
    private static final String KEY_SERIAL_NUMBER = "SerialNumber";
    private static final String KEY_UDID = "UDID";
    private static final String KEY_MODEL = "Model";
    private static final String KEY_OS_VERSION = "OSVersion";
    private static final String KEY_BUILD_VERSION = "BuildVersion";
    private static final String KEY_DEVICE_NAME = "DeviceName";
    private static final String KEY_TOKEN = "Token";
    private static final String KEY_PUSH_MAGIC = "PushMagic";
    private static final String KEY_AWAITING_CONFIGURATION = "AwaitingConfiguration";
    private static final String KEY_USER_ID = "UserID";
    private static final String KEY_USER_SHORT_NAME = "UserShortName";
    private static final String KEY_ENDPOINT = "Endpoint";
    private static final String KEY_DATA = "Data";
    private static final String KEY_STATUS = "Status";
    private static final String KEY_COMMAND_UUID = "CommandUUID";
    private static final String KEY_ERROR_CHAIN = "ErrorChain";
    private static final String KEY_COMMAND = "Command";
    private static final String KEY_PIN = "PIN";
    // The dictionaries an inventory answer carries, and the recovery key that travels apart from the state.
    private static final String KEY_QUERY_RESPONSES = "QueryResponses";
    private static final String KEY_SECURITY_INFO = "SecurityInfo";
    private static final String KEY_RECOVERY_KEY_CMS = "FDE_PersonalRecoveryKeyCMS";
    private static final String KEY_ROTATE_RESULT = "RotateResult";
    private static final String KEY_ENCRYPTED_NEW_RECOVERY_KEY = "EncryptedNewRecoveryKey";
    private static final String KEY_ERROR_DOMAIN = "ErrorDomain";
    private static final String KEY_ERROR_CODE = "ErrorCode";
    // The list an InstalledApplicationList answer carries, and the fields of each app the inventory keeps.
    private static final String KEY_INSTALLED_APPLICATION_LIST = "InstalledApplicationList";
    private static final String KEY_APP_IDENTIFIER = "Identifier";
    private static final String KEY_APP_NAME = "Name";
    private static final String KEY_APP_SHORT_VERSION = "ShortVersion";
    private static final String KEY_APP_VERSION = "Version";
    // The keys of a ProfileList answer that the inventory reads.
    private static final String KEY_PROFILE_LIST = "ProfileList";
    private static final String KEY_PAYLOAD_IDENTIFIER = "PayloadIdentifier";
    // A real ErrorChain is a few entries of under 1 KiB each; 64 KiB keeps a crafted one out of the
    // unencrypted column.
    private static final int MAX_ERROR_CHAIN_LENGTH = 64 * 1024;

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
     * Reads a Mac's check-in body as the message the device domain handles, or refuses it with 400.
     *
     * Bigger picture:
     * Only the message types Ulak acts on are read; another type, a missing required key, a value of
     * the wrong type or one longer than its column is refused before the device domain runs, so a
     * message never fails half way through a transition.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @param body the raw request body
     * @return the check-in message
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException APL_API_017 when the body
     *         is unreadable or not a check-in message Ulak handles
     */
    public DeviceCheckInMessage readCheckIn(byte[] body) {
        // Record what was asked, by size only: the body can carry secrets of the Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.CHECK_IN_READING,
                body.length);
        NSDictionary message = readMessage(body);
        // The type decides which keys must be present.
        DeviceCheckInMessageType messageType = findMessageType(readString(message, KEY_MESSAGE_TYPE, MAX_NAME_LENGTH));
        appleMdmRequestValidator.ensureMessageReadable(messageType != null,
                AppleMdmRequestValidatorLogConstant.REASON_UNSUPPORTED_TYPE);
        String topic = readString(message, KEY_TOPIC, MAX_TOPIC_LENGTH);
        String serialNumber = readString(message, KEY_SERIAL_NUMBER, MAX_IDENTIFIER_LENGTH);
        String udid = readString(message, KEY_UDID, MAX_IDENTIFIER_LENGTH);
        String pushToken = readHexData(message, KEY_TOKEN, MAX_PUSH_TOKEN_BYTES);
        String pushMagic = readString(message, KEY_PUSH_MAGIC, MAX_IDENTIFIER_LENGTH);
        String endpoint = readString(message, KEY_ENDPOINT, MAX_ENDPOINT_LENGTH);
        String statusReport = readText(message, KEY_DATA, MAX_STATUS_REPORT_BYTES);
        // Each type needs its own keys; a message without them is refused before the device domain runs.
        appleMdmRequestValidator.ensureCheckInComplete(messageType, topic, serialNumber, udid, pushToken, pushMagic);
        // A declarative management endpoint Ulak does not answer is refused the same way.
        appleMdmRequestValidator.ensureDeclarativeEndpointSupported(messageType, endpoint, statusReport);
        // A user ID or short name marks a message of a user channel.
        boolean userChannel = message.containsKey(KEY_USER_ID) || message.containsKey(KEY_USER_SHORT_NAME);
        DeviceCheckInMessage checkIn = new DeviceCheckInMessage(messageType, topic, serialNumber, udid,
                readString(message, KEY_MODEL, MAX_MODEL_LENGTH),
                readString(message, KEY_OS_VERSION, MAX_VERSION_LENGTH),
                readString(message, KEY_BUILD_VERSION, MAX_VERSION_LENGTH),
                readString(message, KEY_DEVICE_NAME, MAX_NAME_LENGTH), pushToken, pushMagic,
                readBoolean(message, KEY_AWAITING_CONFIGURATION), userChannel, endpoint, statusReport);
        // Record the outcome by type only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.CHECK_IN_READ,
                messageType);
        return checkIn;
    }

    /**
     * Purpose:
     * Reads a Mac's connect body as the message the device domain handles, or refuses it with 400.
     *
     * Bigger picture:
     * Only the statuses Ulak acts on are read. A CommandUUID that is missing or no UUID is passed on as
     * null, so the device domain refuses the report as one on an unknown command. The whole body is kept
     * as the result of an Acknowledged, which the device domain stores only encrypted; its size is bounded
     * by the connect body limit.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param body the raw request body
     * @return the connect message
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException APL_API_017 when the body
     *         is unreadable, has a status Ulak does not handle, or an ErrorChain that is no array or too long
     */
    public DeviceConnectMessage readConnect(byte[] body) {
        // Record what was asked, by size only: a result can carry secrets of the Mac.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.CONNECT_READING,
                body.length);
        NSDictionary message = readMessage(body);
        // The status decides what the message carries.
        DeviceConnectStatus status = findConnectStatus(readString(message, KEY_STATUS, MAX_NAME_LENGTH));
        appleMdmRequestValidator.ensureMessageReadable(status != null,
                AppleMdmRequestValidatorLogConstant.REASON_UNSUPPORTED_TYPE);
        UUID commandUuid = parseCommandUuid(readString(message, KEY_COMMAND_UUID, MAX_IDENTIFIER_LENGTH));
        String errorChain = readErrorChain(message);
        // Only an Acknowledged carries a result to keep.
        String resultPlist = selectResult(status, body);
        // Record the outcome by status and CommandUUID only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.CONNECT_READ, status,
                commandUuid);
        return new DeviceConnectMessage(status, commandUuid, resultPlist, errorChain);
    }

    /**
     * Purpose:
     * Writes the command a Mac receives: its CommandUUID and its Command dictionary, as an XML property
     * list.
     *
     * Bigger picture:
     * The Command dictionary was stored at queueing, before its CommandUUID existed, so the two are put
     * together here, with the PIN of a lock or erase, which is stored apart from the payload. It is read
     * with the same locked-down parser as a Mac's body. A stored payload that is not a dictionary gives
     * no body, so the caller can end that command; it is never quoted in the log.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     * @param delivery the command to hand out
     * @return the response body, or empty when the stored Command dictionary cannot be read
     */
    public Optional<byte[]> writeCommand(DeviceCommandDelivery delivery) {
        // Record what is written, by ids only: the Command dictionary can carry a secret.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.COMMAND_WRITING,
                delivery.commandUuid(), delivery.requestType());
        // Read the stored Command dictionary with the same locked-down parser.
        Document document = parseDocument(delivery.commandPlist().getBytes(StandardCharsets.UTF_8));
        NSDictionary command = convertToDictionary(document);
        if (command == null) {
            return Optional.empty();
        }
        // A lock or erase PIN is stored apart from the payload and joins the command only here.
        addCommandPin(command, delivery.pin());
        // The Mac answers with the CommandUUID, so it travels beside the Command dictionary.
        NSDictionary root = new NSDictionary();
        root.put(KEY_COMMAND_UUID, delivery.commandUuid().toString());
        root.put(KEY_COMMAND, command);
        byte[] responseBody = root.toXMLPropertyList().getBytes(StandardCharsets.UTF_8);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.COMMAND_WRITTEN,
                delivery.commandUuid(), responseBody.length);
        return Optional.of(responseBody);
    }

    /**
     * Purpose:
     * Reads the QueryResponses of an acknowledged DeviceInformation answer as the report the inventory
     * stores.
     *
     * Bigger picture:
     * The answer was already read whole when the Mac sent it, so it is not refused here. The Mac controls
     * every value, so one it left out or sent as another type is passed on as null, and the inventory
     * keeps the stored value rather than failing the acknowledgement that carried it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param resultPlist the acknowledged connect message as XML
     * @return the reported details; every value null when the answer has no QueryResponses
     */
    public DeviceInformationReport readDeviceInformation(String resultPlist) {
        // Record what was asked, by size only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ANSWER_READING,
                KEY_QUERY_RESPONSES, resultPlist.length());
        NSDictionary responses = readAnswerDictionary(resultPlist, KEY_QUERY_RESPONSES);
        DeviceInformationReport report = new DeviceInformationReport(
                findText(responses, KEY_SERIAL_NUMBER), findText(responses, KEY_UDID),
                findText(responses, KEY_MODEL), findText(responses, KEY_OS_VERSION),
                findText(responses, KEY_BUILD_VERSION), findText(responses, KEY_DEVICE_NAME));
        // Record the outcome by key count only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ANSWER_READ,
                KEY_QUERY_RESPONSES, responses.count());
        return report;
    }

    /**
     * Purpose:
     * Reads the SecurityInfo dictionary of an acknowledged SecurityInfo answer as the report the inventory
     * stores.
     *
     * Bigger picture:
     * Every flag, number and text is passed on by its path, a nested one parent first and joined by a
     * dot, such as FirewallSettings.FirewallEnabled; arrays and data are left out. The escrowed recovery
     * key travels apart as base64, so the inventory's allowlist never sees it. The answer was already
     * read whole when the Mac sent it, so it is not refused here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param resultPlist the acknowledged connect message as XML
     * @return the reported state; no fields when the answer has no SecurityInfo
     */
    public DeviceSecurityReport readSecurityInfo(String resultPlist) {
        // Record what was asked, by size only: the answer carries the recovery key.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ANSWER_READING,
                KEY_SECURITY_INFO, resultPlist.length());
        NSDictionary securityInfo = readAnswerDictionary(resultPlist, KEY_SECURITY_INFO);
        Map<String, Object> fields = new HashMap<>();
        collectScalarFields(securityInfo, "", fields);
        String recoveryKeyCms = null;
        if (securityInfo.objectForKey(KEY_RECOVERY_KEY_CMS) instanceof NSData recoveryKey) {
            recoveryKeyCms = Base64.getEncoder().encodeToString(recoveryKey.bytes());
        }
        // Record the outcome by field count only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ANSWER_READ,
                KEY_SECURITY_INFO, fields.size());
        return new DeviceSecurityReport(fields, recoveryKeyCms);
    }

    /**
     * Purpose:
     * Reads the new recovery key of an acknowledged RotateFileVaultKey answer, as the escrow stores it.
     *
     * Bigger picture:
     * The Mac encrypts the new key to the escrow certificate the command named, so it arrives as CMS
     * and travels on as base64, never opened here and never logged. The answer was already read whole
     * when the Mac sent it, so it is not refused here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param resultPlist the acknowledged connect message as XML
     * @return the EncryptedNewRecoveryKey of the RotateResult as base64 CMS; empty when the answer has none
     */
    public Optional<String> readRotatedRecoveryKey(String resultPlist) {
        // Record what was asked, by size only: the answer carries the new recovery key.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ANSWER_READING,
                KEY_ROTATE_RESULT, resultPlist.length());
        NSDictionary rotateResult = readAnswerDictionary(resultPlist, KEY_ROTATE_RESULT);
        // Only a non-empty data value is a key the escrow can store.
        Optional<String> rotatedRecoveryKey = findRotatedRecoveryKey(rotateResult);
        // Record the outcome by key count only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ANSWER_READ,
                KEY_ROTATE_RESULT, rotateResult.count());
        return rotatedRecoveryKey;
    }

    /**
     * Purpose:
     * The EncryptedNewRecoveryKey of a RotateResult as base64; empty when it is absent, of another type or
     * empty.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param rotateResult the RotateResult dictionary of the answer
     * @return the new key as base64 CMS, or empty
     */
    private Optional<String> findRotatedRecoveryKey(NSDictionary rotateResult) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ROTATED_KEY_FINDING);
        Optional<String> rotatedRecoveryKey = Optional.empty();
        // A Mac that sent no data, or empty data, gave Ulak no key to store.
        if (rotateResult.objectForKey(KEY_ENCRYPTED_NEW_RECOVERY_KEY) instanceof NSData encryptedKey
                && encryptedKey.bytes().length > 0) {
            rotatedRecoveryKey = Optional.of(Base64.getEncoder().encodeToString(encryptedKey.bytes()));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ROTATED_KEY_FOUND,
                rotatedRecoveryKey.isPresent());
        return rotatedRecoveryKey;
    }

    /**
     * Purpose:
     * Reads the InstalledApplicationList of an acknowledged InstalledApplicationList answer as the apps
     * the inventory stores.
     *
     * Bigger picture:
     * Each app keeps its Identifier, its Name and its ShortVersion, or its Version when it has no
     * ShortVersion. An entry that is not a dictionary or has no Name is left out rather than refusing the
     * answer, and a value of another type is passed on as null. The answer was already read whole when the
     * Mac sent it, so it is not refused here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param resultPlist the acknowledged connect message as XML
     * @return the listed apps in the Mac's order; empty when the answer has no list
     */
    public List<DeviceInstalledAppReport> readInstalledApplications(String resultPlist) {
        // Record what was asked, by size only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ANSWER_READING,
                KEY_INSTALLED_APPLICATION_LIST, resultPlist.length());
        NSDictionary message = readMessage(resultPlist.getBytes(StandardCharsets.UTF_8));
        // Keep each listed app that has a Name, in the Mac's order.
        List<DeviceInstalledAppReport> apps = selectInstalledApps(message);
        // Record the outcome by app count only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ANSWER_READ,
                KEY_INSTALLED_APPLICATION_LIST, apps.size());
        return apps;
    }

    /**
     * Purpose:
     * The apps of the answer's list that are dictionaries with a Name. Each keeps its Identifier, its Name
     * and its ShortVersion, or its Version when the ShortVersion is missing or blank; a value of another
     * type reads as null.
     *
     * @param message the acknowledged connect message
     * @return the listed apps in the Mac's order; empty when the answer has no list
     */
    private static List<DeviceInstalledAppReport> selectInstalledApps(NSDictionary message) {
        List<DeviceInstalledAppReport> apps = new ArrayList<>();
        if (!(message.objectForKey(KEY_INSTALLED_APPLICATION_LIST) instanceof NSArray listedApps)) {
            return apps;
        }
        for (NSObject listedApp : listedApps.getArray()) {
            // An entry that is not a dictionary carries no app.
            if (!(listedApp instanceof NSDictionary app)) {
                continue;
            }
            // An app without a Name cannot be shown, so it is left out.
            if (!(app.objectForKey(KEY_APP_NAME) instanceof NSString name) || name.getContent().isBlank()) {
                continue;
            }
            // The build Version stands in when the Mac reports no ShortVersion or a blank one.
            String version = null;
            if (app.objectForKey(KEY_APP_SHORT_VERSION) instanceof NSString shortVersion
                    && !shortVersion.getContent().isBlank()) {
                version = shortVersion.getContent();
            } else if (app.objectForKey(KEY_APP_VERSION) instanceof NSString buildVersion) {
                version = buildVersion.getContent();
            }
            String bundleId = null;
            if (app.objectForKey(KEY_APP_IDENTIFIER) instanceof NSString identifier) {
                bundleId = identifier.getContent();
            }
            apps.add(new DeviceInstalledAppReport(bundleId, name.getContent(), version));
        }
        return apps;
    }

    /**
     * Purpose:
     * Reads the ProfileList of an acknowledged ProfileList answer as the identifiers of the profiles
     * installed on the Mac.
     *
     * Bigger picture:
     * Only the PayloadIdentifier of each profile is passed on: the comparison with the organization's
     * profiles needs nothing else, and the signer certificates and payload content of the answer stay
     * here. An entry that is not a dictionary or has no identifier is left out rather than refusing the
     * answer. The answer was already read whole when the Mac sent it, so it is not refused here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param resultPlist the acknowledged connect message as XML
     * @return the listed identifiers in the Mac's order; empty when the answer has no list
     */
    public List<String> readProfileList(String resultPlist) {
        // Record what was asked, by size only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ANSWER_READING,
                KEY_PROFILE_LIST, resultPlist.length());
        NSDictionary message = readMessage(resultPlist.getBytes(StandardCharsets.UTF_8));
        // Keep the identifier of each listed profile, in the Mac's order.
        List<String> profileIdentifiers = selectListedProfileIdentifiers(message);
        // Record the outcome by count only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ANSWER_READ,
                KEY_PROFILE_LIST, profileIdentifiers.size());
        return profileIdentifiers;
    }

    /**
     * Purpose:
     * The PayloadIdentifier of each profile of the answer's list that is a dictionary with a non-blank
     * identifier.
     *
     * @param message the acknowledged connect message
     * @return the identifiers in the Mac's order; empty when the answer has no list
     */
    private List<String> selectListedProfileIdentifiers(NSDictionary message) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.STEP_STARTING,
                "selectListedProfileIdentifiers");
        List<String> profileIdentifiers = new ArrayList<>();
        // An answer without a list names no profile, so the Mac reads as having none.
        if (message.objectForKey(KEY_PROFILE_LIST) instanceof NSArray listedProfiles) {
            // Look at every listed profile, in the Mac's order.
            for (NSObject listedProfile : listedProfiles.getArray()) {
                // Keep a profile that is a dictionary with an identifier; anything else names no profile.
                if (listedProfile instanceof NSDictionary profile
                        && profile.objectForKey(KEY_PAYLOAD_IDENTIFIER) instanceof NSString identifier
                        && !identifier.getContent().isBlank()) {
                    profileIdentifiers.add(identifier.getContent());
                }
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.STEP_FINISHED,
                "selectListedProfileIdentifiers");
        return profileIdentifiers;
    }

    /**
     * Purpose:
     * The dictionary an answer carries under the key; empty when the key is absent or holds another type.
     *
     * @param resultPlist the acknowledged connect message as XML
     * @param key         the key of the answer's dictionary
     * @return the dictionary, never null
     */
    private NSDictionary readAnswerDictionary(String resultPlist, String key) {
        NSDictionary message = readMessage(resultPlist.getBytes(StandardCharsets.UTF_8));
        if (message.objectForKey(key) instanceof NSDictionary answer) {
            return answer;
        }
        return new NSDictionary();
    }

    /**
     * Purpose:
     * A text value of the answer; null when absent or of another type.
     *
     * @param answer the answer's dictionary
     * @param key    the key
     * @return the text, or null
     */
    private static String findText(NSDictionary answer, String key) {
        if (answer.objectForKey(key) instanceof NSString text) {
            return text.getContent();
        }
        return null;
    }

    /**
     * Purpose:
     * Adds every flag, number and text of the dictionary to the fields by its dotted path, descending into
     * nested dictionaries; the parser already bounded the nesting.
     *
     * @param dictionary the dictionary to read
     * @param prefix     the path of the dictionary followed by a dot, empty at the top
     * @param fields     the fields collected so far
     */
    private static void collectScalarFields(NSDictionary dictionary, String prefix, Map<String, Object> fields) {
        for (String key : dictionary.allKeys()) {
            NSObject value = dictionary.objectForKey(key);
            String path = prefix + key;
            if (value instanceof NSDictionary nested) {
                collectScalarFields(nested, path + ".", fields);
            } else if (value instanceof NSString text) {
                fields.put(path, text.getContent());
            } else if (value instanceof NSNumber number) {
                fields.put(path, convertNumber(number));
            }
        }
    }

    /**
     * Purpose:
     * A plist number as the Java value the inventory stores: a flag, a whole number or a real.
     *
     * @param number the plist number
     * @return Boolean, Long or Double
     */
    private static Object convertNumber(NSNumber number) {
        if (number.type() == NSNumber.BOOLEAN) {
            return number.boolValue();
        }
        if (number.type() == NSNumber.INTEGER) {
            return number.longValue();
        }
        return number.doubleValue();
    }

    /**
     * Purpose:
     * Reads the error domain and code of each entry of a stored ErrorChain, for the command history.
     *
     * Bigger picture:
     * The ErrorChain was stored as an XML property list array when the Mac reported the error. It is
     * read again with the same locked-down parser, and only the domain and code of each entry are
     * taken; the descriptions are the Mac's own text. An entry without both is skipped. A stored value
     * that is no readable array gives no entries and is logged, so the history still shows that the Mac
     * reported an error, only without codes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param errorChain the stored ErrorChain as an XML property list
     * @return the domain and code of each readable entry, in the Mac's order; empty when none is readable
     */
    public List<DeviceErrorChainEntry> readErrorChain(String errorChain) {
        // Record what was asked, by length only: the descriptions are the Mac's own text.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ERROR_CHAIN_READING,
                errorChain.length());
        // Parse with the same locked-down parser as a Mac's body.
        Document document = parseDocument(errorChain.getBytes(StandardCharsets.UTF_8));
        // A document type may only reference Apple's DTD; one that declares anything could declare entities.
        boolean documentTypeBare = isDocumentTypeBare(document);
        // Keep a crafted value from building a deep tree.
        boolean nestingBounded = isNestingBounded(document);
        // A stored ErrorChain is an array at the top; a value that fails a check above is not read.
        NSArray chain = convertToArray(document, documentTypeBare, nestingBounded);
        // Keep the domain and the code of each entry that carries both.
        List<DeviceErrorChainEntry> entries = selectErrorChainEntries(chain);
        // Record the outcome by entry count only.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ERROR_CHAIN_READ,
                entries.size());
        return entries;
    }

    /**
     * Purpose:
     * Selects the domain and code of each ErrorChain entry that carries both.
     *
     * Bigger picture:
     * An entry that is no dictionary, or lacks a short domain or an integer code, is skipped. A chain that
     * could not be read gives no entries and is logged, so the history still shows that the Mac reported
     * an error, only without codes.
     *
     * @param chain the ErrorChain array, or null when it could not be read
     * @return the domain and code of each readable entry, in the Mac's order
     */
    private List<DeviceErrorChainEntry> selectErrorChainEntries(NSArray chain) {
        List<DeviceErrorChainEntry> entries = new ArrayList<>();
        // An unreadable chain gives no codes; the warning tells an operator a stored value is damaged.
        if (chain == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.ERROR_CHAIN_UNREADABLE);
            return entries;
        }
        // Keep each entry whose domain is short text and whose code is an integer.
        for (NSObject item : chain.getArray()) {
            if (item instanceof NSDictionary entry
                    && entry.objectForKey(KEY_ERROR_DOMAIN) instanceof NSString domain
                    && !domain.getContent().isBlank()
                    && domain.getContent().length() <= MAX_NAME_LENGTH
                    && entry.objectForKey(KEY_ERROR_CODE) instanceof NSNumber code
                    && code.type() == NSNumber.INTEGER) {
                entries.add(new DeviceErrorChainEntry(domain.getContent(), code.longValue()));
            }
        }
        return entries;
    }

    /**
     * Purpose:
     * Turns a stored document into the property list array at its top, once it passed the document type
     * and nesting checks.
     *
     * @param document         the parsed document, or null when it was not well-formed
     * @param documentTypeBare whether the document type declares nothing of its own
     * @param nestingBounded   whether no element lies deeper than the cap
     * @return the array, or null when the document is missing, failed a check or is not a property list
     *         array
     */
    private NSArray convertToArray(Document document, boolean documentTypeBare, boolean nestingBounded) {
        // A missing document or one that failed a check is never handed to the plist library.
        if (document == null || !documentTypeBare || !nestingBounded) {
            return null;
        }
        try {
            NSObject root = XMLPropertyListParser.parse(document);
            if (root instanceof NSArray array) {
                return array;
            }
            return null;
        } catch (PropertyListFormatException | IOException | RuntimeException e) {
            // The library's message can quote a stored value, so only the class is logged.
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.MESSAGE_UNPARSABLE,
                    e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * Purpose:
     * Finds the connect status a Status value names.
     *
     * @param status the Status value, or null
     * @return the status, or null when Ulak does not handle it
     */
    private static DeviceConnectStatus findConnectStatus(String status) {
        for (DeviceConnectStatus candidate : DeviceConnectStatus.values()) {
            if (candidate.getStatus().equals(status)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Purpose:
     * Keeps the whole body as the result of an Acknowledged.
     *
     * @param status the reported status
     * @param body   the raw request body
     * @return the body as text for an Acknowledged, else null
     */
    private static String selectResult(DeviceConnectStatus status, byte[] body) {
        if (status == DeviceConnectStatus.ACKNOWLEDGED) {
            return new String(body, StandardCharsets.UTF_8);
        }
        return null;
    }

    /**
     * Purpose:
     * Parses a CommandUUID; every command Ulak queues has a UUID, so any other value names none of them.
     *
     * @param commandUuid the CommandUUID value, or null
     * @return the UUID, or null when the value is absent or no UUID
     */
    private static UUID parseCommandUuid(String commandUuid) {
        if (commandUuid == null) {
            return null;
        }
        try {
            return UUID.fromString(commandUuid);
        } catch (IllegalArgumentException e) {
            // rule-10-no-op -- reason: a CommandUUID that is no UUID names no command of Ulak, which the device
            // domain refuses with 401 as an unknown command
            return null;
        }
    }

    /**
     * Purpose:
     * Reads an optional ErrorChain as an XML property list, refusing one that is no array or too long.
     *
     * @param message the message dictionary
     * @return the ErrorChain as XML, or null when the key is absent
     */
    private String readErrorChain(NSDictionary message) {
        NSObject value = message.objectForKey(KEY_ERROR_CHAIN);
        if (value == null) {
            return null;
        }
        appleMdmRequestValidator.ensureMessageReadable(value instanceof NSArray,
                AppleMdmRequestValidatorLogConstant.REASON_BAD_VALUE);
        String errorChain = value.toXMLPropertyList();
        appleMdmRequestValidator.ensureMessageReadable(errorChain.length() <= MAX_ERROR_CHAIN_LENGTH,
                AppleMdmRequestValidatorLogConstant.REASON_BAD_VALUE);
        return errorChain;
    }

    /**
     * Purpose:
     * Finds the check-in type a MessageType value names.
     *
     * @param messageType the MessageType value, or null
     * @return the type, or null when Ulak does not handle it
     */
    private static DeviceCheckInMessageType findMessageType(String messageType) {
        for (DeviceCheckInMessageType candidate : DeviceCheckInMessageType.values()) {
            if (candidate.getMessageType().equals(messageType)) {
                return candidate;
            }
        }
        return null;
    }

    /**
     * Purpose:
     * Reads an optional string value, refusing one of another type or longer than its column.
     *
     * @param message   the message dictionary
     * @param key       the key
     * @param maxLength the longest value accepted
     * @return the value, or null when the key is absent
     */
    private String readString(NSDictionary message, String key, int maxLength) {
        NSObject value = message.objectForKey(key);
        if (value == null) {
            return null;
        }
        boolean readable = value instanceof NSString text && text.getContent().length() <= maxLength;
        appleMdmRequestValidator.ensureMessageReadable(readable, AppleMdmRequestValidatorLogConstant.REASON_BAD_VALUE);
        return ((NSString) value).getContent();
    }

    /**
     * Purpose:
     * Reads an optional data value as lowercase hex, refusing one of another type or too long.
     *
     * @param message  the message dictionary
     * @param key      the key
     * @param maxBytes the most bytes accepted
     * @return the hex value, or null when the key is absent
     */
    private String readHexData(NSDictionary message, String key, int maxBytes) {
        NSObject value = message.objectForKey(key);
        if (value == null) {
            return null;
        }
        boolean readable = value instanceof NSData data && data.length() > 0 && data.length() <= maxBytes;
        appleMdmRequestValidator.ensureMessageReadable(readable, AppleMdmRequestValidatorLogConstant.REASON_BAD_VALUE);
        return HexFormat.of().formatHex(((NSData) value).bytes());
    }

    /**
     * Purpose:
     * Reads an optional data value as UTF-8 text, refusing one of another type or too long.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param message  the message dictionary
     * @param key      the key
     * @param maxBytes the most bytes accepted
     * @return the text, or null when the key is absent
     */
    private String readText(NSDictionary message, String key, int maxBytes) {
        NSObject value = message.objectForKey(key);
        // An absent value is not an error here; the validator refuses a status endpoint without its report.
        if (value == null) {
            return null;
        }
        boolean readable = value instanceof NSData data && data.length() <= maxBytes;
        appleMdmRequestValidator.ensureMessageReadable(readable, AppleMdmRequestValidatorLogConstant.REASON_BAD_VALUE);
        return new String(((NSData) value).bytes(), StandardCharsets.UTF_8);
    }

    /**
     * Purpose:
     * Reads an optional boolean value, refusing one of another type.
     *
     * @param message the message dictionary
     * @param key     the key
     * @return the value, false when the key is absent
     */
    private boolean readBoolean(NSDictionary message, String key) {
        NSObject value = message.objectForKey(key);
        if (value == null) {
            return false;
        }
        boolean readable = value instanceof NSNumber number && number.type() == NSNumber.BOOLEAN;
        appleMdmRequestValidator.ensureMessageReadable(readable, AppleMdmRequestValidatorLogConstant.REASON_BAD_VALUE);
        return ((NSNumber) value).boolValue();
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
     * @param document the parsed document, or null when it was not well-formed
     * @return false when the document is missing or its document type carries an internal subset
     */
    private static boolean isDocumentTypeBare(Document document) {
        // A document that was not well-formed has nothing to confirm as bare.
        if (document == null) {
            return false;
        }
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
     * @param document the parsed document, or null when it was not well-formed
     * @return false when the document is missing or an element is nested deeper than
     *         {@link #MAX_NESTING_DEPTH}
     */
    private static boolean isNestingBounded(Document document) {
        // A document that was not well-formed has no tree to bound.
        if (document == null) {
            return false;
        }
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

    /** Puts the PIN of a lock or erase into the Command dictionary; every other command has none. */
    private void addCommandPin(NSDictionary command, String pin) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.COMMAND_PIN_ADDING,
                pin != null);
        boolean pinAdded = false;
        if (pin != null) {
            command.put(KEY_PIN, pin);
            pinAdded = true;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AppleMdmPlistHelperLogConstant.COMMAND_PIN_ADDED,
                pinAdded);
    }

    /**
     * Purpose:
     * Turns the document into the property list dictionary at its top.
     *
     * @param document the parsed document
     * @return the dictionary, or null when the document is missing or not a property list dictionary
     */
    private NSDictionary convertToDictionary(Document document) {
        if (document == null) {
            return null;
        }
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
