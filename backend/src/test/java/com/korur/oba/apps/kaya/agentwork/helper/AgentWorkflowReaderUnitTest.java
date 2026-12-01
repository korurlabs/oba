package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.helper.AgentWorkflowReader.ServedWorkflow;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;
import com.korur.oba.apps.kaya.workflow.dto.response.WorkflowDetailResponse;
import com.korur.oba.apps.kaya.workflow.entity.Workflow;
import com.korur.oba.apps.kaya.workflow.service.WorkflowQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.FileHashUtil;

@ExtendWith(MockitoExtension.class)
class AgentWorkflowReaderUnitTest {

    @Mock
    private PackQueryService packQueryService;
    @Mock
    private VersionQueryService versionQueryService;
    @Mock
    private WorkflowQueryService workflowQueryService;

    private AgentWorkflowReader reader;

    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        reader = new AgentWorkflowReader(packQueryService, versionQueryService, workflowQueryService,
                new LoggingService());
    }

    private Pack pack(String name, UUID versionId) {
        return Pack.builder().id(UUID.randomUUID()).organizationId(organizationId).name(name)
                .currentVersionId(versionId).build();
    }

    private Workflow workflow(UUID versionId, String relativePath) {
        return Workflow.builder().id(UUID.randomUUID()).organizationId(organizationId).versionId(versionId)
                .relativePath(relativePath).build();
    }

    private void serve(Workflow workflow, String content, int versionNumber) {
        WorkflowDetailResponse detail = new WorkflowDetailResponse(workflow.getId(), workflow.getVersionId(),
                workflow.getRelativePath(), null, content.length(), content, null, null);
        when(workflowQueryService.getWorkflow(organizationId, workflow.getId())).thenReturn(detail);
        when(versionQueryService.getEntityById(organizationId, workflow.getVersionId()))
                .thenReturn(Version.builder().id(workflow.getVersionId()).number(versionNumber).build());
    }

    @Test
    void findActive_requiredPackDeliversTheWorkflow_servesItWithItsSha256() {
        UUID versionId = UUID.randomUUID();
        Pack root = pack("base", versionId);
        Workflow plan = workflow(versionId, "agent-run-plan.md");
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(List.of(root.getId()));
        when(packQueryService.getChain(organizationId, root.getId())).thenReturn(List.of(root));
        when(workflowQueryService.getEntitiesByVersionId(organizationId, versionId))
                .thenReturn(List.of(workflow(versionId, "other.md"), plan));
        serve(plan, "# Plan run", 4);

        ServedWorkflow served = reader.findActive(organizationId, AgentRunKind.PLAN).orElseThrow();

        assertEquals(plan.getId(), served.workflowId());
        assertEquals("agent-run-plan", served.workflow().name());
        assertEquals(4, served.workflow().versionNumber());
        assertEquals("# Plan run", served.workflow().content());
        assertEquals(FileHashUtil.sha256Hex("# Plan run".getBytes(StandardCharsets.UTF_8)),
                served.workflow().sha256());
    }

    @Test
    void findActive_ciFixRun_servesTheFixWorkflow() {
        UUID versionId = UUID.randomUUID();
        Pack root = pack("base", versionId);
        Workflow fix = workflow(versionId, "agent-run-fix.md");
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(List.of(root.getId()));
        when(packQueryService.getChain(organizationId, root.getId())).thenReturn(List.of(root));
        when(workflowQueryService.getEntitiesByVersionId(organizationId, versionId)).thenReturn(List.of(fix));
        serve(fix, "# Fix", 1);

        assertEquals("agent-run-fix", reader.findActive(organizationId, AgentRunKind.CI_FIX).orElseThrow()
                .workflow().name());
    }

    @Test
    void findActive_deepestPackWins() {
        UUID rootVersion = UUID.randomUUID();
        UUID leafVersion = UUID.randomUUID();
        Pack root = pack("base", rootVersion);
        Pack leaf = pack("team", leafVersion);
        Workflow rootBuild = workflow(rootVersion, "agent-run-build.md");
        Workflow leafBuild = workflow(leafVersion, "agent-run-build.md");
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(List.of(leaf.getId()));
        when(packQueryService.getChain(organizationId, leaf.getId())).thenReturn(List.of(root, leaf));
        lenient().when(workflowQueryService.getEntitiesByVersionId(organizationId, rootVersion))
                .thenReturn(List.of(rootBuild));
        when(workflowQueryService.getEntitiesByVersionId(organizationId, leafVersion)).thenReturn(List.of(leafBuild));
        serve(leafBuild, "# Leaf", 2);

        assertEquals(leafBuild.getId(), reader.findActive(organizationId, AgentRunKind.BUILD).orElseThrow()
                .workflowId());
    }

    @Test
    void findActive_deeperPackLacksTheFile_fallsBackToTheAncestor() {
        UUID rootVersion = UUID.randomUUID();
        UUID leafVersion = UUID.randomUUID();
        Pack root = pack("base", rootVersion);
        Pack leaf = pack("team", leafVersion);
        Workflow rootBuild = workflow(rootVersion, "agent-run-build.md");
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(List.of(leaf.getId()));
        when(packQueryService.getChain(organizationId, leaf.getId())).thenReturn(List.of(root, leaf));
        when(workflowQueryService.getEntitiesByVersionId(organizationId, leafVersion)).thenReturn(List.of());
        when(workflowQueryService.getEntitiesByVersionId(organizationId, rootVersion)).thenReturn(List.of(rootBuild));
        serve(rootBuild, "# Root", 7);

        assertEquals(rootBuild.getId(), reader.findActive(organizationId, AgentRunKind.BUILD).orElseThrow()
                .workflowId());
    }

    @Test
    void findActive_packsOfOneDepth_takenByName() {
        UUID versionA = UUID.randomUUID();
        UUID versionB = UUID.randomUUID();
        Pack alpha = pack("alpha", versionA);
        Pack beta = pack("beta", versionB);
        Workflow alphaPlan = workflow(versionA, "agent-run-plan.md");
        lenient().when(workflowQueryService.getEntitiesByVersionId(organizationId, versionB))
                .thenReturn(List.of(workflow(versionB, "agent-run-plan.md")));
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(List.of(beta.getId(), alpha.getId()));
        when(packQueryService.getChain(organizationId, beta.getId())).thenReturn(List.of(beta));
        when(packQueryService.getChain(organizationId, alpha.getId())).thenReturn(List.of(alpha));
        when(workflowQueryService.getEntitiesByVersionId(organizationId, versionA)).thenReturn(List.of(alphaPlan));
        serve(alphaPlan, "# Alpha", 1);

        assertEquals(alphaPlan.getId(), reader.findActive(organizationId, AgentRunKind.PLAN).orElseThrow()
                .workflowId());
    }

    @Test
    void findActive_packSharedByTwoChains_isReadOnce() {
        UUID rootVersion = UUID.randomUUID();
        Pack root = pack("base", rootVersion);
        Pack leafOne = pack("one", null);
        Pack leafTwo = pack("two", null);
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(List.of(leafOne.getId(), leafTwo.getId()));
        when(packQueryService.getChain(organizationId, leafOne.getId())).thenReturn(List.of(root, leafOne));
        when(packQueryService.getChain(organizationId, leafTwo.getId())).thenReturn(List.of(root, leafTwo));
        when(workflowQueryService.getEntitiesByVersionId(organizationId, rootVersion)).thenReturn(List.of());

        assertTrue(reader.findActive(organizationId, AgentRunKind.PLAN).isEmpty());
        verify(workflowQueryService).getEntitiesByVersionId(organizationId, rootVersion);
    }

    @Test
    void findActive_packWithoutApprovedVersion_isSkipped() {
        Pack unapproved = pack("base", null);
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(List.of(unapproved.getId()));
        when(packQueryService.getChain(organizationId, unapproved.getId())).thenReturn(List.of(unapproved));

        assertTrue(reader.findActive(organizationId, AgentRunKind.PLAN).isEmpty());
        verify(workflowQueryService, never()).getEntitiesByVersionId(any(), any());
    }

    @Test
    void findActive_noRequiredPack_returnsEmpty() {
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(List.of());

        assertTrue(reader.findActive(organizationId, AgentRunKind.BUILD).isEmpty());
    }

    @Test
    void findActive_noPackDeliversTheFile_returnsEmpty() {
        UUID versionId = UUID.randomUUID();
        Pack root = pack("base", versionId);
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(List.of(root.getId()));
        when(packQueryService.getChain(organizationId, root.getId())).thenReturn(List.of(root));
        when(workflowQueryService.getEntitiesByVersionId(organizationId, versionId))
                .thenReturn(List.of(workflow(versionId, "agent-run-build.md")));

        assertTrue(reader.findActive(organizationId, AgentRunKind.PLAN).isEmpty());
    }

    // An approved pack version may hold an empty workflow file. A blank text gives a session no steps, so the
    // run is refused as if no pack delivered the workflow, and the ancestor's text does not stand in for it,
    // because a repository composed from the packs gets the deeper, blank file too.
    @Test
    void findActive_deepestPackDeliversABlankWorkflow_returnsEmpty() {
        UUID rootVersion = UUID.randomUUID();
        UUID leafVersion = UUID.randomUUID();
        Pack root = pack("base", rootVersion);
        Pack leaf = pack("team", leafVersion);
        Workflow rootBuild = workflow(rootVersion, "agent-run-build.md");
        Workflow leafBuild = workflow(leafVersion, "agent-run-build.md");
        when(packQueryService.getRequiredPackIds(organizationId)).thenReturn(List.of(leaf.getId()));
        when(packQueryService.getChain(organizationId, leaf.getId())).thenReturn(List.of(root, leaf));
        lenient().when(workflowQueryService.getEntitiesByVersionId(organizationId, rootVersion))
                .thenReturn(List.of(rootBuild));
        when(workflowQueryService.getEntitiesByVersionId(organizationId, leafVersion)).thenReturn(List.of(leafBuild));
        serve(leafBuild, " \n\t\n", 2);

        assertTrue(reader.findActive(organizationId, AgentRunKind.BUILD).isEmpty());
        verify(workflowQueryService, never()).getWorkflow(organizationId, rootBuild.getId());
    }

    @Test
    void getServed_recordedWorkflow_servesItNamedAfterTheRunKind() {
        UUID versionId = UUID.randomUUID();
        Workflow fix = workflow(versionId, "agent-run-fix.md");
        serve(fix, "# Fix v1", 3);

        ServedWorkflow served = reader.getServed(organizationId, fix.getId(), AgentRunKind.FIX);

        assertEquals(fix.getId(), served.workflowId());
        assertEquals("agent-run-fix", served.workflow().name());
        assertEquals(3, served.workflow().versionNumber());
        assertEquals(FileHashUtil.sha256Hex("# Fix v1".getBytes(StandardCharsets.UTF_8)), served.workflow().sha256());
    }
}
