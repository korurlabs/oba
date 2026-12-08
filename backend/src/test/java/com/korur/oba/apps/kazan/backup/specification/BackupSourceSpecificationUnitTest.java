package com.korur.oba.apps.kazan.backup.specification;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyChar;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceQueryRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;

/**
 * Checks the predicates each filter builds against a mocked Criteria API: the organization first,
 * then one equality per given filter, and an escaped LIKE over name and server name.
 */
class BackupSourceSpecificationUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    private Root<BackupSource> root;
    private CriteriaQuery<?> query;
    private CriteriaBuilder cb;
    private Path<Object> organizationPath;
    private Path<Object> statusPath;
    private Path<Object> connectionPath;
    private Path<Object> systemPath;
    private Path<String> namePath;
    private Path<String> resourceNamePath;
    private Expression<String> lowerName;
    private Expression<String> lowerResourceName;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        root = mock(Root.class);
        query = mock(CriteriaQuery.class);
        cb = mock(CriteriaBuilder.class);
        organizationPath = mock(Path.class);
        statusPath = mock(Path.class);
        connectionPath = mock(Path.class);
        systemPath = mock(Path.class);
        namePath = mock(Path.class);
        resourceNamePath = mock(Path.class);
        lowerName = mock(Expression.class);
        lowerResourceName = mock(Expression.class);
        when(root.get(BackupSourceConstant.FIELD_ORGANIZATION_ID)).thenReturn(organizationPath);
        when(root.get(BackupSourceConstant.FIELD_STATUS)).thenReturn(statusPath);
        when(root.get(BackupSourceConstant.FIELD_CONNECTION_ID)).thenReturn(connectionPath);
        when(root.get(BackupSourceConstant.FIELD_SYSTEM)).thenReturn(systemPath);
        when(root.<String>get(BackupSourceConstant.FIELD_NAME)).thenReturn(namePath);
        when(root.<String>get(BackupSourceConstant.FIELD_RESOURCE_NAME)).thenReturn(resourceNamePath);
        when(cb.lower(namePath)).thenReturn(lowerName);
        when(cb.lower(resourceNamePath)).thenReturn(lowerResourceName);
    }

    @Test
    void missingOrganization_matchesNothing() {
        BackupSourceSpecification.filterBy(null, new BackupSourceQueryRequest()).toPredicate(root, query, cb);

        verify(cb).disjunction();
        verify(cb, never()).equal(eq(organizationPath), any(Object.class));
    }

    @Test
    void emptyRequest_scopesByOrganizationOnly() {
        BackupSourceSpecification.filterBy(organizationId, new BackupSourceQueryRequest()).toPredicate(root, query, cb);

        verify(cb).equal(organizationPath, organizationId);
        verify(cb, never()).like(any(), anyString(), anyChar());
        verify(cb, never()).equal(eq(statusPath), any(Object.class));
    }

    @Test
    void everyFilter_addsItsEquality() {
        UUID connectionId = UUID.randomUUID();
        BackupSourceQueryRequest request = new BackupSourceQueryRequest();
        request.setStatus(BackupSourceStatus.NEEDS_ATTENTION);
        request.setConnectionId(connectionId);
        request.setSystem(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE);

        BackupSourceSpecification.filterBy(organizationId, request).toPredicate(root, query, cb);

        verify(cb).equal(organizationPath, organizationId);
        verify(cb).equal(statusPath, BackupSourceStatus.NEEDS_ATTENTION);
        verify(cb).equal(connectionPath, connectionId);
        verify(cb).equal(systemPath, BackupSystem.AZURE_POSTGRESQL_FLEXIBLE);
    }

    @Test
    void search_matchesNameOrResourceName_lowerCasedWithLikeWildcardsEscaped() {
        BackupSourceQueryRequest request = new BackupSourceQueryRequest();
        request.setSearch("  Prod_100% ");

        BackupSourceSpecification.filterBy(organizationId, request).toPredicate(root, query, cb);

        verify(cb).like(lowerName, "%prod\\_100\\%%", BackupSourceConstant.LIKE_ESCAPE);
        verify(cb).like(lowerResourceName, "%prod\\_100\\%%", BackupSourceConstant.LIKE_ESCAPE);
    }

    @Test
    void blankSearch_addsNoLike() {
        BackupSourceQueryRequest request = new BackupSourceQueryRequest();
        request.setSearch("   ");

        BackupSourceSpecification.filterBy(organizationId, request).toPredicate(root, query, cb);

        verify(cb, never()).like(any(), anyString(), anyChar());
    }
}
