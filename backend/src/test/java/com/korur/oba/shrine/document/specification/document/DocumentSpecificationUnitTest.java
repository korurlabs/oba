package com.korur.oba.shrine.document.specification.document;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyChar;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.springframework.data.jpa.domain.Specification;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.dto.request.document.DocumentQueryRequest;
import com.korur.oba.shrine.document.entity.document.Document;

/**
 * Checks the shape of the criteria each document filter builds against a mocked Criteria API:
 * no PostgreSQL runs here, so the tests prove which conditions are joined, not which rows match.
 */
class DocumentSpecificationUnitTest {

    private Root<Document> root;
    private CriteriaQuery<?> query;
    private CriteriaBuilder cb;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        root = mock(Root.class, RETURNS_DEEP_STUBS);
        query = mock(CriteriaQuery.class);
        cb = mock(CriteriaBuilder.class);
    }

    private void apply(Specification<Document> specification) {
        specification.toPredicate(root, query, cb);
    }

    @Nested
    @DisplayName("search the documents of one organization by title")
    class SearchByTitle {

        @Test
        @DisplayName("The search text is escaped so a percent sign, underscore or backslash is matched literally")
        void searchByTitle_escapesTheLikeWildcards() {
            // Arrange
            UUID organizationId = UUID.randomUUID();

            // Act
            apply(DocumentSpecification.searchByTitle(organizationId, " 100%_\\ "));

            // Assert
            verify(cb).like(any(), eq("%100\\%\\_\\\\%"), eq('\\'));
        }

        @Test
        @DisplayName("The title match ignores case")
        void searchByTitle_lowerCasesTheSearchText() {
            // Arrange
            UUID organizationId = UUID.randomUUID();

            // Act
            apply(DocumentSpecification.searchByTitle(organizationId, "Contract"));

            // Assert
            verify(cb).lower(root.get("title"));
            verify(cb).like(any(), eq("%contract%"), eq('\\'));
        }

        @Test
        @DisplayName("Only documents of the given organization match")
        void searchByTitle_filtersOnTheOrganization() {
            // Arrange
            UUID organizationId = UUID.randomUUID();

            // Act
            apply(DocumentSpecification.searchByTitle(organizationId, "contract"));

            // Assert
            verify(cb).equal(root.get("organizationId"), organizationId);
        }

        @Test
        @DisplayName("A blank search adds no title condition but keeps the organization filter")
        void searchByTitle_blankSearch_addsNoLike() {
            // Arrange
            UUID organizationId = UUID.randomUUID();

            // Act
            apply(DocumentSpecification.searchByTitle(organizationId, "   "));

            // Assert
            verify(cb, never()).like(any(), anyString(), anyChar());
            verify(cb).equal(root.get("organizationId"), organizationId);
        }
    }

    @Nested
    @DisplayName("find documents by id within one organization")
    class HasIdIn {

        @Test
        @DisplayName("The lookup is restricted to the organization and to the given ids")
        void hasIdIn_filtersOnTheOrganizationAndIds() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            List<UUID> documentIds = List.of(UUID.randomUUID(), UUID.randomUUID());

            // Act
            apply(DocumentSpecification.hasIdIn(organizationId, documentIds));

            // Assert
            verify(cb).equal(root.get("organizationId"), organizationId);
            verify(root.get("id")).in(documentIds);
        }

        @Test
        @DisplayName("A lookup of no documents matches nothing and still holds the organization filter")
        void hasIdIn_emptyIds_matchNothing() {
            // Arrange
            UUID organizationId = UUID.randomUUID();

            // Act
            apply(DocumentSpecification.hasIdIn(organizationId, List.of()));

            // Assert
            verify(cb).disjunction();
            verify(cb).equal(root.get("organizationId"), organizationId);
        }
    }

    @Nested
    @DisplayName("filter the document list")
    class FilterBy {

        @Test
        @DisplayName("The list search escapes the LIKE wildcards as well")
        void filterBy_search_escapesTheLikeWildcards() {
            // Arrange
            DocumentQueryRequest request = new DocumentQueryRequest();
            request.setSearch(" 100%_\\ ");

            // Act
            apply(DocumentSpecification.filterBy(UUID.randomUUID(), request));

            // Assert
            verify(cb).like(any(), eq("%100\\%\\_\\\\%"), eq('\\'));
        }
    }
}
