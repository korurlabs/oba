package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupRunConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupRunQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.mapper.BackupRunMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupRunRepository;
import com.korur.oba.apps.kazan.backup.service.BackupRunQueryService;
import com.korur.oba.apps.kazan.backup.specification.BackupRunSpecification;

/**
 * Implementation of backup run read operations.
 *
 * All methods run within a read-only transaction and read only the runs of the request's
 * organization.
 *
 * The list sorts only by the fields a client may name, so a sortBy cannot reach an attribute the
 * list does not offer, such as the organization or the source. Every sort ends with id descending,
 * so runs with equal values keep one order across pages.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BackupRunQueryServiceImpl implements BackupRunQueryService {

    private final BackupRunRepository runRepository;
    private final BackupRunMapper runMapper;

    @Override
    public Page<BackupRunResponse> listRuns(UUID organizationId, BackupRunQueryRequest query) {
        Pageable pageable = PageRequest.of(query.getPage() - 1, query.getAmount(), toSort(query));
        Page<BackupRun> page = runRepository.findAll(BackupRunSpecification.filterBy(organizationId, query), pageable);
        return page.map(runMapper::toResponse);
    }

    /**
     * The sort of a list query: the named field in the named direction, ascending when no
     * direction is given, or completion time descending when the field is missing or not offered.
     * Either way id descending breaks ties.
     */
    private static Sort toSort(BackupRunQueryRequest query) {
        Sort tiebreaker = Sort.by(Sort.Direction.DESC, BackupRunConstant.FIELD_ID);
        String property = toSortProperty(query.getSortBy());
        if (property == null) {
            return Sort.by(Sort.Direction.DESC, BackupRunConstant.FIELD_COMPLETED_AT).and(tiebreaker);
        }
        Sort.Direction direction = query.getSortDirection() == null
                ? Sort.Direction.ASC
                : Sort.Direction.fromString(query.getSortDirection());
        return Sort.by(direction, property).and(tiebreaker);
    }

    /**
     * The entity attribute a sortBy value sorts by, or null when the list does not offer the value.
     */
    private static String toSortProperty(String sortBy) {
        if (sortBy == null) {
            return null;
        }
        if (BackupRunConstant.FIELD_COMPLETED_AT.equals(sortBy)
                || BackupRunConstant.FIELD_KIND.equals(sortBy)
                || BackupRunConstant.FIELD_EXTERNAL_NAME.equals(sortBy)
                || BackupRunConstant.FIELD_SYNCED_AT.equals(sortBy)) {
            return sortBy;
        }
        return null;
    }
}
