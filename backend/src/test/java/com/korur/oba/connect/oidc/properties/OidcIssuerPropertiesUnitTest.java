package com.korur.oba.connect.oidc.properties;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK

// 4. Internal

class OidcIssuerPropertiesUnitTest {

    private static final String SIGNING_KEY = "MIIEvQIBADANBgkqhkiG9w0BAQEFAASCBKcwggSjAgEAAoIBAQC-secret";
    private static final String PUBLIC_KEY = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA-public";

    @Test
    void toString_signingKeySet_masksItAndKeepsThePublicValues() {
        OidcIssuerProperties properties = new OidcIssuerProperties("https://api.example.com", SIGNING_KEY,
                "key-1", PUBLIC_KEY, "key-0");

        String text = properties.toString();

        assertThat(text).doesNotContain(SIGNING_KEY).doesNotContain("secret");
        assertThat(text).contains("signingKey=*****");
        assertThat(text).contains("https://api.example.com", "key-1", PUBLIC_KEY, "key-0");
    }

    @Test
    void toString_signingKeyUnset_showsItIsMissing() {
        OidcIssuerProperties properties = new OidcIssuerProperties("", null, null, null, null);

        assertThat(properties.toString()).contains("signingKey=null");
    }
}
