package com.korur.oba.shrine.device.dto.request;

// 2. Third-party
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * The addresses and team ids the Mac login settings accept.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("Validating the Mac login settings")
class DeviceLoginSettingsUpdateRequestUnitTest {

    private static final String ISSUER = "https://auth.example.com/realms/staff";
    private static final String TEAM_ID = "TEAMID0000";
    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();

    private final Validator validator = FACTORY.getValidator();

    @AfterAll
    static void closeFactory() {
        FACTORY.close();
    }

    @Test
    @DisplayName("An HTTPS realm address and a ten-character team id are accepted")
    void validValues_areAccepted() {
        assertThat(validator.validate(new DeviceLoginSettingsUpdateRequest(ISSUER, TEAM_ID))).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"http://auth.example.com/realms/staff", "https://auth.example.com/realms/staff/",
            "https://auth.example.com", "https://user@auth.example.com/realms/staff",
            "https://auth.example.com/realms/staff?x=1", "https://auth.example.com/realms/staff#x",
            "https://auth.example.com/realms/a b"})
    @DisplayName("Any other address is refused")
    void otherIssuer_isRefused(String issuer) {
        assertThat(validator.validate(new DeviceLoginSettingsUpdateRequest(issuer, TEAM_ID))).isNotEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"teamid0000", "TEAMID000", "TEAMID00000", "TEAM-D0000"})
    @DisplayName("Any other team id is refused")
    void otherTeamId_isRefused(String teamId) {
        assertThat(validator.validate(new DeviceLoginSettingsUpdateRequest(ISSUER, teamId))).isNotEmpty();
    }
}
