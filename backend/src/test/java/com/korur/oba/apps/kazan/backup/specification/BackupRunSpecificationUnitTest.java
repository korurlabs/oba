package com.korur.oba.apps.kazan.backup.specification;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Root;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStartedBy;
import com.korur.oba.apps.kazan.backup.enums.BackupRunStatus;

/**
 * Checks the predicates each filter of the run list builds against a mocked Criteria API.
 */
class BackupRunSpecificationUnitTest {

    private final UUID organizationId = UUID.randomUUID();

    private Root<BackupRun> root;
    private CriteriaQuery<?> query;
    private CriteriaBuilder cb;
    private Path<Object> organizationPath;
    private Path<Object> sourcePath;
    private Path<Object> startedByPath;
    private Path<Object> statusPath;
    private Path<Instant> startedAtPath;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        root = mock(Root.class);
        query = mock(CriteriaQuery.class);
        cb = mock(CriteriaBuilder.class);
        organizationPath = mock(Path.class);
        sourcePath = mock(Path.class);
        startedByPath = mock(Path.class);
        statusPath = mock(Path.class);
        startedAtPath = mock(Path.class);
        when(root.get(BackupRunConstant.FIELD_ORGANIZATION_ID)).thenReturn(organizationPath);
        when(root.get(BackupRunConstant.FIELD_SOURCE_ID)).thenReturn(sourcePath);
        when(root.get(BackupRunConstant.FIELD_STARTED_BY)).thenReturn(startedByPath);
        when(root.get(BackupRunConstant.FIELD_STATUS)).thenReturn(statusPath);
        when(root.<Instant>get(BackupRunConstant.FIELD_STARTED_AT)).thenReturn(startedAtPath);
    }

    @Test
    void missingOrganization_matchesNothing() {
        BackupRunSpecification.filterBy(null, new BackupRunQueryRequest()).toPredicate(root, query, cb);

        verify(cb).disjunction();
        verify(cb, never()).equal(eq(organizationPath), any(Object.class));
    }

    @Test
    void emptyRequest_scopesByOrganizationOnly() {
        BackupRunSpecification.filterBy(organizationId, new BackupRunQueryRequest()).toPredicate(root, query, cb);

        verify(cb).equal(organizationPath, organizationId);
        verify(cb, never()).equal(eq(sourcePath), any(Object.class));
        verify(cb, never()).greaterThanOrEqualTo(eq(startedAtPath), any(Instant.class));
        verify(cb, never()).lessThan(eq(startedAtPath), any(Instant.class));
    }

    @Test
    void everyFilter_addsItsPredicate_fromInclusiveAndToExclusive() {
        UUID sourceId = UUID.randomUUID();
        Instant from = Instant.parse("2026-12-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-05T00:00:00Z");
        BackupRunQueryRequest request = new BackupRunQueryRequest();
        request.setSourceId(sourceId);
        request.setStartedBy(BackupRunStartedBy.MANUAL);
        request.setStatus(BackupRunStatus.COMPLETED);
        request.setStartedFrom(from);
        request.setStartedTo(to);

        BackupRunSpecification.filterBy(organizationId, request).toPredicate(root, query, cb);

        verify(cb).equal(organizationPath, organizationId);
        verify(cb).equal(sourcePath, sourceId);
        verify(cb).equal(startedByPath, BackupRunStartedBy.MANUAL);
        verify(cb).equal(statusPath, BackupRunStatus.COMPLETED);
        verify(cb).greaterThanOrEqualTo(startedAtPath, from);
        verify(cb).lessThan(startedAtPath, to);
    }
}
