package com.korur.oba.dojo.security.filter;

// 1. Framework-level
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.web.util.matcher.RequestMatcher;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Routing ACME paths to their security chain")
class UlakAcmeRequestMatchersUnitTest {

    private static final String CONNECTION = "/ulak/acme/0b7c5a52-5f43-4a4e-9d64-0c8b1f2a3d4e";

    private static MockHttpServletRequest aRequest(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, CONNECTION + path);
        request.setServletPath(CONNECTION + path);
        return request;
    }

    @ParameterizedTest(name = "{0} {1} goes to the directory chain only")
    @CsvSource({"GET, /directory", "HEAD, /new-nonce", "GET, /new-nonce"})
    @DisplayName("Each directory read goes to the directory chain and never to the signed chain")
    void directoryRead_matchesDirectoryChainOnly(String method, String path) {
        // Arrange
        RequestMatcher directory = UlakAcmeRequestMatchers.directory();
        RequestMatcher signed = UlakAcmeRequestMatchers.signed();

        // Act
        MockHttpServletRequest request = aRequest(method, path);

        // Assert
        assertThat(directory.matches(request)).isTrue();
        assertThat(signed.matches(request)).isFalse();
    }

    @ParameterizedTest(name = "POST {0} goes to the signed chain only")
    @CsvSource({"/new-account", "/new-order", "/order/1", "/authz/1", "/chall/1", "/finalize/1", "/cert/1"})
    @DisplayName("Each signed request goes to the signed chain and never to the directory chain")
    void signedRequest_matchesSignedChainOnly(String path) {
        // Arrange
        RequestMatcher directory = UlakAcmeRequestMatchers.directory();
        RequestMatcher signed = UlakAcmeRequestMatchers.signed();

        // Act
        MockHttpServletRequest request = aRequest("POST", path);

        // Assert
        assertThat(signed.matches(request)).isTrue();
        assertThat(directory.matches(request)).isFalse();
    }

    @ParameterizedTest(name = "{0} {1} matches no ACME chain")
    @CsvSource({"POST, /directory", "POST, /new-nonce", "GET, /new-order", "GET, /order/1", "POST, /order/1/extra",
            "POST, /account/1", "DELETE, /cert/1"})
    @DisplayName("Another method or a deeper path matches neither chain and falls to the default chain")
    void otherMethodOrPath_matchesNoChain(String method, String path) {
        // Arrange
        RequestMatcher directory = UlakAcmeRequestMatchers.directory();
        RequestMatcher signed = UlakAcmeRequestMatchers.signed();

        // Act
        MockHttpServletRequest request = aRequest(method, path);

        // Assert
        assertThat(directory.matches(request)).isFalse();
        assertThat(signed.matches(request)).isFalse();
    }
}
