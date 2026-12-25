package com.korur.oba.apps.mail.properties;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

    private static final String ORGANIZATION_ID = "7b0a6f0e-3f0e-4a0e-9a55-1c1f1a6b2d01";
    private static final UUID ORGANIZATION = UUID.fromString(ORGANIZATION_ID);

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
        @DisplayName("Spaces around the colons do not matter, or a member's address would match no domain")
        void spacesAroundTheParts_areIgnored() {
            // Act: both domains with a space on each side.
            MailAccountProperties properties = bind(" " + ORGANIZATION + " : a.test : mail.test ");

            // Assert: the domains as they are in an address.
            assertThat(properties.findDomain(ORGANIZATION)).contains(new MailAccountDomain("a.test", "mail.test"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {ORGANIZATION_ID, ORGANIZATION_ID + ":", ORGANIZATION_ID + ":a:b:c",
                ORGANIZATION_ID + ":a .test", ORGANIZATION_ID + ":ayla@a.test", "korur:a.test"})
        @DisplayName("A wrong entry stops the start")
        void wrongEntry_isRefused(String entry) {
            // Act and Assert: no domain, an empty one, too much, a domain no address has, or no organization.
            assertThatThrownBy(() -> new MailAccountProperties().setDomains(List.of(entry)))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("An organization named twice stops the start, or one of its domains would be lost silently")
        void organizationNamedTwice_isRefused() {
            // Arrange: two domains for the same organization.
            List<String> entries = List.of(ORGANIZATION_ID + ":a.test", ORGANIZATION_ID + ":b.test");

            // Act and Assert: refused.
            assertThatThrownBy(() -> new MailAccountProperties().setDomains(entries))
                    .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("Two organizations with the same addresses may share their mailboxes")
        void sameDomains_areAccepted() {
            // Arrange: two organizations of one company.
            MailAccountProperties properties = new MailAccountProperties();

            // Act: name the domain for both.
            properties.setDomains(List.of(ORGANIZATION_ID + ":a.test", UUID.randomUUID() + ":a.test"));

            // Assert: both have it.
            assertThat(properties.getDomains()).hasSize(2);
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

    @Nested
    @DisplayName("Listing organizations that share a domain")
    class ListOrganizations {

        @Test
        @DisplayName("Only those with the same two domains are listed")
        void sharedDomain_listsBoth() {
            // Arrange: two share their mailboxes, a third has its own.
            UUID sister = UUID.randomUUID();
            MailAccountProperties properties = bind(ORGANIZATION + ":a.test," + sister + ":a.test,"
                    + UUID.randomUUID() + ":b.test");

            // Act and Assert: the two.
            assertThat(properties.listOrganizations(new MailAccountDomain("a.test", "a.test")))
                    .containsExactly(ORGANIZATION, sister);
        }
    }
}
