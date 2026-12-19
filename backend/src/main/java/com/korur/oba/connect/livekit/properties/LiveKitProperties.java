package com.korur.oba.connect.livekit.properties;

// 1. Framework-level
import org.springframework.util.StringUtils;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

// 3. Java SDK
import java.nio.charset.StandardCharsets;

// 4. Internal
import com.korur.oba.connect.livekit.constant.LiveKitConstant;

/**
 * Configuration of the LiveKit media server, bound from the prefix "oba.integrations.livekit".
 *
 * Every value defaults to empty so the application starts without LiveKit: while any is blank, or the secret
 * is too short for HS256, voice is off and no token is signed.
 */
@Getter
@Setter
public class LiveKitProperties {

    // The WebSocket address browsers connect to, such as wss://livekit.example.com.
    private String publicUrl;

    // The address Oba calls RoomService at, inside the cluster.
    private String internalUrl;

    // The key name LiveKit knows the secret by; it is the issuer of every token.
    private String apiKey;

    // The secret every token is signed with, used byte for byte as LiveKit uses it. Never logged; class has no
    // toString on purpose.
    private String apiSecret;

    /**
     * Tells whether voice can be used: both addresses and the key are set and the secret is long enough for HS256.
     *
     * @return true when the integration is on
     */
    public boolean isConfigured() {
        return StringUtils.hasText(publicUrl)
                && StringUtils.hasText(internalUrl)
                && StringUtils.hasText(apiKey)
                && StringUtils.hasText(apiSecret)
                && apiSecret.getBytes(StandardCharsets.UTF_8).length >= LiveKitConstant.MIN_SECRET_BYTES;
    }
}
