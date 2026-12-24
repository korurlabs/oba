package com.korur.oba.apps.mail.properties;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("For which organizations accounts are managed")
class MailAccountPropertiesUnitTest {

    private static final UUID ORGANIZATION = UUID.fromString("7b0a6f0e-3f0e-4a0e-9a55-1c1f1a6b2d01");

    private MailAccountProperties bind(String value) {
        return new Binder(new MapConfigurationPropertySource(Map.of("oba.mail.accounts.domains", value)))
                .bind("oba.mail.accounts", MailAccountProperties.class).get();
    }

    @Nested
    @DisplayName("Reading the setting")
    class SetDomains {

        @Test
        @DisplayName("Blank, as in every installation that does not set it, manages none")
        void blank_managesNone() {
            // Act and Assert: the default of application.properties.
            assertThat(bind("").getDomains()).isEmpty();
        }

        @Test
        @DisplayName("The mailboxes are at the domain of the addresses, or at the one named after it")
        void entries_areRead() {
            // Act: one organization of each kind.
            MailAccountProperties properties = bind(ORGANIZATION + ":Example.test, "
                    + UUID.randomUUID() + ":other.test:try.other.test");

            // Assert: both domains of each.
            assertThat(properties.findDomain(ORGANIZATION))
                    .contains(new MailAccountDomain("example.test", "example.test"));
            assertThat(properties.getDomains()).containsValue(new MailAccountDomain("other.test", "try.other.test"));
        }

        @Test
        @DisplayName("A wrong entry stops the start")
        void wrongEntry_isRefused() {
            // Act and Assert: no domain, an empty one, too much, and no organization.
            for (String entry : List.of(ORGANIZATION.toString(), ORGANIZATION + ":", ORGANIZATION + ":a:b:c",
                    "korur:a.test")) {
                assertThatThrownBy(() -> new MailAccountProperties().setDomains(List.of(entry)))
                        .isInstanceOf(IllegalArgumentException.class);
            }
        }

        @Test
        @DisplayName("Two email domains cannot share the mailboxes of one, or two people would share a mailbox")
        void sharedMailDomain_isRefused() {
            // Arrange: ayla@a.test and ayla@b.test would both be ayla@mail.test.
            List<String> entries = List.of(UUID.randomUUID() + ":a.test:mail.test",
                    UUID.randomUUID() + ":b.test:mail.test");

            // Act and Assert: refused.
            assertThatThrownBy(() -> new MailAccountProperties().setDomains(entries))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
