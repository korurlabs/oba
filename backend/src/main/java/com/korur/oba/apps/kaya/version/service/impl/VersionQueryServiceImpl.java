package com.korur.oba.apps.kaya.version.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.kaya.render.enums.FileEncoding;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.render.service.RenderQueryService;
import com.korur.oba.apps.kaya.version.constant.VersionConstant;
import com.korur.oba.apps.kaya.version.constant.service.VersionServiceLogConstant;
import com.korur.oba.apps.kaya.version.dto.embedded.FileHistoryEntry;
import com.korur.oba.apps.kaya.version.dto.request.VersionQueryRequest;
import com.korur.oba.apps.kaya.version.dto.response.FileDiffResponse;
import com.korur.oba.apps.kaya.version.dto.response.VersionDetailResponse;
import com.korur.oba.apps.kaya.version.dto.response.VersionFileContentResponse;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.enums.FileChange;
import com.korur.oba.apps.kaya.version.helper.UnifiedDiff;
import com.korur.oba.apps.kaya.version.mapper.VersionMapper;
import com.korur.oba.apps.kaya.version.repository.VersionRepository;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;
import com.korur.oba.apps.kaya.version.specification.VersionSpecification;

/**
 * Reads versions and the files {@link RenderQueryService} renders for them, at the repository paths
 * their pack stores them.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class VersionQueryServiceImpl implements VersionQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(VersionQueryServiceImpl.class);

    private final VersionRepository versionRepository;
    private final RenderQueryService renderQueryService;
    private final PackQueryService packQueryService;
    private final KayaUserQueryService kayaUserQueryService;
    private final VersionMapper versionMapper;
    private final LoggingService loggingService;
    private final SortResolver sortResolver;

    @Override
    public Page<VersionResponse> getVersions(UUID organizationId, VersionQueryRequest request) {
        return getVersions(organizationId, request, request);
    }

    @Override
    public Page<VersionResponse> getVersions(UUID organizationId, VersionQueryRequest filter, QueryRequest page) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.LISTING_VERSIONS, organizationId, filter);
        Pageable pageable = sortResolver.toPageable(page);
        Page<Version> versions = versionRepository.findAll(VersionSpecification.filterBy(organizationId, filter), pageable);
        // The names and base numbers of the page are read once for the whole page.
        List<VersionResponse> responses = getVersionResponses(organizationId, versions.getContent());
        return new PageImpl<>(responses, versions.getPageable(), versions.getTotalElements());
    }

    @Override
    public List<VersionResponse> getVersionResponses(UUID organizationId, List<Version> versions) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.BUILDING_VERSION_RESPONSES,
                versions.size(), organizationId);
        // Who proposed each version, read for all the versions in one lookup.
        Map<UUID, String> proposerNames = kayaUserQueryService.getDisplayNames(organizationId, selectProposers(versions));
        // The number of each version's base, read for all the versions in one query.
        Map<UUID, Integer> baseVersionNumbers = findBaseVersionNumbers(organizationId, versions);
        // Put each version together with its proposer's name and its base number, in the order given.
        List<VersionResponse> responses = buildVersionResponses(versions, proposerNames, baseVersionNumbers);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.VERSION_RESPONSES_BUILT,
                responses.size(), proposerNames.size(), baseVersionNumbers.size());
        return responses;
    }

    @Override
    public VersionResponse getVersionResponse(UUID organizationId, Version version) {
        // One version is a page of one: the same lookups give the same fields as in a list.
        return getVersionResponses(organizationId, List.of(version)).getFirst();
    }

    @Override
    public Map<UUID, VersionResponse> getVersionResponsesByIds(UUID organizationId, Collection<UUID> versionIds) {
        // The versions asked for, read in one query within the organization.
        List<Version> versions = getEntitiesByIds(organizationId, versionIds);
        // Their proposers' names and base numbers, read once for all of them.
        List<VersionResponse> responses = getVersionResponses(organizationId, versions);
        // File each response under its version, so a caller finds the version of each of its rows.
        return buildResponsesByVersion(responses);
    }

    /**
     * Picks the proposer of every version, each person once, so their names are read in one lookup.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions the versions of the page
     * @return the proposers, in the order they first appear
     */
    private Set<UUID> selectProposers(List<Version> versions) {
        Set<UUID> proposers = new LinkedHashSet<>();
        // Every version has exactly one proposer.
        for (Version version : versions) {
            proposers.add(version.getProposedBy());
        }
        return proposers;
    }

    /**
     * Reads the number of every base version of the page in one query. The base is a lazy
     * relation, so reading its number row by row would load one version per row.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the versions
     * @param versions       the versions of the page
     * @return the number per base version id; empty when no version has a base
     */
    private Map<UUID, Integer> findBaseVersionNumbers(UUID organizationId, List<Version> versions) {
        Set<UUID> baseVersions = new LinkedHashSet<>();
        // Look at every version; reading the id of a lazy base loads nothing.
        for (Version version : versions) {
            // A first version has no base to note.
            if (version.getBaseVersion() != null) {
                baseVersions.add(version.getBaseVersion().getId());
            }
        }
        Map<UUID, Integer> numbers = new HashMap<>();
        // A page of first versions has no base to read.
        if (baseVersions.isEmpty()) {
            return numbers;
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.READING_BASE_NUMBERS,
                baseVersions.size(), organizationId);
        // Keep the number of every base the organization holds.
        for (Version base : versionRepository.findByOrganizationIdAndIdIn(organizationId, baseVersions)) {
            numbers.put(base.getId(), base.getNumber());
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.BASE_NUMBERS_READ,
                numbers.size(), organizationId);
        return numbers;
    }

    /**
     * Maps every version with its proposer's name and its base number.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param versions           the versions of the page
     * @param proposerNames      the display name per proposer
     * @param baseVersionNumbers the number per base version id
     * @return one response per version, in the order given
     */
    private List<VersionResponse> buildVersionResponses(List<Version> versions, Map<UUID, String> proposerNames,
                                                        Map<UUID, Integer> baseVersionNumbers) {
        List<VersionResponse> responses = new ArrayList<>();
        // Describe every version, in the order given.
        for (Version version : versions) {
            Integer baseVersionNumber = null;
            // A first version has no base and so no base number.
            if (version.getBaseVersion() != null) {
                baseVersionNumber = baseVersionNumbers.get(version.getBaseVersion().getId());
            }
            responses.add(versionMapper.toResponse(version, proposerNames.get(version.getProposedBy()), baseVersionNumber));
        }
        return responses;
    }

    /**
     * Files every version response under the id of its version.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param responses the version responses
     * @return the response per version id
     */
    private Map<UUID, VersionResponse> buildResponsesByVersion(List<VersionResponse> responses) {
        Map<UUID, VersionResponse> responsesByVersion = new HashMap<>();
        // Every response describes exactly one version.
        for (VersionResponse response : responses) {
            responsesByVersion.put(response.id(), response);
        }
        return responsesByVersion;
    }

    @Override
    public VersionDetailResponse getVersion(UUID organizationId, UUID versionId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.READING_VERSION, versionId, organizationId);
        Version version = getEntityById(organizationId, versionId);
        return versionMapper.toDetailResponse(version, versionMapper.toFileResponses(render(organizationId, version)));
    }

    @Override
    public VersionFileContentResponse getFileContent(UUID organizationId, UUID versionId, String path) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.READING_FILE, path, versionId, organizationId);
        Version version = getEntityById(organizationId, versionId);
        RenderedFile file = render(organizationId, version).stream()
                .filter(rendered -> rendered.path().equals(path))
                .findFirst()
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.DRAFT_FILE_NOT_FOUND, versionId, path);
                    return new NotFoundException(ExceptionDomainKayaError.NOT_VERSIONED_RESOURCE_FOUND,
                            Map.of(VersionConstant.FIELD_VERSION_ID, versionId.toString(), VersionConstant.FIELD_PATH, path));
                });
        if (file.content() == null) {
            return versionMapper.toFileContentResponse(versionId, file, null, null);
        }
        String text = decodeUtf8(file.content());
        return text != null
                ? versionMapper.toFileContentResponse(versionId, file, FileEncoding.UTF_8, text)
                : versionMapper.toFileContentResponse(versionId, file, FileEncoding.BASE64,
                        Base64.getEncoder().encodeToString(file.content()));
    }

    @Override
    public List<FileDiffResponse> getDiff(UUID organizationId, UUID versionId, UUID againstVersionId, String path) {
        Version version = getEntityById(organizationId, versionId);
        Version against = againstVersionId == null
                ? version.getBaseVersion()
                : getEntityById(organizationId, againstVersionId);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.DIFFING, versionId,
                against == null ? null : against.getId(), path, organizationId);

        Map<String, RenderedFile> after = byPath(render(organizationId, version));
        Map<String, RenderedFile> before = byPath(render(organizationId, against));
        Set<String> paths = new TreeSet<>(before.keySet());
        paths.addAll(after.keySet());
        if (path != null) {
            paths.retainAll(Set.of(path));
        }
        List<FileDiffResponse> diffs = new ArrayList<>();
        for (String changed : paths) {
            if (!sameFile(before.get(changed), after.get(changed))) {
                diffs.add(toDiff(changed, before.get(changed), after.get(changed)));
            }
        }
        return diffs;
    }

    @Override
    public Page<FileHistoryEntry> getFileHistory(User user, UUID organizationId, UUID versionId, String path,
                                                 QueryRequest page) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.READING_FILE_HISTORY,
                path, versionId, organizationId, user.getId());
        Version anchor = getEntityById(organizationId, versionId);
        UUID currentVersionId = packQueryService.getEntityById(organizationId, anchor.getPackId()).getCurrentVersionId();
        Pageable pageable = sortResolver.toPageable(page);
        Page<Version> versions = versionRepository.findAll(VersionSpecification.historyOf(organizationId,
                anchor.getPackId(), user.getId()), pageable);

        // The path alone, in every version of the page and its base, in one render.
        Set<UUID> renderedIds = new LinkedHashSet<>();
        for (Version version : versions.getContent()) {
            renderedIds.add(version.getId());
            if (version.getBaseVersion() != null) {
                renderedIds.add(version.getBaseVersion().getId());
            }
        }
        Map<UUID, RenderedFile> rendered = renderQueryService.renderPath(organizationId, renderedIds, path);
        Function<Version, RenderedFile> fileAt = version -> version == null ? null : rendered.get(version.getId());
        List<FileHistoryEntry> entries = new ArrayList<>();
        for (Version version : versions.getContent()) {
            RenderedFile before = fileAt.apply(version.getBaseVersion());
            RenderedFile after = fileAt.apply(version);
            if (sameFile(before, after)) {
                continue;
            }
            FileChange change = before == null ? FileChange.ADDED : after == null ? FileChange.DELETED : FileChange.MODIFIED;
            entries.add(versionMapper.toHistoryEntry(version, change, after == null ? null : after.sha256(),
                    version.getId().equals(currentVersionId)));
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.FILE_HISTORY_READ,
                entries.size(), versions.getNumberOfElements(), path, page.getPage(), anchor.getPackId());
        return new PageImpl<>(entries, pageable, versions.getTotalElements());
    }

    @Override
    public Version getEntityById(UUID organizationId, UUID versionId) {
        return versionRepository.findByIdAndOrganizationId(versionId, organizationId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, VersionServiceLogConstant.VERSION_NOT_FOUND, versionId, organizationId);
            return new NotFoundException(ExceptionDomainKayaError.NOT_VERSIONED_RESOURCE_FOUND,
                    Map.of(VersionConstant.FIELD_VERSION_ID, versionId.toString()));
        });
    }

    @Override
    public List<Version> getEntitiesByIds(UUID organizationId, Collection<UUID> versionIds) {
        if (versionIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, Version> found = versionRepository.findByOrganizationIdAndIdIn(organizationId, versionIds).stream()
                .collect(Collectors.toMap(Version::getId, Function.identity()));
        return versionIds.stream().distinct().map(found::get).filter(Objects::nonNull).toList();
    }

    @Override
    public List<Version> getEntitiesOfPack(UUID organizationId, UUID packId) {
        return versionRepository.findByOrganizationIdAndPackIdOrderByNumberAsc(organizationId, packId);
    }

    @Override
    public List<RenderedFile> render(UUID organizationId, Version version) {
        if (version == null) {
            return List.of();
        }
        return renderQueryService.render(organizationId, version.getId());
    }

    private FileDiffResponse toDiff(String path, RenderedFile before, RenderedFile after) {
        FileChange change = before == null
                ? FileChange.ADDED
                : after == null ? FileChange.DELETED : FileChange.MODIFIED;
        boolean link = isLink(before) || isLink(after);
        String oldText = text(before);
        String newText = text(after);
        boolean binary = (hasContent(before) && oldText == null) || (hasContent(after) && newText == null);
        // A link has a target, not lines; the response carries both targets instead.
        String unifiedDiff = link || binary ? null : UnifiedDiff.diff(path, oldText, newText);
        return versionMapper.toDiffResponse(path, change, before, after, binary, unifiedDiff);
    }

    private static Map<String, RenderedFile> byPath(List<RenderedFile> files) {
        return files.stream().collect(Collectors.toMap(RenderedFile::path, Function.identity()));
    }

    private static boolean sameFile(RenderedFile before, RenderedFile after) {
        if (before == null || after == null) {
            return before == after;
        }
        return before.mode() == after.mode() && Objects.equals(before.sha256(), after.sha256())
                && Objects.equals(before.symlinkTarget(), after.symlinkTarget());
    }

    private static boolean isLink(RenderedFile file) {
        return file != null && file.mode() == FileMode.SYMLINK;
    }

    private static boolean hasContent(RenderedFile file) {
        return file != null && file.content() != null;
    }

    /** The file's text; null when it is absent, a link, or bytes that are not valid UTF-8. */
    private static String text(RenderedFile file) {
        return hasContent(file) ? decodeUtf8(file.content()) : null;
    }

    private static String decodeUtf8(byte[] content) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException e) {
            // rule-10-no-op -- reason: binary content is a valid file; it is sent as BASE64 or marked binary instead.
            return null;
        }
    }
}
