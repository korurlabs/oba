package com.korur.oba.apps.skills.delivery.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.delivery.constant.DeliveryConstant;
import com.korur.oba.apps.skills.delivery.constant.service.DeliveryServiceLogConstant;
import com.korur.oba.apps.skills.delivery.dto.request.DeliveryProposalRequest;
import com.korur.oba.apps.skills.delivery.dto.response.DeliveryProposalResponse;
import com.korur.oba.apps.skills.delivery.mapper.DeliveryMapper;
import com.korur.oba.apps.skills.delivery.service.DeliveryProposalService;
import com.korur.oba.apps.skills.delivery.service.DeliveryQueryService;
import com.korur.oba.apps.skills.delivery.validator.DeliveryValidator;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.skills.release.dto.embedded.ReleaseEntry;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.render.helper.DeliveryPaths;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.validation.constant.ValidationConstant;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.validation.helper.MountPaths;
import com.korur.oba.apps.skills.validation.service.ValidationQueryService;
import com.korur.oba.apps.skills.version.dto.embedded.DeliveredFile;
import com.korur.oba.apps.skills.version.dto.request.ProposalFileRequest;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.service.VersionQueryService;
import com.korur.oba.apps.skills.version.service.VersionService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;

/**
 * The {@link DeliveryProposalService} implementation: it finds the proposer and the one pack that
 * receives the proposed files, and leaves the draft, its checks and the submit to
 * {@link VersionService#propose}, all in one transaction.
 */
@Service
@RequiredArgsConstructor
public class DeliveryProposalServiceImpl implements DeliveryProposalService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeliveryProposalServiceImpl.class);

    private final DeliveryQueryService deliveryQueryService;
    private final ReleaseQueryService releaseQueryService;
    private final PackQueryService packQueryService;
    private final VersionService versionService;
    private final VersionQueryService versionQueryService;
    private final ValidationQueryService validationQueryService;
    private final DeliveryMapper deliveryMapper;
    private final DeliveryProposalProperties deliveryProposalProperties;
    private final SkillsUserQueryService skillsUserQueryService;
    private final AgentValidator agentValidator;
    private final DeliveryValidator deliveryValidator;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public DeliveryProposalResponse propose(MachinePrincipal principal, DeliveryProposalRequest request) {
        UUID organizationId = principal.organizationId();
        // The user of the token is the proposer: a member who answers for the change and whom the review
        // rules can exclude from approving it. The machine token chain has checked that the user still
        // acts in the organization with the Skills app.
        UUID proposerId = principal.userId();
        // The pack the member named to receive the change, so a child pack can override a file its parent
        // pack delivers; none when every file goes to the pack that delivered it.
        UUID receivingPackId = request.targetPackId();
        // Record which machine proposes how many files on which release, so a refused proposal can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeliveryServiceLogConstant.PROPOSAL_PROPOSING,
                principal.machineId(), request.files().size(), request.releaseNumber(), organizationId);
        // Only a person proposes: an approved change reaches every machine of the organization, and an
        // agent's run reads text other people wrote. Refused before any lookup, so an agent gets the same
        // 403 whatever the request names.
        agentValidator.ensureCallerIsNotAgent(skillsUserQueryService.getEntityById(proposerId),
                AgentConstant.ACTION_SKILLS_CONFIG_PROPOSE);
        // A file named twice would make the proposal ambiguous.
        deliveryValidator.ensureEveryFileIsProposedOnlyOnce(principal.machineId(), request.files());
        // The checkout says which repository it belongs to and which release it was edited on.
        RepositoryResponse repository = deliveryQueryService.getRepository(organizationId, request.remoteUrl());
        Release release = releaseQueryService.getEntityByNumber(organizationId, repository.id(),
                request.releaseNumber());
        // What the release delivered, file by file.
        Map<String, ReleaseEntry> filesTheReleaseDelivered = selectFilesTheReleaseDelivered(release);
        // The folder each mounted pack sits in; a pack at the repository root has none.
        Map<UUID, String> folderOfEachMountedPack = selectFolderOfEachMountedPack(release);
        // The mounted packs, whose names say which files of their folder belong to them.
        Map<UUID, Pack> mountedPacks = findMountedPacks(organizationId, folderOfEachMountedPack);
        // The pack each proposed file belongs to today: the pack that delivered it, or the mounted pack
        // whose folder holds a new file; none for a new file at the repository root.
        Map<String, UUID> packThatDeliveredEachFile = findPackThatDeliveredEachProposedFile(request.files(),
                filesTheReleaseDelivered, folderOfEachMountedPack, mountedPacks);
        // The receiving pack must be delivered to this repository by the release the checkout was edited on.
        PackVersionEntry receivingPackInTheRelease = deliveryValidator.ensureReceivingPackIsDeliveredToThisRepository(
                organizationId, receivingPackId, release, packThatDeliveredEachFile);
        // The receiving pack overrides only files it inherits: its own files and those of its parent packs.
        deliveryValidator.ensureReceivingPackInheritsEveryFileItWouldOverride(organizationId,
                receivingPackInTheRelease, release, packThatDeliveredEachFile);
        // A mounted receiving pack takes only files in its own folder; a new file at the repository root
        // needs a receiving pack at the root.
        deliveryValidator.ensureNewFilesLieInsideTheReceivingPacksFolder(organizationId, receivingPackInTheRelease,
                release, packThatDeliveredEachFile);
        // Whether a new file at the repository root needs the repository's own root pack, because no
        // receiving pack was named and no mounted folder holds the file.
        boolean aNewFileNeedsTheRootPack = isANewFileAtTheRepositoryRootWithoutAReceivingPack(receivingPackId,
                packThatDeliveredEachFile);
        // The deepest packs the repository composes at its root, its most specific configuration; only
        // looked up when a new file at the root needs one.
        List<UUID> deepestPacksAtTheRepositoryRoot = findDeepestPacksAtTheRepositoryRoot(organizationId, release,
                aNewFileNeedsTheRootPack);
        // A new file at the root goes to the one deepest root pack; two at that depth are sibling packs,
        // and the member must name the one that receives the file.
        UUID rootPackThatReceivesNewFiles = deliveryValidator.ensureOnlyOneRootPackReceivesNewFilesAtTheRepositoryRoot(
                organizationId, repository.id(), aNewFileNeedsTheRootPack, deepestPacksAtTheRepositoryRoot);
        // Each file goes to the receiving pack, else to the pack that delivered it, else to the root pack.
        Map<String, UUID> packThatReceivesEachFile = selectPackThatReceivesEachProposedFile(request.files(),
                receivingPackId, packThatDeliveredEachFile, rootPackThatReceivesNewFiles);
        // A proposal changes one pack only.
        UUID packThatReceivesTheProposal = deliveryValidator.ensureProposalChangesOnlyOnePack(principal.machineId(),
                release.getId(), packThatReceivesEachFile);
        // The folder of that pack when it is mounted; none for a pack at the repository root.
        String folderOfThePackThatReceivesTheProposal = folderOfEachMountedPack.get(packThatReceivesTheProposal);
        // A mounted pack stores its folder's AGENTS.md at AGENTS.md, so the same pack fits any folder;
        // every other file keeps its path.
        Map<String, String> pathThePackStoresEachFileAt = selectPathThePackStoresEachProposedFileAt(request.files(),
                folderOfThePackThatReceivesTheProposal);
        // The files the pack delivered itself in the release, by the path it stores them at.
        Map<String, ReleaseEntry> filesThePackDeliveredItself = selectFilesThePackDeliveredItself(request.files(),
                filesTheReleaseDelivered, packThatReceivesTheProposal, pathThePackStoresEachFileAt);
        // Of those, the files the release writes itself instead of delivering the stored file as it is: the
        // settings it renders over their stored source, files generated for a provider, provider shortcuts.
        Map<String, ReleaseEntry> filesTheReleaseRendered = selectFilesTheReleaseRendered(filesThePackDeliveredItself);
        // The source each rendered file was made from, as the pack stored it at the version the release took.
        Map<String, RenderedFile> storedSourceOfEachRenderedFile = findStoredSourceOfEachRenderedFile(organizationId,
                filesTheReleaseRendered);
        // The version of each file the checkout was edited on, to detect a change the pack made meanwhile:
        // the delivered file, or for a rendered file its stored source.
        Map<String, DeliveredFile> fileVersionsTheCheckoutWasEditedOn = buildFileVersionsTheCheckoutWasEditedOn(
                filesThePackDeliveredItself, filesTheReleaseRendered, storedSourceOfEachRenderedFile);
        // The proposed files at the paths the pack stores them at.
        List<ProposalFileRequest> proposedFilesAtThePathsThePackStoresThem = buildProposedFilesAtThePathsThePackStoresThem(
                request.files(), pathThePackStoresEachFileAt);
        // The files the receiving pack overrides from a parent pack, with the parent pack's file each starts from.
        Map<String, ReleaseEntry> filesTheReceivingPackOverridesFromAParentPack =
                selectFilesTheReceivingPackOverridesFromAParentPack(request.files(), filesTheReleaseDelivered,
                        packThatReceivesTheProposal, pathThePackStoresEachFileAt);
        // A parent pack's file the receiving pack overrides must not have changed since the release, or the
        // parent pack's newer change would be dropped unseen.
        deliveryValidator.ensureParentPackHasNotChangedTheOverriddenFilesSinceTheRelease(organizationId, receivingPackId,
                filesTheReceivingPackOverridesFromAParentPack, proposedFilesAtThePathsThePackStoresThem);
        // A release names each pack by id only; the proposal shows the pack's name.
        String packName = packQueryService.getEntityById(organizationId, packThatReceivesTheProposal).getName();
        // Submit the change for review, compared with the file versions the checkout was edited on.
        VersionResponse version = versionService.propose(proposerId, organizationId, packThatReceivesTheProposal,
                fileVersionsTheCheckoutWasEditedOn, proposedFilesAtThePathsThePackStoresThem, request.reason());
        // A proposal goes to review without a submit, so it is checked here as a submit is: against every
        // repository the pack is delivered to.
        Version proposedVersion = versionQueryService.getEntityById(organizationId, version.id());
        List<Violation> brokenRules = releaseQueryService.validateVersion(organizationId, proposedVersion);
        // A broken rule refuses the proposal and rolls it back whole.
        validationQueryService.requireValid(brokenRules);
        // The page where reviewers find the proposal.
        String reviewLink = buildReviewLink(version.id());
        // Record the version the proposal became and the pack it changes.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeliveryServiceLogConstant.PROPOSAL_PROPOSED,
                principal.machineId(), version.id(), packThatReceivesTheProposal, release.getId(), repository.id());
        return deliveryMapper.toProposalResponse(version, packName, release.getNumber(), reviewLink);
    }

    /** What the release delivered, by the path the checkout holds each file at. */
    private static Map<String, ReleaseEntry> selectFilesTheReleaseDelivered(Release release) {
        Map<String, ReleaseEntry> filesTheReleaseDelivered = new HashMap<>();
        // Note every file of the release under its path.
        for (ReleaseEntry deliveredFile : release.getManifest()) {
            filesTheReleaseDelivered.put(deliveredFile.path(), deliveredFile);
        }
        return filesTheReleaseDelivered;
    }

    /** The folder each pack the release mounts sits in, by pack. */
    private static Map<UUID, String> selectFolderOfEachMountedPack(Release release) {
        Map<UUID, String> folderOfEachMountedPack = new LinkedHashMap<>();
        // A release from before packs were recorded mounts nothing.
        if (release.getPackVersions() == null) {
            return folderOfEachMountedPack;
        }
        // Note the folder of every mounted pack; a pack at the repository root has none.
        for (PackVersionEntry deliveredPack : release.getPackVersions()) {
            if (deliveredPack.rootPath() != null) {
                folderOfEachMountedPack.put(deliveredPack.packId(), deliveredPack.rootPath());
            }
        }
        return folderOfEachMountedPack;
    }

    /** The packs the release mounts, by pack. */
    private Map<UUID, Pack> findMountedPacks(UUID organizationId, Map<UUID, String> folderOfEachMountedPack) {
        Map<UUID, Pack> mountedPacks = new HashMap<>();
        // Note every mounted pack under its id.
        for (Pack mountedPack : packQueryService.getEntitiesByIds(organizationId, folderOfEachMountedPack.keySet())) {
            mountedPacks.put(mountedPack.getId(), mountedPack);
        }
        return mountedPacks;
    }

    /**
     * The pack each proposed file belongs to today: the pack the release delivered it from, else the
     * mounted pack whose folder holds the new file, else none for a new file at the repository root.
     * Pack names may share a prefix (a and a-b both claim .agents/skills/a-b-x/), so the longest name
     * that matches wins: it is the most specific claim.
     */
    private static Map<String, UUID> findPackThatDeliveredEachProposedFile(List<ProposalFileRequest> files,
                                                                          Map<String, ReleaseEntry> filesTheReleaseDelivered,
                                                                          Map<UUID, String> folderOfEachMountedPack,
                                                                          Map<UUID, Pack> mountedPacks) {
        Map<String, UUID> packThatDeliveredEachFile = new LinkedHashMap<>();
        // Look at every proposed file in the order it was proposed.
        for (ProposalFileRequest file : files) {
            ReleaseEntry deliveredFile = filesTheReleaseDelivered.get(file.path());
            // A file the release delivered belongs to the pack that delivered it.
            if (deliveredFile != null) {
                packThatDeliveredEachFile.put(file.path(), deliveredFile.ownerId());
                continue;
            }
            UUID mountedPackThatHoldsTheFile = null;
            int longestMatchingName = -1;
            // A new file belongs to the mounted pack with the longest name whose part of its folder holds it.
            for (Map.Entry<UUID, String> mountedFolder : folderOfEachMountedPack.entrySet()) {
                Pack mountedPack = mountedPacks.get(mountedFolder.getKey());
                if (mountedPack != null && mountedPack.getName().length() > longestMatchingName
                        && MountPaths.isInNamespace(file.path(), mountedPack.getName(), mountedFolder.getValue())) {
                    mountedPackThatHoldsTheFile = mountedPack.getId();
                    longestMatchingName = mountedPack.getName().length();
                }
            }
            packThatDeliveredEachFile.put(file.path(), mountedPackThatHoldsTheFile);
        }
        return packThatDeliveredEachFile;
    }

    /** Whether a new file lies at the repository root with no receiving pack named to take it. */
    private static boolean isANewFileAtTheRepositoryRootWithoutAReceivingPack(UUID receivingPackId,
                                                                             Map<String, UUID> packThatDeliveredEachFile) {
        // A named receiving pack takes every file, so the root pack is never needed.
        if (receivingPackId != null) {
            return false;
        }
        // A file that no pack delivered and no mounted folder holds lies at the repository root.
        for (UUID packThatDeliveredTheFile : packThatDeliveredEachFile.values()) {
            if (packThatDeliveredTheFile == null) {
                return true;
            }
        }
        return false;
    }

    /**
     * The deepest packs the repository composes at its root: the most specific configuration it has.
     * Empty when no new file needs one, so no pack chain is read then.
     */
    private List<UUID> findDeepestPacksAtTheRepositoryRoot(UUID organizationId, Release release,
                                                           boolean aNewFileNeedsTheRootPack) {
        List<UUID> deepestPacks = new ArrayList<>();
        // Without a new file at the root no pack is looked up, and the lookup cannot refuse.
        if (!aNewFileNeedsTheRootPack || release.getPackVersions() == null) {
            return deepestPacks;
        }
        int deepest = 0;
        // Keep the packs at the root with the longest chain of parent packs; a mounted pack is skipped.
        for (PackVersionEntry deliveredPack : release.getPackVersions()) {
            if (deliveredPack.rootPath() != null) {
                continue;
            }
            int depth = packQueryService.getChain(organizationId, deliveredPack.packId()).size();
            if (depth > deepest) {
                deepest = depth;
                deepestPacks.clear();
            }
            if (depth == deepest) {
                deepestPacks.add(deliveredPack.packId());
            }
        }
        return deepestPacks;
    }

    /** The pack each proposed file goes to: the receiving pack, else the pack that delivered it, else the root pack. */
    private static Map<String, UUID> selectPackThatReceivesEachProposedFile(List<ProposalFileRequest> files,
                                                                           UUID receivingPackId,
                                                                           Map<String, UUID> packThatDeliveredEachFile,
                                                                           UUID rootPackThatReceivesNewFiles) {
        Map<String, UUID> packThatReceivesEachFile = new LinkedHashMap<>();
        // Decide every proposed file in the order it was proposed.
        for (ProposalFileRequest file : files) {
            UUID packThatDeliveredTheFile = packThatDeliveredEachFile.get(file.path());
            // A named receiving pack takes every file; otherwise the file stays with its pack, and a new file
            // at the repository root goes to the root pack.
            if (receivingPackId != null) {
                packThatReceivesEachFile.put(file.path(), receivingPackId);
            } else if (packThatDeliveredTheFile != null) {
                packThatReceivesEachFile.put(file.path(), packThatDeliveredTheFile);
            } else {
                packThatReceivesEachFile.put(file.path(), rootPackThatReceivesNewFiles);
            }
        }
        return packThatReceivesEachFile;
    }

    /**
     * The path the pack stores each proposed file at: a mounted pack's AGENTS.md is delivered in its
     * folder but stored at AGENTS.md, so the same pack can be mounted in any folder; every other file is
     * stored where it is delivered.
     */
    private static Map<String, String> selectPathThePackStoresEachProposedFileAt(List<ProposalFileRequest> files,
                                                                                 String folderOfThePack) {
        Map<String, String> pathThePackStoresEachFileAt = new LinkedHashMap<>();
        // Look at every proposed file.
        for (ProposalFileRequest file : files) {
            // Only the AGENTS.md of a mounted pack's folder moves; every other file keeps its path.
            if (folderOfThePack != null && file.path().equals(MountPaths.agentsFile(folderOfThePack))) {
                pathThePackStoresEachFileAt.put(file.path(), ValidationConstant.AGENTS_FILE);
            } else {
                pathThePackStoresEachFileAt.put(file.path(), file.path());
            }
        }
        return pathThePackStoresEachFileAt;
    }

    /**
     * The proposed files the pack delivered itself in the release, by the path it stores them at. A file
     * a child pack overrides from a parent pack is left out: the child stored nothing at that path in the
     * release, so its draft is checked for a meanwhile change against no file.
     */
    private static Map<String, ReleaseEntry> selectFilesThePackDeliveredItself(List<ProposalFileRequest> files,
                                                                              Map<String, ReleaseEntry> filesTheReleaseDelivered,
                                                                              UUID packThatReceivesTheProposal,
                                                                              Map<String, String> pathThePackStoresEachFileAt) {
        Map<String, ReleaseEntry> filesThePackDeliveredItself = new LinkedHashMap<>();
        // Look at every proposed file in the order it was proposed.
        for (ProposalFileRequest file : files) {
            ReleaseEntry deliveredFile = filesTheReleaseDelivered.get(file.path());
            // Keep a file the release delivered from this very pack; a new file has no earlier version.
            if (deliveredFile != null && deliveredFile.ownerId().equals(packThatReceivesTheProposal)) {
                filesThePackDeliveredItself.put(pathThePackStoresEachFileAt.get(file.path()), deliveredFile);
            }
        }
        return filesThePackDeliveredItself;
    }

    /**
     * The proposed files the receiving pack overrides from a parent pack, by the path it stores them at,
     * with what the release delivered of each: a file the release delivered from another pack than the
     * one that receives the proposal.
     */
    private static Map<String, ReleaseEntry> selectFilesTheReceivingPackOverridesFromAParentPack(
            List<ProposalFileRequest> files, Map<String, ReleaseEntry> filesTheReleaseDelivered,
            UUID packThatReceivesTheProposal, Map<String, String> pathThePackStoresEachFileAt) {
        Map<String, ReleaseEntry> filesItOverrides = new LinkedHashMap<>();
        // Look at every proposed file in the order it was proposed.
        for (ProposalFileRequest file : files) {
            ReleaseEntry deliveredFile = filesTheReleaseDelivered.get(file.path());
            // Keep a file another pack delivered; a new file overrides nothing.
            if (deliveredFile != null && !deliveredFile.ownerId().equals(packThatReceivesTheProposal)) {
                filesItOverrides.put(pathThePackStoresEachFileAt.get(file.path()), deliveredFile);
            }
        }
        return filesItOverrides;
    }

    /**
     * The files the release writes itself rather than delivering a stored file as it is: the settings,
     * which a release with guardrails renders over the stored source, a provider file generated from the
     * guardrails, or a provider shortcut made from its source.
     */
    private static Map<String, ReleaseEntry> selectFilesTheReleaseRendered(Map<String, ReleaseEntry> filesThePackDeliveredItself) {
        Map<String, ReleaseEntry> filesTheReleaseRendered = new LinkedHashMap<>();
        // Look at every file the pack delivered itself.
        for (Map.Entry<String, ReleaseEntry> storedFile : filesThePackDeliveredItself.entrySet()) {
            ReleaseEntry deliveredFile = storedFile.getValue();
            boolean isTheSettings = deliveredFile.path().equals(ValidationConstant.SETTINGS_PATH);
            boolean isGeneratedForAProvider = DeliveryPaths.providerGeneratedFileOf(deliveredFile.path()).isPresent();
            boolean isAProviderShortcut = deliveredFile.mode() == FileMode.SYMLINK
                    && DeliveryPaths.providerShortcutOf(deliveredFile.path()).isPresent();
            // Keep a file the release rendered; a file delivered as stored is compared as it is.
            if (isTheSettings || isGeneratedForAProvider || isAProviderShortcut) {
                filesTheReleaseRendered.put(storedFile.getKey(), deliveredFile);
            }
        }
        return filesTheReleaseRendered;
    }

    /**
     * The source each rendered file was made from, as the pack stored it at the version the release took
     * it from. A file no version stores (a Codex file, a provider shortcut) has no source and is left out.
     */
    private Map<String, RenderedFile> findStoredSourceOfEachRenderedFile(UUID organizationId,
                                                                         Map<String, ReleaseEntry> filesTheReleaseRendered) {
        Map<String, RenderedFile> storedSourceOfEachRenderedFile = new HashMap<>();
        Map<UUID, Map<String, RenderedFile>> filesEachVersionStores = new HashMap<>();
        // Look at every rendered file in the order it was proposed.
        for (Map.Entry<String, ReleaseEntry> renderedFile : filesTheReleaseRendered.entrySet()) {
            UUID versionTheReleaseTook = renderedFile.getValue().versionId();
            Map<String, RenderedFile> filesTheVersionStores = filesEachVersionStores.get(versionTheReleaseTook);
            // Read what a version stores only once, the first time one of its files needs it.
            if (filesTheVersionStores == null) {
                filesTheVersionStores = new HashMap<>();
                Version version = versionQueryService.getEntityById(organizationId, versionTheReleaseTook);
                for (RenderedFile storedFile : versionQueryService.render(organizationId, version)) {
                    filesTheVersionStores.put(storedFile.path(), storedFile);
                }
                filesEachVersionStores.put(versionTheReleaseTook, filesTheVersionStores);
            }
            RenderedFile storedSource = filesTheVersionStores.get(renderedFile.getKey());
            // Keep the source when the version stores one at the path.
            if (storedSource != null) {
                storedSourceOfEachRenderedFile.put(renderedFile.getKey(), storedSource);
            }
        }
        return storedSourceOfEachRenderedFile;
    }

    /**
     * The version of each file the checkout was edited on, by the path the pack stores it at: the file as
     * delivered, or for a rendered file its stored source, or the rendered part alone would read as a
     * change someone else made. A rendered file without a stored source has no earlier version.
     */
    private Map<String, DeliveredFile> buildFileVersionsTheCheckoutWasEditedOn(Map<String, ReleaseEntry> filesThePackDeliveredItself,
                                                                              Map<String, ReleaseEntry> filesTheReleaseRendered,
                                                                              Map<String, RenderedFile> storedSourceOfEachRenderedFile) {
        Map<String, DeliveredFile> fileVersionsTheCheckoutWasEditedOn = new HashMap<>();
        // Look at every file the pack delivered itself.
        for (Map.Entry<String, ReleaseEntry> storedFile : filesThePackDeliveredItself.entrySet()) {
            String storedPath = storedFile.getKey();
            RenderedFile storedSource = storedSourceOfEachRenderedFile.get(storedPath);
            // A file delivered as stored is its own version; a rendered file is its stored source, if any.
            if (!filesTheReleaseRendered.containsKey(storedPath)) {
                fileVersionsTheCheckoutWasEditedOn.put(storedPath, deliveryMapper.toDeliveredFile(storedFile.getValue()));
            } else if (storedSource != null) {
                fileVersionsTheCheckoutWasEditedOn.put(storedPath, deliveryMapper.toDeliveredFile(storedSource));
            }
        }
        return fileVersionsTheCheckoutWasEditedOn;
    }

    /** The proposed files, each at the path the pack stores it at, in the order they were proposed. */
    private List<ProposalFileRequest> buildProposedFilesAtThePathsThePackStoresThem(List<ProposalFileRequest> files,
                                                                                   Map<String, String> pathThePackStoresEachFileAt) {
        List<ProposalFileRequest> proposedFiles = new ArrayList<>();
        // Move every proposed file to the path the pack stores it at.
        for (ProposalFileRequest file : files) {
            proposedFiles.add(deliveryMapper.toStoredFile(file, pathThePackStoresEachFileAt.get(file.path())));
        }
        return proposedFiles;
    }

    /** The web page where reviewers find the proposal. */
    private String buildReviewLink(UUID versionId) {
        String webUrl = deliveryProposalProperties.webUrl();
        String origin;
        // A configured address may end in a slash; the review path brings its own.
        if (webUrl.endsWith(DeliveryConstant.URL_PATH_SEPARATOR)) {
            origin = webUrl.substring(0, webUrl.length() - DeliveryConstant.URL_PATH_SEPARATOR.length());
        } else {
            origin = webUrl;
        }
        return origin + DeliveryConstant.REVIEW_PATH + versionId;
    }
}
