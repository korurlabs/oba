package com.korur.oba.apps.kaya.release.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

// 2. Third-party

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.kaya.pack.dto.response.PackResponse;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.release.dto.response.EffectiveItemResponse;
import com.korur.oba.apps.kaya.release.dto.response.EffectiveOverrideResponse;
import com.korur.oba.apps.kaya.release.dto.response.ReleaseResponse;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.release.entity.RepositoryPack;
import com.korur.oba.apps.kaya.release.enums.ItemLock;
import com.korur.oba.apps.kaya.release.enums.OverrideStatus;
import com.korur.oba.apps.kaya.release.helper.Composer;
import com.korur.oba.apps.kaya.release.mapper.ReleaseMapper;
import com.korur.oba.apps.kaya.release.repository.ReleaseRepository;
import com.korur.oba.apps.kaya.release.repository.RepositoryPackRepository;
import com.korur.oba.apps.kaya.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.validation.dto.embedded.Violation;
import com.korur.oba.apps.kaya.validation.enums.ViolationRule;
import com.korur.oba.apps.kaya.validation.service.ValidationQueryService;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.entity.ItemOverride;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.enums.VersionSource;
import com.korur.oba.apps.kaya.version.enums.VersionStatus;
import com.korur.oba.apps.kaya.version.service.ItemOverrideQueryService;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;
import com.korur.oba.dojo.dto.SortResolver;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReleaseQueryServiceImplUnitTest {

    private static final UUID ORGANIZATION = UUID.randomUUID();
    private static final String RULE = ".agents/rules/kagi/a.md";

    @Mock
    private ReleaseRepository releaseRepository;
    @Mock
    private RepositoryPackRepository repositoryPackRepository;
    @Mock
    private Composer composer;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private ValidationQueryService validationQueryService;
    @Mock
    private VersionQueryService versionQueryService;
    @Mock
    private ItemOverrideQueryService itemOverrideQueryService;
    @Mock
    private ReleaseMapper releaseMapper;
    @Mock
    private LoggingService loggingService;

    private ReleaseQueryServiceImpl service;
    private final List<Pack> packs = new ArrayList<>();

    @BeforeEach
    void setUp() {
        service = new ReleaseQueryServiceImpl(releaseRepository, repositoryPackRepository, composer, repositoryQueryService,
                packQueryService, validationQueryService, versionQueryService, itemOverrideQueryService, releaseMapper,
                loggingService, new SortResolver(new LoggingService()));
        when(packQueryService.getChain(eq(ORGANIZATION), any()))
                .thenAnswer(invocation -> chainOf(invocation.getArgument(1)));
        when(packQueryService.getEntitiesByIds(eq(ORGANIZATION), anyCollection()))
                .thenAnswer(invocation -> packs.stream().filter(pack -> invocation.<Collection<UUID>>getArgument(1)
                        .contains(pack.getId())).toList());
        when(releaseMapper.toEffectiveItem(anyString(), any(), any(), any(), any(Boolean.class), any(), any()))
                .thenAnswer(invocation -> new EffectiveItemResponse(invocation.getArgument(0), invocation.getArgument(1),
                        invocation.getArgument(2), invocation.getArgument(3), invocation.getArgument(4),
                        invocation.getArgument(5), invocation.getArgument(6)));
        when(releaseMapper.toEffectiveOverride(any(), any(), any(), any(), any(), any()))
                .thenAnswer(invocation -> new EffectiveOverrideResponse(invocation.getArgument(0),
                        invocation.getArgument(1), invocation.getArgument(2), invocation.getArgument(3),
                        invocation.getArgument(4), invocation.getArgument(5)));
    }

    private ItemOverride override(Pack child, String path, Pack base) {
        return ItemOverride.builder().organizationId(ORGANIZATION).versionId(child.getCurrentVersionId()).path(path)
                .basePackId(base.getId()).baseVersionId(base.getCurrentVersionId()).build();
    }

    private List<Pack> chainOf(UUID packId) {
        List<Pack> chain = new ArrayList<>();
        UUID next = packId;
        while (next != null) {
            UUID id = next;
            Pack found = packs.stream().filter(candidate -> candidate.getId().equals(id)).findFirst().orElseThrow();
            chain.add(0, found);
            next = found.getParentPackId();
        }
        return chain;
    }

    private Pack pack(String name, Pack parent, boolean required, List<String> paths) {
        UUID packId = UUID.randomUUID();
        Version version = Version.builder().id(UUID.randomUUID()).organizationId(ORGANIZATION).packId(packId).build();
        List<RenderedFile> files = paths.stream()
                .map(path -> new RenderedFile(path, FileMode.FILE, null, new byte[0], null, UUID.randomUUID(), null))
                .toList();
        when(versionQueryService.getEntityById(ORGANIZATION, version.getId())).thenReturn(version);
        when(versionQueryService.render(ORGANIZATION, version)).thenReturn(files);
        Pack pack = Pack.builder().id(packId).organizationId(ORGANIZATION).name(name)
                .parentPackId(parent == null ? null : parent.getId()).currentVersionId(version.getId()).build();
        pack.setRequired(required);
        packs.add(pack);
        when(packQueryService.getEntityById(ORGANIZATION, pack.getId())).thenReturn(pack);
        return pack;
    }

    @Test
    void getRuleScopeViolations_packMountedInTwoFolders_isCheckedAgainstBoth() {
        // Arrange
        Pack kagi = pack("kagi", null, false, List.of());
        when(repositoryPackRepository.findRootPathsByPackId(kagi.getId())).thenReturn(List.of("projects/kagi", "services/kagi"));
        byte[] content = "---\npaths: [\"projects/kagi/**\"]\n---\nKagi\n".getBytes(StandardCharsets.UTF_8);

        // Act
        List<Violation> violations = service.getRuleScopeViolations(ORGANIZATION, kagi.getId(), RULE, FileMode.FILE, content);

        // Assert
        assertEquals(1, violations.size());
        assertEquals(ViolationRule.MOUNT_RULE_SCOPE, violations.get(0).rule());
        assertEquals(RULE, violations.get(0).path());
        assertEquals("services/kagi", violations.get(0).rootPath());
    }

    @Test
    void getRuleScopeViolations_packMountedNowhere_isNoViolation() {
        // Arrange
        Pack kagi = pack("kagi", null, false, List.of());
        when(repositoryPackRepository.findRootPathsByPackId(kagi.getId())).thenReturn(List.of());

        // Act
        List<Violation> violations = service.getRuleScopeViolations(ORGANIZATION, kagi.getId(), RULE, FileMode.FILE,
                "# Always\n".getBytes(StandardCharsets.UTF_8));

        // Assert
        assertTrue(violations.isEmpty());
    }

    @Test
    void getLockViolations_itemOfARequiredOrGuardrailAncestor_isLockedAndAnUnlockedItemIsNot() {
        // Arrange
        Pack org = pack("org", null, true, List.of(".agents/rules/core.md", ".agents/skills/kazan/SKILL.md"));
        Pack village = pack("village", org, false, List.of(".agents/rules/guardrails/no-push.md", ".agents/rules/village.md"));
        Pack kagi = pack("kagi", village, false, List.of());

        // Act
        List<Violation> violations = service.getLockViolations(ORGANIZATION, kagi.getId(), List.of(".agents/rules/core.md",
                ".agents/skills/kazan/extra.md", ".agents/rules/guardrails/no-push.md", ".agents/rules/village.md"));

        // Assert
        assertEquals(List.of(".agents/rules/core.md", ".agents/skills/kazan/", ".agents/rules/guardrails/no-push.md"),
                violations.stream().map(Violation::path).toList());
        assertTrue(violations.stream().allMatch(violation -> violation.rule() == ViolationRule.OVERRIDE_LOCKED));
        assertEquals(List.of(org.getId(), kagi.getId()), violations.get(0).ownerIds());
        assertEquals(List.of(village.getId(), kagi.getId()), violations.get(2).ownerIds());
    }

    @Test
    void getLockedOverrides_descendantsGivingThePacksItems_listsEachDescendantAndItem() {
        // Arrange
        Pack org = pack("org", null, false, List.of(".agents/rules/core.md", ".agents/rules/other.md"));
        Pack village = pack("village", org, false, List.of(".agents/rules/core.md", ".agents/rules/village.md"));
        Pack kagi = pack("kagi", village, false, List.of(".agents/rules/other.md"));
        when(packQueryService.getDescendantIds(ORGANIZATION, org.getId())).thenReturn(List.of(village.getId(), kagi.getId()));

        // Act
        List<Violation> violations = service.getLockedOverrides(ORGANIZATION, org.getId());

        // Assert
        assertEquals(2, violations.size());
        assertEquals(".agents/rules/core.md", violations.get(0).path());
        assertEquals(List.of(org.getId(), village.getId()), violations.get(0).ownerIds());
        assertEquals(".agents/rules/other.md", violations.get(1).path());
        assertEquals(List.of(org.getId(), kagi.getId()), violations.get(1).ownerIds());
    }

    @Test
    void getLockedOverrides_parentAddsAPathTheChildAlreadyHolds_isListedWithoutARecordedOverride() {
        // Arrange
        Pack org = pack("org", null, false, List.of(".agents/rules/core.md"));
        Pack village = pack("village", org, false, List.of(".agents/skills/kazan/SKILL.md", ".agents/rules/village.md"));
        when(packQueryService.getDescendantIds(ORGANIZATION, org.getId())).thenReturn(List.of(village.getId()));
        when(itemOverrideQueryService.getEntitiesByVersionIds(eq(ORGANIZATION), anyCollection())).thenReturn(List.of());
        // The parent's next version adds the skill; the child's version, saved before, records no override.
        Version added = Version.builder().id(UUID.randomUUID()).organizationId(ORGANIZATION).packId(org.getId()).build();
        when(versionQueryService.getEntityById(ORGANIZATION, added.getId())).thenReturn(added);
        when(versionQueryService.render(ORGANIZATION, added)).thenReturn(List.of(
                new RenderedFile(".agents/rules/core.md", FileMode.FILE, null, new byte[0], null, UUID.randomUUID(), null),
                new RenderedFile(".agents/skills/kazan/SKILL.md", FileMode.FILE, null, new byte[0], null, UUID.randomUUID(), null)));
        org.setCurrentVersionId(added.getId());

        // Act
        List<Violation> violations = service.getLockedOverrides(ORGANIZATION, org.getId());

        // Assert
        assertEquals(1, violations.size());
        assertEquals(ViolationRule.OVERRIDE_LOCKED, violations.get(0).rule());
        assertEquals(".agents/skills/kazan/", violations.get(0).path());
        assertEquals(List.of(org.getId(), village.getId()), violations.get(0).ownerIds());
    }

    @Test
    void getLockedOverrides_descendantGivingNoneOfThePacksItems_isNoViolation() {
        // Arrange
        Pack org = pack("org", null, false, List.of(".agents/rules/core.md"));
        Pack village = pack("village", org, false, List.of(".agents/rules/village.md"));
        when(packQueryService.getDescendantIds(ORGANIZATION, org.getId())).thenReturn(List.of(village.getId()));

        // Act
        List<Violation> violations = service.getLockedOverrides(ORGANIZATION, org.getId());

        // Assert
        assertTrue(violations.isEmpty());
    }

    @Test
    void getEffective_ownItemsByDefault_listsOnlyOwnItemsWithTheirLocks() {
        // Arrange
        Pack org = pack("org", null, true, List.of(".agents/rules/core.md", ".agents/rules/org.md"));
        Pack kagi = pack("kagi", org, false, List.of(".agents/rules/kagi.md", ".agents/skills/deploy/SKILL.md"));

        // Act
        List<EffectiveItemResponse> items = service.getEffective(ORGANIZATION, kagi.getId(), null, false);

        // Assert
        assertEquals(List.of(".agents/rules/kagi.md", ".agents/skills/deploy/"),
                items.stream().map(EffectiveItemResponse::path).toList());
        assertTrue(items.stream().allMatch(EffectiveItemResponse::own));
        assertTrue(items.stream().allMatch(item -> item.override() == null && item.locked() == null));
    }

    @Test
    void getEffective_inheritedRequested_addsTheNearestAncestorsItemsWithTheirSource() {
        // Arrange
        Pack org = pack("org", null, true, List.of(".agents/rules/core.md", ".agents/rules/shared.md"));
        Pack village = pack("village", org, false, List.of(".agents/rules/shared.md",
                ".agents/rules/guardrails/no-push.md"));
        Pack kagi = pack("kagi", village, false, List.of(".agents/rules/kagi.md"));

        // Act
        List<EffectiveItemResponse> items = service.getEffective(ORGANIZATION, kagi.getId(), null, true);

        // Assert
        assertEquals(List.of(".agents/rules/core.md", ".agents/rules/guardrails/no-push.md", ".agents/rules/kagi.md",
                ".agents/rules/shared.md"), items.stream().map(EffectiveItemResponse::path).toList());
        assertEquals(org.getId(), items.get(0).sourcePackId());
        assertEquals(ItemLock.REQUIRED, items.get(0).locked());
        assertEquals(ItemLock.GUARDRAIL, items.get(1).locked());
        assertTrue(items.get(2).own());
        assertFalse(items.get(3).own());
        assertEquals(village.getId(), items.get(3).sourcePackId());
        assertEquals(village.getCurrentVersionId(), items.get(3).sourceVersionId());
    }

    @Test
    void getEffective_overrideOfAnUnchangedParentItem_isCurrent() {
        // Arrange
        Pack org = pack("org", null, false, List.of(".agents/rules/core.md"));
        Pack kagi = pack("kagi", org, false, List.of(".agents/rules/core.md"));
        when(itemOverrideQueryService.getEntitiesByVersionId(ORGANIZATION, kagi.getCurrentVersionId()))
                .thenReturn(List.of(override(kagi, ".agents/rules/core.md", org)));
        when(itemOverrideQueryService.isItemUnchanged(ORGANIZATION, org.getCurrentVersionId(),
                org.getCurrentVersionId(), ".agents/rules/core.md")).thenReturn(true);
        when(itemOverrideQueryService.getItemNumber(ORGANIZATION, org.getCurrentVersionId(), ".agents/rules/core.md"))
                .thenReturn(3);

        // Act
        EffectiveOverrideResponse override = service.getEffective(ORGANIZATION, kagi.getId(), null, false).get(0)
                .override();

        // Assert
        assertEquals(OverrideStatus.CURRENT, override.status());
        assertEquals(3, override.baseItemVersion());
        assertEquals(3, override.parentItemVersion());
        assertEquals(org.getId(), override.basePackId());
    }

    @Test
    void getEffective_overrideOfAChangedParentItem_isParentUpdatedWithBothItemNumbers() {
        // Arrange
        Pack org = pack("org", null, false, List.of(".agents/rules/core.md"));
        Pack kagi = pack("kagi", org, false, List.of(".agents/rules/core.md"));
        UUID baseVersionId = UUID.randomUUID();
        ItemOverride recorded = override(kagi, ".agents/rules/core.md", org);
        recorded.setBaseVersionId(baseVersionId);
        when(itemOverrideQueryService.getEntitiesByVersionId(ORGANIZATION, kagi.getCurrentVersionId()))
                .thenReturn(List.of(recorded));
        when(itemOverrideQueryService.isItemUnchanged(ORGANIZATION, baseVersionId, org.getCurrentVersionId(),
                ".agents/rules/core.md")).thenReturn(false);
        when(itemOverrideQueryService.getItemNumber(ORGANIZATION, baseVersionId, ".agents/rules/core.md")).thenReturn(4);
        when(itemOverrideQueryService.getItemNumber(ORGANIZATION, org.getCurrentVersionId(), ".agents/rules/core.md"))
                .thenReturn(5);

        // Act
        EffectiveOverrideResponse override = service.getEffective(ORGANIZATION, kagi.getId(), null, false).get(0)
                .override();

        // Assert
        assertEquals(OverrideStatus.PARENT_UPDATED, override.status());
        assertEquals(4, override.baseItemVersion());
        assertEquals(5, override.parentItemVersion());
    }

    @Test
    void getEffective_overrideWithoutARecordedBase_isParentUpdated() {
        // Arrange
        Pack org = pack("org", null, false, List.of(".agents/rules/core.md"));
        Pack kagi = pack("kagi", org, false, List.of(".agents/rules/core.md"));
        when(itemOverrideQueryService.getEntitiesByVersionId(ORGANIZATION, kagi.getCurrentVersionId()))
                .thenReturn(List.of());

        // Act
        EffectiveOverrideResponse override = service.getEffective(ORGANIZATION, kagi.getId(), null, false).get(0)
                .override();

        // Assert
        assertEquals(OverrideStatus.PARENT_UPDATED, override.status());
        assertNull(override.baseVersionId());
        assertNull(override.baseItemVersion());
    }

    @Test
    void getEffective_recordedOverrideNoAncestorDeliversAnyMore_isParentRemoved() {
        // Arrange
        Pack org = pack("org", null, false, List.of());
        Pack kagi = pack("kagi", org, false, List.of(".agents/rules/core.md"));
        when(itemOverrideQueryService.getEntitiesByVersionId(ORGANIZATION, kagi.getCurrentVersionId()))
                .thenReturn(List.of(override(kagi, ".agents/rules/core.md", org)));

        // Act
        EffectiveOverrideResponse override = service.getEffective(ORGANIZATION, kagi.getId(), null, false).get(0)
                .override();

        // Assert
        assertEquals(OverrideStatus.PARENT_REMOVED, override.status());
        assertNull(override.parentVersionId());
    }

    @Test
    void getEffective_threeLevels_comparesAgainstTheNearestAncestorPerLevel() {
        // Arrange
        Pack org = pack("org", null, false, List.of(".agents/rules/core.md"));
        Pack village = pack("village", org, false, List.of(".agents/rules/core.md"));
        Pack kagi = pack("kagi", village, false, List.of(".agents/rules/core.md"));
        when(itemOverrideQueryService.getEntitiesByVersionId(ORGANIZATION, village.getCurrentVersionId()))
                .thenReturn(List.of(override(village, ".agents/rules/core.md", org)));
        UUID olderVillageVersionId = UUID.randomUUID();
        ItemOverride kagiRecorded = override(kagi, ".agents/rules/core.md", village);
        kagiRecorded.setBaseVersionId(olderVillageVersionId);
        when(itemOverrideQueryService.getEntitiesByVersionId(ORGANIZATION, kagi.getCurrentVersionId()))
                .thenReturn(List.of(kagiRecorded));
        when(itemOverrideQueryService.isItemUnchanged(ORGANIZATION, org.getCurrentVersionId(),
                org.getCurrentVersionId(), ".agents/rules/core.md")).thenReturn(true);
        when(itemOverrideQueryService.isItemUnchanged(ORGANIZATION, olderVillageVersionId,
                village.getCurrentVersionId(), ".agents/rules/core.md")).thenReturn(false);

        // Act
        EffectiveOverrideResponse villageOverride = service.getEffective(ORGANIZATION, village.getId(), null, false)
                .get(0).override();
        EffectiveOverrideResponse kagiOverride = service.getEffective(ORGANIZATION, kagi.getId(), null, false)
                .get(0).override();

        // Assert
        assertEquals(OverrideStatus.CURRENT, villageOverride.status());
        assertEquals(org.getCurrentVersionId(), villageOverride.parentVersionId());
        assertEquals(OverrideStatus.PARENT_UPDATED, kagiOverride.status());
        assertEquals(village.getCurrentVersionId(), kagiOverride.parentVersionId());
    }

    @Test
    void getEffective_versionOfAnotherPack_isNotFound() {
        // Arrange
        Pack org = pack("org", null, false, List.of());
        Pack kagi = pack("kagi", org, false, List.of());

        // Act and assert
        assertThrows(NotFoundException.class,
                () -> service.getEffective(ORGANIZATION, kagi.getId(), org.getCurrentVersionId(), false));
    }

    @Nested
    @DisplayName("Describing a page of releases with the change that caused each")
    class GetReleaseResponses {

        /** The releases are mapped as stored, before their cause is added. */
        @BeforeEach
        void releasesMapAsStored() {
            when(releaseMapper.toResponse(any(Release.class))).thenAnswer(invocation -> aStoredResponse(invocation.getArgument(0)));
        }

        @Test
        @DisplayName("A release names the pack, the number and the proposer of the version that caused it")
        void releaseWithACause_namesItsPackNumberAndProposer() {
            // Arrange
            // Ada proposed version 7 of the backend pack, which caused the release.
            Pack backend = pack("backend", null, false, List.of());
            VersionResponse cause = aCauseVersion(backend, "Ada Lovelace");
            Release release = aReleaseCausedBy(cause.id());
            when(versionQueryService.getVersionResponsesByIds(eq(ORGANIZATION), anyCollection()))
                    .thenReturn(Map.of(cause.id(), cause));

            // Act: the release list of a repository is described.
            List<ReleaseResponse> releaseList = service.getReleaseResponses(ORGANIZATION, List.of(release));

            // Assert: the release names the pack, version 7 and Ada.
            ReleaseResponse described = releaseList.getFirst();
            assertEquals(backend.getId(), described.causePackId());
            assertEquals("backend", described.causePackName());
            assertEquals(7, described.causeVersionNumber());
            assertEquals(cause.proposedBy(), described.causeVersionProposedBy());
            assertEquals("Ada Lovelace", described.causeVersionProposedByName());
        }

        @Test
        @DisplayName("The causes of the whole page are read once, however many releases share them")
        void releasesSharingACause_readTheCauseOnce() {
            // Arrange
            // Two releases rest on the same version.
            Pack backend = pack("backend", null, false, List.of());
            VersionResponse cause = aCauseVersion(backend, "Ada Lovelace");
            when(versionQueryService.getVersionResponsesByIds(eq(ORGANIZATION), anyCollection()))
                    .thenReturn(Map.of(cause.id(), cause));

            // Act: the release list of a repository is described.
            service.getReleaseResponses(ORGANIZATION, List.of(aReleaseCausedBy(cause.id()), aReleaseCausedBy(cause.id())));

            // Assert: the versions and their packs were each read once.
            verify(versionQueryService, times(1)).getVersionResponsesByIds(eq(ORGANIZATION), anyCollection());
            verify(packQueryService, times(1)).getEntitiesByIds(eq(ORGANIZATION), anyCollection());
        }

        @Test
        @DisplayName("A release whose cause version cannot be read leaves its cause empty")
        void unreadableCause_leavesTheCauseEmpty() {
            // Arrange
            // The version the release points at is not found.
            Release release = aReleaseCausedBy(UUID.randomUUID());
            when(versionQueryService.getVersionResponsesByIds(eq(ORGANIZATION), anyCollection())).thenReturn(Map.of());

            // Act: the release list of a repository is described.
            List<ReleaseResponse> releaseList = service.getReleaseResponses(ORGANIZATION, List.of(release));

            // Assert: the release is listed without a cause.
            assertEquals(release.getId(), releaseList.getFirst().id());
            assertNull(releaseList.getFirst().causePackId());
            assertNull(releaseList.getFirst().causeVersionProposedByName());
        }

        private VersionResponse aCauseVersion(Pack pack, String proposerName) {
            return new VersionResponse(UUID.randomUUID(), pack.getId(), 7, VersionStatus.APPROVED, null, UUID.randomUUID(),
                    VersionSource.MANUAL, "Tighten the guardrails", false, null, null, null, null, null, proposerName,
                    null, null, null);
        }

        private Release aReleaseCausedBy(UUID causeVersionId) {
            return Release.builder().id(UUID.randomUUID()).repositoryId(UUID.randomUUID()).number(1)
                    .causeVersionId(causeVersionId).build();
        }

        private ReleaseResponse aStoredResponse(Release release) {
            return new ReleaseResponse(release.getId(), release.getRepositoryId(), release.getNumber(),
                    release.getCauseVersionId(), null, null, 0, null, null, null, null, null, null);
        }
    }

    @Nested
    @DisplayName("Counting the repositories each pack of a page reaches")
    class CountComposingRepositories {

        @Test
        @DisplayName("A pack counts each repository once over itself and the packs below it")
        void packWithAChild_countsEachRepositoryOnce() {
            // Arrange
            // One repository lists the child, one the parent, and one lists both.
            Pack parent = pack("parent", null, false, List.of());
            Pack child = pack("child", parent, false, List.of());
            UUID listsBoth = UUID.randomUUID();
            theLivePacksAreTheTestPacks();
            theRepositoriesList(List.of(aRow(UUID.randomUUID(), child), aRow(UUID.randomUUID(), parent),
                    aRow(listsBoth, child), aRow(listsBoth, parent)));

            // Act: the change list counts the reach of both packs.
            Map<UUID, Integer> counts = service.countComposingRepositories(ORGANIZATION,
                    List.of(parent.getId(), child.getId()));

            // Assert: the parent reaches three repositories, the child two.
            assertEquals(3, counts.get(parent.getId()));
            assertEquals(2, counts.get(child.getId()));
        }

        @Test
        @DisplayName("The repository rows of all the packs are read in one query")
        void severalPacks_readTheirRowsInOneQuery() {
            // Arrange
            // Two unrelated packs that no repository lists.
            Pack first = pack("first", null, false, List.of());
            Pack second = pack("second", null, false, List.of());
            theLivePacksAreTheTestPacks();
            theRepositoriesList(List.of());

            // Act: the change list counts the reach of both packs.
            service.countComposingRepositories(ORGANIZATION, List.of(first.getId(), second.getId()));

            // Assert: the rows were read once.
            verify(repositoryPackRepository, times(1)).findByPackIdIn(anyCollection());
        }

        @Test
        @DisplayName("Without a required pack in reach, the repositories of the organization are not read")
        void noRequiredPack_readsNoRepositories() {
            // Arrange
            // A pack that is not required and reaches no required pack.
            Pack plain = pack("plain", null, false, List.of());
            theLivePacksAreTheTestPacks();
            theRepositoriesList(List.of());

            // Act: the change list counts the reach of the pack.
            service.countComposingRepositories(ORGANIZATION, List.of(plain.getId()));

            // Assert: the repository list was never read.
            verify(repositoryQueryService, never()).getRepositories(any());
        }

        @Test
        @DisplayName("A pack that reaches a required pack counts every active repository")
        void packAboveARequiredPack_countsEveryActiveRepository() {
            // Arrange
            // A required pack sits below the parent; the organization has two active repositories and one archived.
            Pack parent = pack("parent", null, false, List.of());
            pack("guardrails", parent, true, List.of());
            theLivePacksAreTheTestPacks();
            theRepositoriesList(List.of());
            when(repositoryQueryService.getRepositories(ORGANIZATION)).thenReturn(List.of(
                    aRepository(RepositoryStatus.ACTIVE), aRepository(RepositoryStatus.ACTIVE),
                    aRepository(RepositoryStatus.ARCHIVED)));

            // Act: the change list counts the reach of the parent.
            Map<UUID, Integer> counts = service.countComposingRepositories(ORGANIZATION, List.of(parent.getId()));

            // Assert: the parent reaches both active repositories.
            assertEquals(2, counts.get(parent.getId()));
        }

        @Test
        @DisplayName("A pack that no repository lists counts zero repositories")
        void unlistedPack_countsZero() {
            // Arrange
            // No repository lists the pack.
            Pack lonely = pack("lonely", null, false, List.of());
            theLivePacksAreTheTestPacks();
            theRepositoriesList(List.of());

            // Act: the change list counts the reach of the pack.
            Map<UUID, Integer> counts = service.countComposingRepositories(ORGANIZATION, List.of(lonely.getId()));

            // Assert: the pack reaches no repository.
            assertEquals(0, counts.get(lonely.getId()));
        }

        private void theLivePacksAreTheTestPacks() {
            List<PackResponse> live = new ArrayList<>();
            for (Pack pack : packs) {
                live.add(new PackResponse(pack.getId(), pack.getName(), null, pack.getParentPackId(),
                        pack.getCurrentVersionId(), pack.isRequired(), List.of(), null, null, null, null, null, null));
            }
            when(packQueryService.getPacks(ORGANIZATION)).thenReturn(live);
        }

        private void theRepositoriesList(List<RepositoryPack> rows) {
            when(repositoryPackRepository.findByPackIdIn(anyCollection())).thenAnswer(invocation -> {
                Collection<UUID> asked = invocation.getArgument(0);
                List<RepositoryPack> matching = new ArrayList<>();
                for (RepositoryPack row : rows) {
                    if (asked.contains(row.getPackId())) {
                        matching.add(row);
                    }
                }
                return matching;
            });
        }

        private RepositoryPack aRow(UUID repositoryId, Pack pack) {
            return RepositoryPack.builder().repositoryId(repositoryId).packId(pack.getId()).position(0).build();
        }

        private RepositoryResponse aRepository(RepositoryStatus status) {
            return new RepositoryResponse(UUID.randomUUID(), "r", "github.com/o/r", null, status, null, null);
        }
    }
}
