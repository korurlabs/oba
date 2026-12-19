package com.korur.oba.connect.livekit.helper;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.ParseException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.livekit.constant.LiveKitConstant;
import com.korur.oba.connect.livekit.dto.LiveKitToken;
import com.korur.oba.connect.livekit.exception.ExceptionDomainLiveKitError;
import com.korur.oba.connect.livekit.properties.LiveKitProperties;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.connect.livekit.constant.helper.LiveKitTokenHelperLogConstant.*;

/**
 * Signs LiveKit access tokens: HS256 with the API secret, issued by the API key, as LiveKit checks them.
 * A browser gets one to join a room; Oba signs one for each RoomService call. Each token is limited to one
 * room. A permission LiveKit reads as allowed when it is missing, such as canPublishData, is always written
 * out. The secret never leaves Oba. LiveKit signs its webhooks the same way, so they are verified here too.
 */
public class LiveKitTokenHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(LiveKitTokenHelper.class);

    private final LiveKitProperties properties;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Creates the helper.
     *
     * @param properties     the media server's configuration, holding the key and the secret
     * @param clock          the application clock
     * @param loggingService the logging service
     */
    public LiveKitTokenHelper(LiveKitProperties properties, Clock clock, LoggingService loggingService) {
        this.properties = properties;
        this.clock = clock;
        this.loggingService = loggingService;
    }

    /**
     * Signs the token a person joins a room with to talk: voice, camera and screen share both ways, and no data
     * messages, which the room has no use for.
     *
     * @param identity the person's identity, the same for each of their tabs, so a new tab replaces the old one
     * @param name     the name other participants see; null for none
     * @param room     the room
     * @param lifetime how long the token lets its holder join
     * @return the token and its expiry
     */
    public LiveKitToken signJoinToken(String identity, String name, String room, Duration lifetime) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, SIGNING, room);
        // Joining and talking in this one room, nothing else.
        Map<String, Object> video = new LinkedHashMap<>();
        video.put(LiveKitConstant.GRANT_ROOM, room);
        video.put(LiveKitConstant.GRANT_ROOM_JOIN, true);
        video.put(LiveKitConstant.GRANT_CAN_PUBLISH, true);
        video.put(LiveKitConstant.GRANT_CAN_SUBSCRIBE, true);
        video.put(LiveKitConstant.GRANT_CAN_PUBLISH_DATA, false);
        video.put(LiveKitConstant.GRANT_CAN_PUBLISH_SOURCES, LiveKitConstant.TALK_SOURCES);
        // Sign it as the person, valid from now, so a leaked token is useless soon after.
        LiveKitToken token = buildSignedToken(identity, name, video, lifetime);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, SIGNED, room, token.expiresAt());
        return token;
    }

    /**
     * Signs the token of one RoomService call that manages a room, such as listing its participants or
     * disconnecting one, without joining it. It speaks for nobody, so it names no identity, and it cannot close
     * the room.
     *
     * @param room the room
     * @return the compact token, valid for {@link LiveKitConstant#ROOM_SERVICE_TOKEN_LIFETIME}
     */
    public String signRoomServiceToken(String room) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, SIGNING, room);
        // Managing this one room only.
        Map<String, Object> video = new LinkedHashMap<>();
        video.put(LiveKitConstant.GRANT_ROOM, room);
        video.put(LiveKitConstant.GRANT_ROOM_ADMIN, true);
        // Sign it for the call it is used for at once.
        LiveKitToken token = buildSignedToken(null, null, video, LiveKitConstant.ROOM_SERVICE_TOKEN_LIFETIME);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, SIGNED, room, token.expiresAt());
        return token.token();
    }

    /**
     * Signs the token of the RoomService call that closes a room. LiveKit asks for the room creation grant to
     * close one, so only this token carries it; every other RoomService call is signed without it.
     *
     * @param room the room
     * @return the compact token, valid for {@link LiveKitConstant#ROOM_SERVICE_TOKEN_LIFETIME}
     */
    public String signRoomCloseToken(String room) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, SIGNING, room);
        // Managing and closing this one room only.
        Map<String, Object> video = new LinkedHashMap<>();
        video.put(LiveKitConstant.GRANT_ROOM, room);
        video.put(LiveKitConstant.GRANT_ROOM_ADMIN, true);
        video.put(LiveKitConstant.GRANT_ROOM_CREATE, true);
        // Sign it for the call it is used for at once.
        LiveKitToken token = buildSignedToken(null, null, video, LiveKitConstant.ROOM_SERVICE_TOKEN_LIFETIME);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, SIGNED, room, token.expiresAt());
        return token.token();
    }

    /**
     * Signs the token of a ListRooms call, which lists every open room without managing any of them.
     *
     * @return the compact token, valid for {@link LiveKitConstant#ROOM_SERVICE_TOKEN_LIFETIME}
     */
    public String signRoomListToken() {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, SIGNING_ROOM_LIST);
        // Listing rooms only: the token manages and joins none of them.
        Map<String, Object> video = new LinkedHashMap<>();
        video.put(LiveKitConstant.GRANT_ROOM_LIST, true);
        LiveKitToken token = buildSignedToken(null, null, video, LiveKitConstant.ROOM_SERVICE_TOKEN_LIFETIME);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, SIGNED_ROOM_LIST, token.expiresAt());
        return token.token();
    }

    private LiveKitToken buildSignedToken(String identity, String name, Map<String, Object> video,
                                          Duration lifetime) {
        // Without the integration there is no secret to sign with, and a short one is refused by HS256.
        if (!properties.isConfigured()) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, NOT_CONFIGURED);
            throw new InternalServerErrorException(ExceptionDomainLiveKitError.INT_LIVEKIT_NOT_CONFIGURED);
        }
        Instant now = clock.instant();
        Instant expiresAt = now.plus(lifetime);
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(properties.getApiKey().trim())
                .notBeforeTime(Date.from(now))
                .expirationTime(Date.from(expiresAt))
                .claim(LiveKitConstant.CLAIM_VIDEO, video);
        if (identity != null) {
            claims.subject(identity);
        }
        if (name != null) {
            claims.claim(LiveKitConstant.CLAIM_NAME, name);
        }
        try {
            SignedJWT signedToken = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims.build());
            signedToken.sign(new MACSigner(properties.getApiSecret().getBytes(StandardCharsets.UTF_8)));
            return new LiveKitToken(signedToken.serialize(), expiresAt);
        } catch (JOSEException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, SIGNING_FAILED, exception,
                    video.get(LiveKitConstant.GRANT_ROOM));
            throw new InternalServerErrorException(ExceptionDomainLiveKitError.INT_LIVEKIT_TOKEN_NOT_SIGNED);
        }
    }

    /**
     * Tells whether a webhook comes from LiveKit unchanged: its token is HS256 with the API secret, issued by the
     * API key, not expired, and names the SHA-256 of exactly this body. Only then may the body be read.
     *
     * @param token the token of the Authorization header, possibly null
     * @param body  the raw body as received
     * @return true when the webhook can be trusted
     */
    public boolean isWebhookTrusted(String token, byte[] body) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, VERIFYING_WEBHOOK, body.length);
        // Read the token's parts; a token that is not a signed JWT has none.
        SignedJWT signedToken = parseWebhookToken(token);
        // Trust it only when LiveKit signed it with the shared secret, recently, for this very body.
        boolean trusted = isSignedForBody(signedToken, body);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, WEBHOOK_VERIFIED, trusted);
        return trusted;
    }

    private SignedJWT parseWebhookToken(String token) {
        // A request without a token has nothing to trust.
        if (token == null || token.isBlank()) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, WEBHOOK_REFUSED, REASON_UNREADABLE);
            return null;
        }
        try {
            return SignedJWT.parse(token.trim());
        } catch (ParseException exception) {
            // An unsigned token ("alg": "none") is refused here too, as it is no signed JWT.
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, WEBHOOK_REFUSED, REASON_UNREADABLE);
            return null;
        }
    }

    private boolean isSignedForBody(SignedJWT signedToken, byte[] body) {
        // An unreadable token was refused while parsing.
        if (signedToken == null) {
            return false;
        }
        // Without the integration no secret can vouch for any webhook.
        if (!properties.isConfigured()) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, WEBHOOK_REFUSED, REASON_NOT_CONFIGURED);
            return false;
        }
        try {
            // Only HS256 with the shared secret is accepted, so no token picks its own check.
            byte[] secret = properties.getApiSecret().getBytes(StandardCharsets.UTF_8);
            if (!JWSAlgorithm.HS256.equals(signedToken.getHeader().getAlgorithm())
                    || !signedToken.verify(new MACVerifier(secret))) {
                loggingService.warn(LOG_PREFIX, LogLayer.HELPER, WEBHOOK_REFUSED, REASON_BAD_SIGNATURE);
                return false;
            }
            JWTClaimsSet claims = signedToken.getJWTClaimsSet();
            // The key names the signer; another key's webhook is not this server's.
            if (!properties.getApiKey().trim().equals(claims.getIssuer())) {
                loggingService.warn(LOG_PREFIX, LogLayer.HELPER, WEBHOOK_REFUSED, REASON_WRONG_ISSUER);
                return false;
            }
            // A webhook without an expiry, or past it, cannot be replayed.
            Date expiresAt = claims.getExpirationTime();
            if (expiresAt == null || !expiresAt.toInstant().isAfter(clock.instant())) {
                loggingService.warn(LOG_PREFIX, LogLayer.HELPER, WEBHOOK_REFUSED, REASON_EXPIRED);
                return false;
            }
            // The token vouches for one body only; any other body is refused.
            String signedBodyHash = claims.getStringClaim(LiveKitConstant.CLAIM_SHA256);
            if (signedBodyHash == null) {
                loggingService.warn(LOG_PREFIX, LogLayer.HELPER, WEBHOOK_REFUSED, REASON_BODY_CHANGED);
                return false;
            }
            byte[] signedDigest = Base64.getDecoder().decode(signedBodyHash);
            byte[] bodyDigest = MessageDigest.getInstance(LiveKitConstant.BODY_DIGEST_ALGORITHM).digest(body);
            if (!MessageDigest.isEqual(signedDigest, bodyDigest)) {
                loggingService.warn(LOG_PREFIX, LogLayer.HELPER, WEBHOOK_REFUSED, REASON_BODY_CHANGED);
                return false;
            }
            return true;
        } catch (ParseException | JOSEException | IllegalArgumentException exception) {
            // A token whose claims cannot be read or checked, or whose digest is no base64, is not trusted.
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, WEBHOOK_REFUSED, REASON_UNREADABLE);
            return false;
        } catch (NoSuchAlgorithmException exception) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, DIGEST_UNAVAILABLE, exception);
            return false;
        }
    }
}
