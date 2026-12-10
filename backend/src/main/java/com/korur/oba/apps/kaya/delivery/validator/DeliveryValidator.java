package com.korur.oba.apps.kaya.delivery.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.delivery.constant.DeliveryConstant;
import com.korur.oba.apps.kaya.delivery.constant.DeliveryExceptionLogConstant;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.validation.helper.MountPaths;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Refuses a proposal from a checkout that names a pack the proposed paths cannot go to. A member
 * names the pack to override a file a parent pack delivers from a child pack the repository
 * composes, so the change stays in the child and never lands in an unrelated pack. Each refusal is
 * logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class DeliveryValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeliveryValidator.class);

    private final PackQueryService packQueryService;
    private final LoggingService loggingService;

    /**
     * Ensures that the pack a proposal names can hold every proposed path. Without a named pack
     * every path goes to the pack that owns it, and there is nothing to check.
     *
     * Steps:
     * 1. Find the named pack among the packs the release composes, at the root or in a mount folder.
     * 2. Find the packs it may override: the pack itself and every parent above it. A pack the release
     *    does not compose overrides nothing, so an unknown pack is refused here as well, not as missing.
     * 3. Refuse every path when the release does not compose the pack.
     * 4. Refuse a delivered path whose delivering pack is not one the named pack may override.
     * 5. Refuse a new path no mounted pack holds when the named pack is mounted, since such a path
     *    belongs at the repository root.
     * 6. Refuse, for a mounted pack, every path outside its namespace.
     * 7. When a path is refused, log the refusal and throw 422 KAY_CFG_040 with the refused paths
     *    by the pack that holds them now.
     *
     * Example: the repository composes child pack oba, whose parent is korur.
     * - oba is named for a rule korur delivered: the check passes, oba overrides the rule.
     * - oba is named for a rule pack kagi delivered: refused, oba is not below kagi.
     * - kagi is named, but the release does not compose it: every path is refused.
     *
     * @param organizationId the organization of the release
     * @param targetPackId   the pack the proposal names; null when it names none
     * @param release        the release the files were edited on
     * @param pathOwners     each proposed path with the pack that holds it now: the delivering pack, the
     *                       mounted pack whose namespace holds a new path, or null for a new path at the
     *                       repository root
     * @throws ValidationException {@link ExceptionDomainKayaError#DELIVERY_PROPOSAL_TARGET_PACK_REFUSED}
     */
    public void ensureTargetPackHoldsPaths(UUID organizationId, UUID targetPackId, Release release,
                                           Map<String, UUID> pathOwners) {
        // Without a named pack every path goes to the pack that owns it.
        if (targetPackId == null) {
            return;
        }
        // Where the release composes the named pack, or null when it does not compose it.
        PackVersionEntry composed = findComposedPack(release, targetPackId);
        // The packs whose files the named pack may override: itself and its parents; none when the
        // release does not compose it, which also keeps an unknown pack from reading as missing.
        Set<UUID> overridable = findOverridablePacks(organizationId, composed);
        // The name that sets the namespace of a mounted pack; null for a pack at the root.
        String mountedName = findMountedName(organizationId, composed);
        // The paths the named pack cannot hold, by the pack that holds them now.
        Map<String, List<String>> refused = selectRefusedPaths(pathOwners, composed, overridable, mountedName);
        if (refused.isEmpty()) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DeliveryExceptionLogConstant.PROPOSAL_TARGET_PACK_REFUSED,
                targetPackId, release.getId(), organizationId, refused.size());
        throw new ValidationException(ExceptionDomainKayaError.DELIVERY_PROPOSAL_TARGET_PACK_REFUSED,
                Map.of(DeliveryConstant.FIELD_TARGET_PACK_ID, targetPackId.toString(),
                        DeliveryConstant.FIELD_OWNERS, refused));
    }

    /** The release's entry of the pack, ancestors included; null when the release does not compose it. */
    private static PackVersionEntry findComposedPack(Release release, UUID packId) {
        if (release.getPackVersions() == null) {
            return null;
        }
        for (PackVersionEntry entry : release.getPackVersions()) {
            if (entry.packId().equals(packId)) {
                return entry;
            }
        }
        return null;
    }

    private Set<UUID> findOverridablePacks(UUID organizationId, PackVersionEntry composed) {
        Set<UUID> overridable = new HashSet<>();
        if (composed == null) {
            return overridable;
        }
        for (Pack pack : packQueryService.getChain(organizationId, composed.packId())) {
            overridable.add(pack.getId());
        }
        return overridable;
    }

    private String findMountedName(UUID organizationId, PackVersionEntry composed) {
        if (composed == null || composed.rootPath() == null) {
            return null;
        }
        return packQueryService.getEntityById(organizationId, composed.packId()).getName();
    }

    /**
     * The paths the named pack cannot hold, keyed by the id of the pack that holds each now, or by
     * root for a new path that belongs at the repository root. Every path when the release does
     * not compose the named pack.
     */
    private static Map<String, List<String>> selectRefusedPaths(Map<String, UUID> pathOwners, PackVersionEntry composed,
                                                                Set<UUID> overridable, String mountedName) {
        Map<String, List<String>> refused = new LinkedHashMap<>();
        for (Map.Entry<String, UUID> pathOwner : pathOwners.entrySet()) {
            String path = pathOwner.getKey();
            UUID owner = pathOwner.getValue();
            boolean holdable;
            if (composed == null) {
                holdable = false;
            } else if (owner == null) {
                holdable = composed.rootPath() == null;
            } else {
                holdable = overridable.contains(owner);
            }
            if (holdable && mountedName != null) {
                holdable = MountPaths.isInNamespace(path, mountedName, composed.rootPath());
            }
            if (holdable) {
                continue;
            }
            String ownerKey = DeliveryConstant.OWNER_ROOT;
            if (owner != null) {
                ownerKey = owner.toString();
            }
            List<String> paths = refused.get(ownerKey);
            if (paths == null) {
                paths = new ArrayList<>();
                refused.put(ownerKey, paths);
            }
            paths.add(path);
        }
        return refused;
    }
}
