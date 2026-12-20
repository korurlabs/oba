package com.korur.oba.connect.apple.abm.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.bouncycastle.cms.CMSEnvelopedData;
import org.bouncycastle.cms.CMSException;
import org.bouncycastle.cms.RecipientInformation;
import org.bouncycastle.cms.jcajce.JceKeyTransEnvelopedRecipient;
import org.bouncycastle.cms.jcajce.JceKeyTransRecipientId;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.PrivateKey;
import java.security.Provider;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.connect.apple.abm.constant.AbmConstant;
import com.korur.oba.connect.apple.abm.constant.helper.AbmServerTokenDecryptorLogConstant;
import com.korur.oba.connect.apple.abm.dto.AbmServerToken;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Opens the server token an administrator downloaded from Apple Business. The .p7m file is an S/MIME
 * message: MIME headers and the base64 of a CMS EnvelopedData encrypted to the certificate of the
 * connection's ABM key. Inside is a MIME text part with the token's JSON.
 *
 * A file that is not such a message, was encrypted to another certificate, or lacks a field of the
 * token is the administrator's mistake and answered with 400, without the parser's message, because
 * that message may quote the token. Bouncy Castle is used as a provider instance of its own and never
 * registered with the JCA, so it cannot take over algorithm lookups of the rest of the application.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AbmServerTokenDecryptor {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AbmServerTokenDecryptor.class);
    private static final Provider BOUNCY_CASTLE = new BouncyCastleProvider();

    private final AppleCredentialValidator appleCredentialValidator;
    private final ObjectMapper objectMapper;
    private final LoggingService loggingService;

    /**
     * Decrypts an uploaded server token with the connection's ABM key and reads its five fields.
     *
     * @param file           the .p7m file as Apple Business gave it, or the bare CMS envelope
     * @param abmCertificate the connection's ABM certificate, which Apple encrypted the token to
     * @param abmPrivateKey  the connection's ABM private key
     * @return the decrypted token
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException
     *         {@link ExceptionDomainAppleError#API_APPLE_ABM_SERVER_TOKEN_UNREADABLE} when the file cannot be
     *         read, was not encrypted to this certificate, or the token lacks a field
     */
    public AbmServerToken decrypt(byte[] file, X509Certificate abmCertificate, PrivateKey abmPrivateKey) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AbmServerTokenDecryptorLogConstant.DECRYPTING_TOKEN,
                file.length);
        // Take the CMS envelope out of the S/MIME message.
        byte[] envelope = findEnvelope(file);
        appleCredentialValidator.ensureCredentialRead(envelope, AppleCredentialSource.UPLOAD,
                AbmConstant.SERVER_TOKEN_LABEL, ExceptionDomainAppleError.API_APPLE_ABM_SERVER_TOKEN_UNREADABLE);
        // Open the envelope with the connection's key; a token made for another MDM server does not open.
        byte[] decryptedPart = findDecryptedPart(envelope, abmCertificate, abmPrivateKey);
        appleCredentialValidator.ensureCredentialRead(decryptedPart, AppleCredentialSource.UPLOAD,
                AbmConstant.SERVER_TOKEN_LABEL, ExceptionDomainAppleError.API_APPLE_ABM_SERVER_TOKEN_UNREADABLE);
        // Read the token's JSON from the decrypted MIME part and require every field.
        AbmServerToken serverToken = findServerToken(decryptedPart);
        appleCredentialValidator.ensureCredentialRead(serverToken, AppleCredentialSource.UPLOAD,
                AbmConstant.SERVER_TOKEN_LABEL, ExceptionDomainAppleError.API_APPLE_ABM_SERVER_TOKEN_UNREADABLE);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, AbmServerTokenDecryptorLogConstant.TOKEN_DECRYPTED,
                serverToken.accessTokenExpiry());
        return serverToken;
    }

    private byte[] findEnvelope(byte[] file) {
        String text = new String(file, StandardCharsets.ISO_8859_1);
        // A file without MIME headers is the bare envelope, as DER or as its base64.
        String base64 = text;
        if (text.contains(AbmConstant.MIME_HEADER_MARKER)) {
            Matcher headerEnd = AbmConstant.MIME_HEADER_END.matcher(text);
            if (!headerEnd.find()) {
                return null;
            }
            base64 = text.substring(headerEnd.end());
        }
        try {
            return Base64.getDecoder().decode(AbmConstant.WHITESPACE.matcher(base64).replaceAll(""));
        } catch (IllegalArgumentException exception) {
            // rule-10-no-op -- reason: text that is not base64 is taken as the DER envelope itself, which
            // the CMS parser then accepts or refuses.
            return file;
        }
    }

    private byte[] findDecryptedPart(byte[] envelope, X509Certificate abmCertificate, PrivateKey abmPrivateKey) {
        try {
            CMSEnvelopedData envelopedData = new CMSEnvelopedData(envelope);
            // Only the recipient entry of this connection's certificate can be opened with its key.
            RecipientInformation recipient = envelopedData.getRecipientInfos()
                    .get(new JceKeyTransRecipientId(abmCertificate));
            if (recipient == null) {
                return null;
            }
            return recipient.getContent(new JceKeyTransEnvelopedRecipient(abmPrivateKey).setProvider(BOUNCY_CASTLE));
        } catch (CMSException | RuntimeException exception) {
            // rule-10-no-op -- reason: null makes the validator refuse the upload with 400; the parser's
            // message may quote the envelope, so it is not kept.
            return null;
        }
    }

    private AbmServerToken findServerToken(byte[] decryptedPart) {
        String text = new String(decryptedPart, StandardCharsets.UTF_8);
        // The JSON follows the MIME part's headers; a part without headers is the JSON alone.
        String json = text;
        Matcher headerEnd = AbmConstant.MIME_HEADER_END.matcher(text);
        if (text.startsWith(AbmConstant.MIME_HEADER_MARKER) && headerEnd.find()) {
            json = text.substring(headerEnd.end());
        }
        json = unwrapJson(json);
        AbmServerToken serverToken;
        try {
            serverToken = objectMapper.readValue(json, AbmServerToken.class);
        } catch (JacksonException exception) {
            // rule-10-no-op -- reason: null makes the validator refuse the upload with 400; Jackson's message
            // quotes the JSON, which holds the token's secrets, so it is not kept.
            return null;
        }
        // A token without one of its fields cannot open a session, so it is refused at upload.
        if (serverToken == null || !StringUtils.hasText(serverToken.consumerKey())
                || !StringUtils.hasText(serverToken.consumerSecret()) || !StringUtils.hasText(serverToken.accessToken())
                || !StringUtils.hasText(serverToken.accessSecret()) || serverToken.accessTokenExpiry() == null) {
            return null;
        }
        return serverToken;
    }

    /**
     * Apple puts the JSON between message marker lines and wraps it at 76 characters, breaking lines
     * inside string values. Line breaks are never part of a token value, so the marker lines are dropped
     * and the remaining lines joined without them.
     */
    private String unwrapJson(String body) {
        StringBuilder json = new StringBuilder(body.length());
        for (String line : AbmConstant.LINE_BREAK.split(body)) {
            if (line.startsWith(AbmConstant.MESSAGE_BEGIN_MARKER) || line.startsWith(AbmConstant.MESSAGE_END_MARKER)) {
                continue;
            }
            json.append(line);
        }
        return json.toString();
    }
}
