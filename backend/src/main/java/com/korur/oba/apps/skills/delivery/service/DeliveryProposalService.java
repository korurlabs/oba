package com.korur.oba.apps.skills.delivery.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.delivery.dto.request.DeliveryProposalRequest;
import com.korur.oba.apps.skills.delivery.dto.response.DeliveryProposalResponse;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;

/**
 * A change proposed from a checkout with a machine token, as oba skills propose sends it. The proposer is
 * the user of the token, so a proposal is reviewed under the same rules as a
 * change made in the web app: never by its proposer, and by an OWNER when it is executable.
 *
 * It reads the release through {@link com.korur.oba.apps.skills.release.service.ReleaseQueryService},
 * the owning pack through {@link com.korur.oba.apps.skills.pack.service.PackQueryService}, and writes the CLI draft
 * through {@link com.korur.oba.apps.skills.version.service.VersionService#propose}. Called by
 * {@link com.korur.oba.apps.skills.delivery.controller.DeliveryController}.
 */
public interface DeliveryProposalService {

    /**
     * Resolves the checkout's repository, the release the files were edited on and the one pack
     * that owns the proposed paths, then creates its CLI draft and submits it for review. A path
     * belongs to the pack whose version the release delivered it from. A path the release did not
     * deliver belongs to the mounted pack whose namespace or folder AGENTS.md holds it, else to the
     * deepest pack the repository composes at its root. A mounted pack's folder AGENTS.md is stored
     * as AGENTS.md.
     *
     * A request that names a receiving pack (the targetPackId field) sends every path to that pack
     * instead, so a child pack overrides a file its parent pack delivers. Three checks hold, each refused
     * with SKL_CFG_040: the release the checkout was edited on delivers the receiving pack, at the root
     * or in a mounted folder (a pack the organization does not have is not delivered either, so it is
     * refused the same way); the receiving pack inherits every file it would override, that is each
     * file comes from the receiving pack or one of its parent packs; and a mounted receiving pack takes
     * only files inside its own folder, never a new file at the repository root. An overridden path is
     * checked for a meanwhile change against no file in the receiving pack, and against the parent
     * pack: the file must be the same in the nearest parent pack's current version as in the version
     * the release delivered, or the parent pack's newer change would be dropped. The draft records
     * that current version as the base the reviewer compares with.
     *
     * The machine token chain has already refused a token whose user no longer acts in the
     * organization with the Skills app, so the user of the token is the proposer. An agent is refused
     * before anything is looked up or written.
     *
     * @param principal the machine token's principal
     * @param request   the remote, the release number, the reason, the files and the optional receiving pack
     * @return the proposal in review with its review page
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException AGT_SEC_002 when the
     *         user of the token is an agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 for an
     *         unknown repository or release number
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_CFG_019 when
     *         the paths come from several packs (errorValues owners), or a new path has no single
     *         deepest root pack (errorValues candidates), SKL_CFG_040 when the receiving pack cannot take
     *         the paths (errorValues targetPackId and owners, the refused paths by the pack that holds
     *         them now or root), GEN_VAL_001 for a path named twice, and
     *         the refusals of {@link com.korur.oba.apps.skills.version.service.VersionService#propose}
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_CFG_002 when a
     *         parent pack of the receiving pack changed an overridden file since the release
     *         (errorValues conflicts, currentVersionId null)
     */
    DeliveryProposalResponse propose(MachinePrincipal principal, DeliveryProposalRequest request);
}
