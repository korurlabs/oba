package com.korur.oba.connect.stalwart.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 2. Third-party
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("What is written to an account on the mail server")
class StalwartAccountUtilUnitTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final StalwartUserAccount PLAIN = new StalwartUserAccount("a1", "ayla", false, false);
    private static final StalwartUserAccount CHANGED = new StalwartUserAccount("a1", "ayla", true, false);

    @Nested
    @DisplayName("A new account")
    class BuildAccount {

        private final JsonNode account = JSON.valueToTree(StalwartAccountUtil.buildAccount("d1", "ayla", "Ayla Demir"));

        @Test
        @DisplayName("It has the address and the name of the person")
        void newAccount_isNamed() {
            // Act and Assert: the part before the @ and the domain are apart.
            assertThat(account.path("name").asString()).isEqualTo("ayla");
            assertThat(account.path("domainId").asString()).isEqualTo("d1");
            assertThat(account.path("description").asString()).isEqualTo("Ayla Demir");
        }

        @Test
        @DisplayName("It has no password")
        void newAccount_hasNoPassword() {
            // Act and Assert: only Oba's own login opens it.
            assertThat(account.path("credentials").toString()).isEqualTo("{}");
        }

        @Test
        @DisplayName("It is shut, and mail for it is kept")
        void newAccount_isShut() {
            // Act and Assert: nobody signs in until it is known whose it is.
            assertThat(StalwartAccountUtil.isBlocked(account.path("permissions"))).isTrue();
            assertThat(account.path("permissions").path("enabledPermissions").path("emailReceive").asBoolean(false))
                    .isTrue();
        }
    }

    @Nested
    @DisplayName("Blocking and opening an account")
    class BuildAccessPatch {

        @ParameterizedTest(name = "blocked: {0}")
        @CsvSource({"true", "false"})
        @DisplayName("An account that has only the permissions of its role gets them all anew")
        void plainAccount_getsTheWhole(boolean isBlocked) {
            // Act: build the change.
            Map<String, Object> patch = StalwartAccountUtil.buildAccessPatch(PLAIN, isBlocked);

            // Assert: one field, which says what was asked for.
            assertThat(patch).containsOnlyKeys("permissions");
            assertThat(StalwartAccountUtil.isBlocked(JSON.valueToTree(patch).path("permissions"))).isEqualTo(isBlocked);
        }

        @Test
        @DisplayName("What an administrator set for an account stays")
        void changedAccount_keepsTheRest() {
            // Act and Assert: only permissions by their own path, never the whole.
            assertThat(StalwartAccountUtil.buildAccessPatch(CHANGED, true)).isNotEmpty()
                    .allSatisfy((path, value) -> assertThat(path)
                            .matches("permissions/(enabled|disabled)Permissions/[A-Za-z]+"));
        }

        @ParameterizedTest(name = "blocked: {0}")
        @CsvSource({"true,disabledPermissions,enabledPermissions", "false,enabledPermissions,disabledPermissions"})
        @DisplayName("Signing in is taken from a blocked account and given to an open one")
        void signIn_changesItsPlace(boolean isBlocked, String set, String removed) {
            // Act: build the change.
            Map<String, Object> patch = StalwartAccountUtil.buildAccessPatch(CHANGED, isBlocked);

            // Assert: it is in one list, and taken out of the other.
            assertThat(patch).containsEntry("permissions/" + set + "/authenticate", true)
                    .containsEntry("permissions/" + removed + "/authenticate", null);
        }
    }

    @Nested
    @DisplayName("Whether an account is shut")
    class IsBlocked {

        @ParameterizedTest(name = "given {0}, denied {1}: {2}")
        @CsvSource({"true,false,false", "true,true,true", "false,false,true", "false,true,true"})
        @DisplayName("It is, unless signing in is given and not denied")
        void signIn_decides(boolean isGiven, boolean isDenied, boolean isBlocked) {
            // Arrange: what the account itself says.
            JsonNode permissions = JSON.valueToTree(Map.of("enabledPermissions", Map.of("authenticate", isGiven),
                    "disabledPermissions", Map.of("authenticate", isDenied)));

            // Act and Assert: a denial wins.
            assertThat(StalwartAccountUtil.isBlocked(permissions)).isEqualTo(isBlocked);
        }
    }
}
