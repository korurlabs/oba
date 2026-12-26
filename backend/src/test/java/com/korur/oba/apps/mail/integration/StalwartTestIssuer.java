package com.korur.oba.apps.mail.integration;

// 2. Third-party
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A sign-in provider with a key of its own, so that a mail server can check the tokens a test signs the way it
 * checks those of Keycloak: issuer, signature, audience, expiry and scopes.
 */
final class StalwartTestIssuer implements AutoCloseable {

    static final String AUDIENCE = "stalwart";

    private static final String SCOPES = "openid email urn:ietf:params:oauth:scope:mail "
            + "urn:ietf:params:oauth:scope:contacts urn:ietf:params:oauth:scope:calendars";

    private final HttpServer server;
    private final RSAKey key;
    private final String issuer;

    StalwartTestIssuer() throws IOException, JOSEException {
        key = new RSAKeyGenerator(2048).keyID("test").generate();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        issuer = "http://127.0.0.1:" + server.getAddress().getPort() + "/realms/oba";
        server.createContext("/", this::answer);
        server.start();
    }

    String url() {
        return issuer;
    }

    /** An access token of the person with this mailbox, good for an hour. */
    String token(String email) {
        return sign(email, List.of(AUDIENCE, "account"), Instant.now().plusSeconds(3600));
    }

    /** A token of somebody no administrator gave a mailbox. */
    String tokenWithoutMailbox(String email) {
        return sign(email, null, List.of(AUDIENCE, "account"), Instant.now().plusSeconds(3600));
    }

    /** A token whose audience or expiry is not what the mail server takes. */
    String sign(String email, List<String> audience, Instant expiry) {
        return sign(email, email, audience, expiry);
    }

    private String sign(String email, String mailbox, List<String> audience, Instant expiry) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(email)
                .audience(audience)
                .issueTime(Date.from(expiry.minusSeconds(3600)))
                .expirationTime(Date.from(expiry))
                .jwtID(UUID.randomUUID().toString())
                .claim("azp", "oba-mail")
                .claim("typ", "Bearer")
                .claim("scope", SCOPES)
                .claim("email", email)
                .claim("mail_address", mailbox)
                .build();
        SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID())
                .type(JOSEObjectType.JWT).build(), claims);
        try {
            token.sign(new RSASSASigner(key));
        } catch (JOSEException exception) {
            throw new IllegalStateException("The test token could not be signed", exception);
        }
        return token.serialize();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private void answer(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (path.endsWith("/certs")) {
            write(exchange, 200, new JWKSet(key.toPublicJWK()).toString());
        } else if (path.endsWith("/.well-known/openid-configuration")) {
            write(exchange, 200, JsonMapper.builder().build().writeValueAsString(Map.of(
                    "issuer", issuer,
                    "jwks_uri", issuer + "/certs",
                    "authorization_endpoint", issuer + "/auth",
                    "token_endpoint", issuer + "/token",
                    "userinfo_endpoint", issuer + "/userinfo",
                    "end_session_endpoint", issuer + "/logout",
                    "response_types_supported", List.of("code"),
                    "scopes_supported", List.of("openid", "email"))));
        } else {
            write(exchange, 404, "{}");
        }
    }

    private void write(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}
