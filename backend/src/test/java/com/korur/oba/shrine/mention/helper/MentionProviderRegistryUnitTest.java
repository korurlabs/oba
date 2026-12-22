package com.korur.oba.shrine.mention.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.provider.MentionProvider;

@ExtendWith(MockitoExtension.class)
@DisplayName("Mention provider registry")
class MentionProviderRegistryUnitTest {

    @Mock
    private LoggingService loggingService;

    @Nested
    @DisplayName("Registering the mention providers at startup")
    class Constructor {

        @Test
        @DisplayName("The application starts when every mention type has exactly one provider")
        void oneProviderPerType_starts() {
            // Arrange
            List<MentionProvider> providers = aProviderForEveryType();

            // Act and Assert
            assertThatCode(() -> new MentionProviderRegistry(providers, loggingService)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("The application refuses to start while a mention type has no provider, and names the type")
        void typeWithoutProvider_failsNamingTheType() {
            // Arrange
            List<MentionProvider> providers = new ArrayList<>();

            // Act and Assert
            assertThatThrownBy(() -> new MentionProviderRegistry(providers, loggingService))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(MentionEntityType.USER.name())
                    .hasMessageContaining(MentionEntityType.COMPLIANCE_POLICY.name())
                    .hasMessageContaining(MentionEntityType.RELATION.name())
                    .hasMessageContaining(MentionEntityType.DOCUMENT.name())
                    .hasMessageContaining(MentionEntityType.KALKAN_PAGE.name());
        }

        @Test
        @DisplayName("The application refuses to start while the compliance policy type has no provider, and names it")
        void compliancePolicyWithoutProvider_failsNamingIt() {
            // Arrange: a provider for every type but the compliance policy.
            List<MentionProvider> providers = new ArrayList<>();
            providers.add(aProviderFor(MentionEntityType.USER));
            providers.add(aProviderFor(MentionEntityType.TICKET));
            providers.add(aProviderFor(MentionEntityType.RELATION));
            providers.add(aProviderFor(MentionEntityType.DOCUMENT));
            providers.add(aProviderFor(MentionEntityType.KALKAN_PAGE));

            // Act and Assert
            assertThatThrownBy(() -> new MentionProviderRegistry(providers, loggingService))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(MentionEntityType.COMPLIANCE_POLICY.name())
                    .hasMessageNotContaining(MentionEntityType.USER.name())
                    .hasMessageNotContaining(MentionEntityType.TICKET.name())
                    .hasMessageNotContaining(MentionEntityType.RELATION.name())
                    .hasMessageNotContaining(MentionEntityType.DOCUMENT.name())
                    .hasMessageNotContaining(MentionEntityType.KALKAN_PAGE.name());
        }

        @Test
        @DisplayName("The application refuses to start with only a user provider, and names the ticket type")
        void onlyUserProvider_failsNamingTicket() {
            // Arrange: the user provider alone, so the ticket type has no provider.
            List<MentionProvider> providers = new ArrayList<>();
            providers.add(aProviderFor(MentionEntityType.USER));

            // Act and Assert
            assertThatThrownBy(() -> new MentionProviderRegistry(providers, loggingService))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(MentionEntityType.TICKET.name())
                    .hasMessageNotContaining(MentionEntityType.USER.name());
        }

        @Test
        @DisplayName("The application refuses to start while the relation type has no provider, and names it")
        void relationWithoutProvider_failsNamingRelation() {
            // Arrange: a provider for every type but the relation.
            List<MentionProvider> providers = new ArrayList<>();
            providers.add(aProviderFor(MentionEntityType.USER));
            providers.add(aProviderFor(MentionEntityType.TICKET));
            providers.add(aProviderFor(MentionEntityType.COMPLIANCE_POLICY));
            providers.add(aProviderFor(MentionEntityType.DOCUMENT));
            providers.add(aProviderFor(MentionEntityType.KALKAN_PAGE));

            // Act and Assert
            assertThatThrownBy(() -> new MentionProviderRegistry(providers, loggingService))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(MentionEntityType.RELATION.name())
                    .hasMessageNotContaining(MentionEntityType.USER.name())
                    .hasMessageNotContaining(MentionEntityType.TICKET.name())
                    .hasMessageNotContaining(MentionEntityType.COMPLIANCE_POLICY.name())
                    .hasMessageNotContaining(MentionEntityType.DOCUMENT.name())
                    .hasMessageNotContaining(MentionEntityType.KALKAN_PAGE.name());
        }

        @Test
        @DisplayName("The application refuses to start while the document type has no provider, and names it")
        void documentWithoutProvider_failsNamingIt() {
            // Arrange: a provider for every type but the document.
            List<MentionProvider> providers = new ArrayList<>();
            providers.add(aProviderFor(MentionEntityType.USER));
            providers.add(aProviderFor(MentionEntityType.TICKET));
            providers.add(aProviderFor(MentionEntityType.COMPLIANCE_POLICY));
            providers.add(aProviderFor(MentionEntityType.RELATION));
            providers.add(aProviderFor(MentionEntityType.KALKAN_PAGE));

            // Act and Assert
            assertThatThrownBy(() -> new MentionProviderRegistry(providers, loggingService))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(MentionEntityType.DOCUMENT.name())
                    .hasMessageNotContaining(MentionEntityType.USER.name())
                    .hasMessageNotContaining(MentionEntityType.TICKET.name())
                    .hasMessageNotContaining(MentionEntityType.COMPLIANCE_POLICY.name())
                    .hasMessageNotContaining(MentionEntityType.RELATION.name())
                    .hasMessageNotContaining(MentionEntityType.KALKAN_PAGE.name());
        }

        @Test
        @DisplayName("The application refuses to start while the Kalkan page type has no provider, and names it")
        void kalkanPageWithoutProvider_failsNamingIt() {
            // Arrange: a provider for every type but the Kalkan page.
            List<MentionProvider> providers = new ArrayList<>();
            providers.add(aProviderFor(MentionEntityType.USER));
            providers.add(aProviderFor(MentionEntityType.TICKET));
            providers.add(aProviderFor(MentionEntityType.COMPLIANCE_POLICY));
            providers.add(aProviderFor(MentionEntityType.RELATION));
            providers.add(aProviderFor(MentionEntityType.DOCUMENT));

            // Act and Assert
            assertThatThrownBy(() -> new MentionProviderRegistry(providers, loggingService))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(MentionEntityType.KALKAN_PAGE.name())
                    .hasMessageNotContaining(MentionEntityType.USER.name())
                    .hasMessageNotContaining(MentionEntityType.TICKET.name())
                    .hasMessageNotContaining(MentionEntityType.COMPLIANCE_POLICY.name())
                    .hasMessageNotContaining(MentionEntityType.RELATION.name())
                    .hasMessageNotContaining(MentionEntityType.DOCUMENT.name());
        }

        @Test
        @DisplayName("The application refuses to start when two providers serve one type, and names the type and both providers")
        void twoProvidersForOneType_failsNamingTypeAndBoth() {
            // Arrange
            List<MentionProvider> providers = new ArrayList<>();
            providers.add(new FixedTypeProvider(MentionEntityType.USER));
            providers.add(new AlternativeTypeProvider(MentionEntityType.USER));

            // Act and Assert
            assertThatThrownBy(() -> new MentionProviderRegistry(providers, loggingService))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(MentionEntityType.USER.name())
                    .hasMessageContaining(FixedTypeProvider.class.getName())
                    .hasMessageContaining(AlternativeTypeProvider.class.getName());
        }
    }

    @Nested
    @DisplayName("Finding the provider of a mention type")
    class FindProvider {

        @ParameterizedTest
        @EnumSource(MentionEntityType.class)
        @DisplayName("Each mention type gets the provider registered for it")
        void everyType_returnsItsOwnProvider(MentionEntityType type) {
            // Arrange
            List<MentionProvider> providers = aProviderForEveryType();
            MentionProviderRegistry registry = new MentionProviderRegistry(providers, loggingService);
            MentionProvider expectedProvider = selectProviderOfType(providers, type);

            // Act
            MentionProvider foundProvider = registry.findProvider(type);

            // Assert
            assertThat(foundProvider).isSameAs(expectedProvider);
        }
    }

    private static MentionProvider aProviderFor(MentionEntityType type) {
        return new FixedTypeProvider(type);
    }

    private static List<MentionProvider> aProviderForEveryType() {
        List<MentionProvider> providers = new ArrayList<>();
        for (MentionEntityType type : MentionEntityType.values()) {
            providers.add(aProviderFor(type));
        }
        return providers;
    }

    private static MentionProvider selectProviderOfType(List<MentionProvider> providers, MentionEntityType type) {
        for (MentionProvider provider : providers) {
            if (provider.type() == type) {
                return provider;
            }
        }
        throw new IllegalStateException("No provider in the fixture for " + type);
    }

    /**
     * Serves one fixed mention type and reads nothing, so only the registry's wiring rules are under test.
     */
    private static class FixedTypeProvider implements MentionProvider {

        private final MentionEntityType type;

        private FixedTypeProvider(MentionEntityType type) {
            this.type = type;
        }

        @Override
        public MentionEntityType type() {
            return type;
        }

        @Override
        public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
            return List.of();
        }

        @Override
        public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
            return Map.of();
        }

        @Override
        public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
            return Set.of();
        }
    }

    /**
     * A second provider class for the same fixed type, so a duplicate registration involves two distinct classes.
     */
    private static final class AlternativeTypeProvider extends FixedTypeProvider {

        private AlternativeTypeProvider(MentionEntityType type) {
            super(type);
        }
    }
}
