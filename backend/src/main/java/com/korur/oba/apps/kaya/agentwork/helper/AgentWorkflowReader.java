package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentWorkflowConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentWorkflowServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentWorkflowRef;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;
import com.korur.oba.apps.kaya.workflow.dto.response.WorkflowDetailResponse;
import com.korur.oba.apps.kaya.workflow.entity.Workflow;
import com.korur.oba.apps.kaya.workflow.service.WorkflowQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.FileHashUtil;

/**
 * Reads the loop workflow a run follows from the organization's packs.
 *
 * A run's workflow is the file .agents/workflows/{name}.md of the packs every repository of the
 * organization composes at its root: the required packs and their ancestors, each at its current version,
 * the newest approved one. A workflow therefore changes only through a reviewed and approved pack version,
 * never through the checkout of the branch the run works on. Of the packs that deliver the file, the
 * deepest wins, as it does when a repository is composed, and packs of one depth are taken by name, so the
 * answer is stable.
 */
@Component
@RequiredArgsConstructor
public class AgentWorkflowReader {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentWorkflowReader.class);

    private final PackQueryService packQueryService;
    private final VersionQueryService versionQueryService;
    private final WorkflowQueryService workflowQueryService;
    private final LoggingService loggingService;

    /**
     * Finds the workflow a run of the kind is served now.
     *
     * @param organizationId the organization of the run
     * @param kind           the kind of the run
     * @return the workflow with its text, or empty when no required pack delivers it or the deepest pack
     *         that delivers it has a blank text, which has no steps for a session to follow
     */
    public Optional<ServedWorkflow> findActive(UUID organizationId, AgentRunKind kind) {
        String name = AgentWorkflowConstant.WORKFLOW_OF_KIND.get(kind);
        String relativePath = name + AgentWorkflowConstant.WORKFLOW_FILE_EXTENSION;
        List<UUID> requiredPackIds = packQueryService.getRequiredPackIds(organizationId);
        for (RootPack candidate : rootPacks(organizationId, requiredPackIds)) {
            UUID versionId = candidate.pack().getCurrentVersionId();
            if (versionId == null) {
                continue;
            }
            Optional<Workflow> workflow = workflowQueryService.getEntitiesByVersionId(organizationId, versionId).stream()
                    .filter((Workflow found) -> relativePath.equals(found.getRelativePath()))
                    .findFirst();
            if (workflow.isPresent()) {
                ServedWorkflow served = served(organizationId, workflow.get().getId(), name);
                if (served.workflow().content().isBlank()) {
                    loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentWorkflowServiceLogConstant.WORKFLOW_BLANK,
                            organizationId, name, candidate.pack().getId(), versionId, workflow.get().getId());
                    return Optional.empty();
                }
                loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, AgentWorkflowServiceLogConstant.WORKFLOW_SERVED,
                        organizationId, name, candidate.pack().getId(), versionId, workflow.get().getId());
                return Optional.of(served);
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentWorkflowServiceLogConstant.WORKFLOW_NOT_IN_PACKS,
                organizationId, name, requiredPackIds.size());
        return Optional.empty();
    }

    /**
     * Reads the workflow a started run recorded, which its brief keeps serving after a newer pack version
     * is approved.
     *
     * @param organizationId the organization of the run
     * @param workflowId     the workflow the run's start recorded
     * @param kind           the kind of the run, which names the workflow
     * @return the workflow with its text
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_NF_001 when the
     *         organization has no such workflow
     */
    public ServedWorkflow getServed(UUID organizationId, UUID workflowId, AgentRunKind kind) {
        return served(organizationId, workflowId, AgentWorkflowConstant.WORKFLOW_OF_KIND.get(kind));
    }

    private ServedWorkflow served(UUID organizationId, UUID workflowId, String name) {
        WorkflowDetailResponse workflow = workflowQueryService.getWorkflow(organizationId, workflowId);
        Integer versionNumber = versionQueryService.getEntityById(organizationId, workflow.versionId()).getNumber();
        String sha256 = FileHashUtil.sha256Hex(workflow.content().getBytes(StandardCharsets.UTF_8));
        return new ServedWorkflow(workflowId, new AgentWorkflowRef(name, versionNumber, workflow.content(), sha256));
    }

    /**
     * The required packs with their ancestors, deepest first and by name within one depth. A pack shared
     * by two chains is listed once.
     */
    private List<RootPack> rootPacks(UUID organizationId, List<UUID> requiredPackIds) {
        Set<UUID> listed = new HashSet<>();
        List<RootPack> packs = new ArrayList<>();
        for (UUID requiredPackId : requiredPackIds) {
            List<Pack> chain = packQueryService.getChain(organizationId, requiredPackId);
            for (int depth = 0; depth < chain.size(); depth++) {
                Pack pack = chain.get(depth);
                if (listed.add(pack.getId())) {
                    packs.add(new RootPack(pack, depth));
                }
            }
        }
        packs.sort(Comparator.comparingInt(RootPack::depth).reversed()
                .thenComparing((RootPack candidate) -> candidate.pack().getName()));
        return packs;
    }

    /**
     * A workflow as a run is served it.
     *
     * @param workflowId the stored workflow file, which the run records at its start
     * @param workflow   the name, pack version number, text and SHA-256 the brief serves
     */
    public record ServedWorkflow(UUID workflowId, AgentWorkflowRef workflow) {
    }

    private record RootPack(Pack pack, int depth) {
    }
}
