package com.korur.oba.apps.kazan.backup.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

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
import com.korur.oba.connect.azure.dto.response.AzureConnectionResponse;
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;

/**
 * Implementation of backup source read operations.
 *
 * All methods run within a read-only transaction and read only the sources of the request's
 * organization, except the ID list of the hourly sync. The connection names come from one read of
 * the organization's connections per call.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BackupSourceQueryServiceImpl implements BackupSourceQueryService {

    private static final Sort LIST_SORT = Sort.by(BackupSourceConstant.FIELD_NAME);

    private final BackupSourceRepository sourceRepository;
    private final BackupSourceMapper sourceMapper;
    private final BackupSourceValidator sourceValidator;
    private final AzureConnectionQueryService connectionQueryService;

    @Override
    public List<BackupSourceResponse> listSources(UUID organizationId, BackupSourceQueryRequest query) {
        List<BackupSource> sources = sourceRepository.findAll(
                BackupSourceSpecification.filterBy(organizationId, query), LIST_SORT);
        if (sources.isEmpty()) {
            return List.of();
        }
        return sourceMapper.toResponses(sources, connectionNames(organizationId));
    }

    @Override
    public BackupSourceResponse getSource(UUID organizationId, UUID sourceId) {
        BackupSource source = sourceValidator.ensureSourceExists(organizationId, sourceId);
        return sourceMapper.toResponse(source, connectionNames(organizationId).get(source.getConnectionId()));
    }

    @Override
    public List<UUID> listSourceIds() {
        return sourceRepository.findAllIds();
    }

    /**
     * The names of the organization's connections by ID.
     */
    private Map<UUID, String> connectionNames(UUID organizationId) {
        return connectionQueryService.listConnections(organizationId).stream()
                .collect(Collectors.toMap(AzureConnectionResponse::id, AzureConnectionResponse::name));
    }
}
