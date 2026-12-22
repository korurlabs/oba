package com.korur.oba.apps.kazan.compliance.specification;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.data.jpa.domain.Specification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyQueryRequest;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;

/**
 * Purpose:
 * Pins the policy list specification: every list is scoped to the organization, the key filter compares the
 * stored, upper-case form of the key the client sent, and the owner filter compares the owner id.
 *
 * Bigger picture:
 * The register of one organization must never show another organization's policies, and a key typed in lower
 * case or with stray spaces must still find its policy. The test captures the predicate the specification builds
 * from a mocked Criteria API.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-19
 */
class CompliancePolicySpecificationUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    private Root<CompliancePolicy> root;
    private CriteriaQuery<?> query;
    private CriteriaBuilder cb;
    private Path<Object> organizationPath;
    private Path<Object> keyPath;
    private Predicate organizationPredicate;
    private Predicate keyPredicate;
    private Predicate matchAll;
    private Predicate combined;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        root = mock(Root.class);
        query = mock(CriteriaQuery.class);
        cb = mock(CriteriaBuilder.class);
        organizationPath = mock(Path.class);
        keyPath = mock(Path.class);
        organizationPredicate = mock(Predicate.class);
        keyPredicate = mock(Predicate.class);
        matchAll = mock(Predicate.class);
        combined = mock(Predicate.class);
        when(root.get(CompliancePolicyConstant.FIELD_ORGANIZATION_ID)).thenReturn(organizationPath);
        when(root.get(CompliancePolicyConstant.FIELD_KEY)).thenReturn(keyPath);
        when(cb.equal(organizationPath, organizationId)).thenReturn(organizationPredicate);
        when(cb.equal(keyPath, "KPOL-07")).thenReturn(keyPredicate);
        when(cb.conjunction()).thenReturn(matchAll);
        when(cb.and(any(Predicate.class), any(Predicate.class))).thenReturn(combined);
    }

    @Nested
    @DisplayName("Building the policy list filter")
    class FilterBy {

        @Test
        @DisplayName("A null request keeps only the organization filter")
        void nullRequest_keepsOnlyTheOrganization() {
            // Arrange: no query request at all.
            Specification<CompliancePolicy> specification =
                    CompliancePolicySpecification.filterBy(organizationId, null);

            // Act: the specification is turned into a predicate.
            Predicate predicate = specification.toPredicate(root, query, cb);

            // Assert: the organization predicate is returned alone.
            assertThat(predicate).isSameAs(organizationPredicate);
        }

        @Test
        @DisplayName("An empty request scopes to the organization and compares no key")
        void emptyRequest_scopesToTheOrganizationOnly() {
            // Arrange: a request without any filter.
            CompliancePolicyQueryRequest request = new CompliancePolicyQueryRequest();

            // Act: the specification is turned into a predicate.
            CompliancePolicySpecification.filterBy(organizationId, request).toPredicate(root, query, cb);

            // Assert: the organization is compared and the key is not.
            verify(cb).equal(organizationPath, organizationId);
            verify(cb, never()).equal(any(Path.class), any(String.class));
        }

        @Test
        @DisplayName("A key filter compares the stripped, upper-case key, so a key typed in lower case finds its policy")
        void keyFilter_comparesTheUpperCaseKey() {
            // Arrange: a key typed in lower case with surrounding spaces.
            CompliancePolicyQueryRequest request = new CompliancePolicyQueryRequest();
            request.setKey("  kpol-07 ");

            // Act: the specification is turned into a predicate.
            CompliancePolicySpecification.filterBy(organizationId, request).toPredicate(root, query, cb);

            // Assert: the stored form of the key is compared, within the organization.
            verify(cb).equal(organizationPath, organizationId);
            verify(cb).equal(keyPath, "KPOL-07");
        }

        @Test
        @DisplayName("An owner filter compares the owner id within the organization, so an owner lists only their policies")
        @SuppressWarnings("unchecked")
        void ownerFilter_comparesTheOwnerId() {
            // Arrange: a request for the policies of one member.
            UUID ownerId = UUID.randomUUID();
            Path<Object> ownerPath = mock(Path.class);
            when(root.get(CompliancePolicyConstant.FIELD_OWNER_ID)).thenReturn(ownerPath);
            CompliancePolicyQueryRequest request = new CompliancePolicyQueryRequest();
            request.setOwnerId(ownerId);

            // Act: the specification is turned into a predicate.
            CompliancePolicySpecification.filterBy(organizationId, request).toPredicate(root, query, cb);

            // Assert: the owner id is compared, within the organization.
            verify(cb).equal(organizationPath, organizationId);
            verify(cb).equal(ownerPath, ownerId);
        }

        @Test
        @DisplayName("A search with wildcards is escaped, so a percent sign, an underscore and a backslash match literally")
        @SuppressWarnings("unchecked")
        void searchWithWildcards_escapesThemSoTheyMatchLiterally() {
            // Arrange: a search text holding every character LIKE reads specially.
            Path<Object> titlePath = mock(Path.class);
            Expression<String> lowerKey = mock(Expression.class);
            Expression<String> lowerTitle = mock(Expression.class);
            when(root.get(CompliancePolicyConstant.FIELD_TITLE)).thenReturn(titlePath);
            when(cb.lower(any())).thenReturn(lowerKey, lowerTitle);
            when(cb.or(any(Predicate.class), any(Predicate.class))).thenReturn(combined);
            CompliancePolicyQueryRequest request = new CompliancePolicyQueryRequest();
            request.setSearch("50%_a\\b");

            // Act: the specification is turned into a predicate.
            CompliancePolicySpecification.filterBy(organizationId, request).toPredicate(root, query, cb);

            // Assert: the lower-cased key and title are both compared to the escaped pattern with the escape character.
            verify(cb).like(lowerKey, "%50\\%\\_a\\\\b%", '\\');
            verify(cb).like(lowerTitle, "%50\\%\\_a\\\\b%", '\\');
        }

        @Test
        @DisplayName("A blank search adds no LIKE condition, so it does not narrow the list")
        void blankSearch_addsNoLike() {
            // Arrange: a request whose search holds only spaces.
            CompliancePolicyQueryRequest request = new CompliancePolicyQueryRequest();
            request.setSearch("   ");

            // Act: the specification is turned into a predicate.
            CompliancePolicySpecification.filterBy(organizationId, request).toPredicate(root, query, cb);

            // Assert: no LIKE was built.
            verify(cb, never()).like(any(Expression.class), any(String.class), any(char.class));
        }
    }
}
