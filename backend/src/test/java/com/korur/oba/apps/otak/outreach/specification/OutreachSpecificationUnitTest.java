package com.korur.oba.apps.otak.outreach.specification;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2. Third-party
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.OutreachConstant;
import com.korur.oba.apps.otak.outreach.dto.request.OutreachQueryRequest;
import com.korur.oba.apps.otak.outreach.entity.Outreach;
import com.korur.oba.apps.otak.outreach.enums.OutreachPurpose;

@ExtendWith(MockitoExtension.class)
class OutreachSpecificationUnitTest {

    @Mock
    private Root<Outreach> root;

    @Mock
    private CriteriaQuery<?> query;

    @Mock
    private CriteriaBuilder cb;

    @Mock
    private Path<Object> path;

    @Mock
    private Predicate predicate;

    private void stubCriteria() {
        when(root.get(any(String.class))).thenReturn(path);
        when(cb.equal(any(), any(Object.class))).thenReturn(predicate);
        when(cb.conjunction()).thenReturn(predicate);
    }

    @Test
    void filterBy_purpose_comparesThePurposeColumn() {
        // Arrange
        stubCriteria();
        OutreachQueryRequest request = new OutreachQueryRequest();
        request.setPurpose(OutreachPurpose.TEST);

        // Act
        OutreachSpecification.filterBy(UUID.randomUUID(), request).toPredicate(root, query, cb);

        // Assert
        verify(root).get(OutreachConstant.FIELD_PURPOSE);
        verify(cb).equal(path, OutreachPurpose.TEST);
    }

    @Test
    void filterBy_nullPurpose_addsNoPurposePredicate() {
        // Arrange
        stubCriteria();

        // Act
        OutreachSpecification.filterBy(UUID.randomUUID(), new OutreachQueryRequest()).toPredicate(root, query, cb);

        // Assert
        verify(root, never()).get(OutreachConstant.FIELD_PURPOSE);
        verify(cb, never()).equal(any(), eq(OutreachPurpose.REAL));
    }
}
