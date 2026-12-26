package com.korur.oba.apps.mail.util;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@DisplayName("Naming mail accounts")
class MailAccountUtilUnitTest {

    @Nested
    @DisplayName("Reading the part before the @")
    class ReadLocalPart {

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({"ayla.demir@example.test,ayla.demir", "'\"a@b\"@example.test','\"a@b\"'"})
        @DisplayName("Everything before the last @ is the name")
        void address_givesTheName(String mailbox, String localPart) {
            // Act and Assert: the name within the domain.
            assertThat(MailAccountUtil.readLocalPart(Optional.of(mailbox))).isEqualTo(localPart);
        }

        @Test
        @DisplayName("Without a mailbox it is empty")
        void noMailbox_isEmpty() {
            // Act and Assert: no name.
            assertThat(MailAccountUtil.readLocalPart(Optional.empty())).isEmpty();
        }
    }

    @Nested
    @DisplayName("Naming the person")
    class BuildDisplayName {

        @ParameterizedTest(name = "{0} {1}: {2}")
        @CsvSource({"Ayla,Demir,Ayla Demir", "Ayla,,Ayla", ",Demir,Demir", ",,ayla"})
        @DisplayName("The names that are there count, and the address when there is none")
        void names_areJoined(String firstName, String lastName, String displayName) {
            // Arrange: a profile with these names.
            User user = User.builder().profile(UserProfile.builder().firstName(firstName).lastName(lastName).build())
                    .build();

            // Act and Assert: never empty.
            assertThat(MailAccountUtil.buildDisplayName(user, "ayla")).isEqualTo(displayName);
        }

        @Test
        @DisplayName("A user without a profile is named by the address")
        void noProfile_usesTheAddress() {
            // Arrange: the database gives no profile when all of its columns are empty.
            User user = User.builder().profile(null).build();

            // Act and Assert: the account still gets a name.
            assertThat(MailAccountUtil.buildDisplayName(user, "ayla")).isEqualTo("ayla");
        }
    }
}
