package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.dto.request.BackupSourceQueryRequest;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.mapper.BackupSourceMapper;
import com.korur.oba.apps.kazan.backup.repository.BackupSourceRepository;
import com.korur.oba.apps.kazan.backup.service.BackupSourceQueryService;
import com.korur.oba.apps.kazan.backup.specification.BackupSourceSpecification;
import com.korur.oba.apps.kazan.backup.validator.BackupSourceValidator;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;

/**
 * Implementation of backup source read operations.
 *
 * All methods run within a read-only transaction and read only the sources of the request's
 * organization, except the ID list of the hourly sync. The names of the connections the sources
 * read through come from one query per call.
 *
 * The list sorts only by the fields a client may name, so a sortBy cannot reach an attribute the
 * list does not offer, such as the organization or the resource id. Every sort but the one by name
 * ends with name ascending then id ascending, so sources with equal values keep one order.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BackupSourceQueryServiceImpl implements BackupSourceQueryService {

    private final BackupSourceRepository sourceRepository;
    private final BackupSourceMapper sourceMapper;
    private final BackupSourceValidator sourceValidator;
    private final AzureConnectionQueryService connectionQueryService;

    @Override
    public List<BackupSourceResponse> listSources(UUID organizationId, BackupSourceQueryRequest query) {
        List<BackupSource> sources = sourceRepository.findAll(
                BackupSourceSpecification.filterBy(organizationId, query), toSort(query));
        if (sources.isEmpty()) {
            return List.of();
        }
        Set<UUID> connectionIds = new HashSet<>();
        for (BackupSource source : sources) {
            connectionIds.add(source.getConnectionId());
        }
        return sourceMapper.toResponses(sources,
                connectionQueryService.getConnectionNames(organizationId, connectionIds));
    }

    @Override
    public BackupSourceResponse getSource(UUID organizationId, UUID sourceId) {
        BackupSource source = sourceValidator.ensureSourceExists(organizationId, sourceId);
        Map<UUID, String> connectionNames =
                connectionQueryService.getConnectionNames(organizationId, List.of(source.getConnectionId()));
        return sourceMapper.toResponse(source, connectionNames.get(source.getConnectionId()));
    }

    @Override
    public List<UUID> listSourceIds() {
        return sourceRepository.findAllIds();
    }

    /**
     * The sort of a list query: the named field in the named direction, ascending when no
     * direction is given, or name ascending when the field is missing or not offered. Name then id
     * break ties.
     */
    private static Sort toSort(BackupSourceQueryRequest query) {
        Sort idTiebreaker = Sort.by(Sort.Direction.ASC, BackupSourceConstant.FIELD_ID);
        String property = toSortProperty(query.getSortBy());
        if (property == null) {
            return Sort.by(Sort.Direction.ASC, BackupSourceConstant.FIELD_NAME).and(idTiebreaker);
        }
        Sort.Direction direction = query.getSortDirection() == null
                ? Sort.Direction.ASC
                : Sort.Direction.fromString(query.getSortDirection());
        Sort sort = Sort.by(direction, property);
        if (BackupSourceConstant.FIELD_NAME.equals(property)) {
            return sort.and(idTiebreaker);
        }
        return sort.and(Sort.by(Sort.Direction.ASC, BackupSourceConstant.FIELD_NAME)).and(idTiebreaker);
    }

    /**
     * The entity attribute a sortBy value sorts by, or null when the list does not offer the value.
     */
    private static String toSortProperty(String sortBy) {
        if (sortBy == null) {
            return null;
        }
        if (BackupSourceConstant.FIELD_NAME.equals(sortBy)
                || BackupSourceConstant.FIELD_STATUS.equals(sortBy)
                || BackupSourceConstant.FIELD_LAST_BACKUP_AT.equals(sortBy)
                || BackupSourceConstant.FIELD_LAST_SYNCED_AT.equals(sortBy)
                || BackupSourceConstant.FIELD_RETENTION_DAYS.equals(sortBy)
                || BackupSourceConstant.FIELD_CREATED_AT.equals(sortBy)) {
            return sortBy;
        }
        return null;
    }
}
