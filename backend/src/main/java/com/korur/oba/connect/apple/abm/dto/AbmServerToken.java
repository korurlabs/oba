package com.korur.oba.connect.apple.abm.dto;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.time.Instant;

/**
 * The decrypted server token of an ABM MDM server: the OAuth 1.0a pair that opens a session with
 * Apple's device enrollment service, read from the JSON Apple Business encrypts into the .p7m file.
 * Its text form shows only the expiry, so the values never reach a log line or an error message.
 *
 * @param consumerKey       the OAuth consumer key
 * @param consumerSecret    the OAuth consumer secret
 * @param accessToken       the OAuth access token
 * @param accessSecret      the OAuth access secret
 * @param accessTokenExpiry when Apple stops accepting the access token
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AbmServerToken(@JsonProperty("consumer_key") String consumerKey,
                             @JsonProperty("consumer_secret") String consumerSecret,
                             @JsonProperty("access_token") String accessToken,
                             @JsonProperty("access_secret") String accessSecret,
                             @JsonProperty("access_token_expiry") Instant accessTokenExpiry) {

    @Override
    public String toString() {
        return "AbmServerToken[accessTokenExpiry=" + accessTokenExpiry + "]";
    }
}
