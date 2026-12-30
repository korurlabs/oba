package com.korur.oba.apps.skills.render.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentsfile.enums.AgentsFilePlacement;
import com.korur.oba.apps.skills.render.dto.internal.DeliveryPathInternal;
import com.korur.oba.apps.skills.render.enums.FileKind;
import com.korur.oba.apps.skills.render.enums.ProviderShortcutName;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeliveryPathsUnitTest {

    @Test
    void classify_deliveredPaths_returnsTheirKind() {
        assertEquals(FileKind.AGENTS_FILE, DeliveryPaths.classify("AGENTS.md", null).orElseThrow().kind());
        assertEquals(AgentsFilePlacement.MOUNT_ROOT,
                DeliveryPaths.classify("projects/skills/AGENTS.md", "projects/skills").orElseThrow().placement());
        assertEquals(FileKind.RULE, DeliveryPaths.classify(".agents/rules/10-backend.md", null).orElseThrow().kind());
        assertEquals("10-backend.md", DeliveryPaths.classify(".agents/rules/10-backend.md", null).orElseThrow().relativePath());
        assertEquals(FileKind.GUARDRAIL, DeliveryPaths.classify(".agents/rules/guardrails/protect-secrets.md", null).orElseThrow().kind());
        assertEquals("protect-secrets.md",
                DeliveryPaths.classify(".agents/rules/guardrails/protect-secrets.md", null).orElseThrow().relativePath());
        assertEquals(FileKind.HOOK, DeliveryPaths.classify(".agents/hooks/guard.sh", null).orElseThrow().kind());
        assertEquals(FileKind.SETTINGS, DeliveryPaths.classify(".claude/settings.json", null).orElseThrow().kind());
        assertEquals(FileKind.SKILL, DeliveryPaths.classify(".agents/skills/shadcn/assets/a.png", null).orElseThrow().kind());
        assertEquals(FileKind.SKILL_LINK, DeliveryPaths.classify(".claude/skills/shadcn", null).orElseThrow().kind());
        assertEquals(FileKind.CONVENTION,
                DeliveryPaths.classify("docs/private/conventions/backend/naming.md", null).orElseThrow().kind());
    }

    @Test
    void classify_undeliveredPaths_returnsEmpty() {
        assertTrue(DeliveryPaths.classify("src/Main.java", null).isEmpty());
        assertTrue(DeliveryPaths.classify(".agents/rules/notes.txt", null).isEmpty());
        assertTrue(DeliveryPaths.classify("projects/skills/AGENTS.md", null).isEmpty());
        assertTrue(DeliveryPaths.classify(".agents/pipelines/feature.yaml", null).isEmpty());
        assertTrue(DeliveryPaths.classify(".agents/pipelines/skills/feature.yaml", null).isEmpty());
        assertTrue(DeliveryPaths.classify(".agents/pipelines/feature.yml", null).isEmpty());
        assertTrue(DeliveryPaths.classify(".agents/pipelines/feature.md", null).isEmpty());
        assertTrue(DeliveryPaths.classify(".claude/skills/shadcn/SKILL.md", null).isEmpty());
        assertTrue(DeliveryPaths.classify(".mcp.json", null).isEmpty());
    }

    @Test
    void classify_providerShortcutAsSymlink_isTheProviderShortcut() {
        for (ProviderShortcutName name : ProviderShortcutName.values()) {
            DeliveryPathInternal delivery = DeliveryPaths.classify(DeliveryPaths.providerShortcutPath(name), null, true).orElseThrow();
            assertEquals(FileKind.PROVIDER_SHORTCUT, delivery.kind(), name.name());
            assertEquals(name, delivery.providerShortcut());
            assertNull(delivery.entityKind(null), name.name());
        }
    }

    @Test
    void classify_agentsFileAsFile_isTheRootAgentsFile() {
        DeliveryPathInternal delivery = DeliveryPaths.classify("AGENTS.md", null, false).orElseThrow();

        assertEquals(FileKind.AGENTS_FILE, delivery.kind());
        assertEquals(AgentsFilePlacement.ROOT, delivery.placement());
        assertNull(delivery.providerShortcut());
    }

    @Test
    void classify_claudeLinksAsFiles_stayProviderShortcutsAndNothingBelowThemIsDelivered() {
        assertEquals(FileKind.PROVIDER_SHORTCUT, DeliveryPaths.classify(".claude/rules", null, false).orElseThrow().kind());
        assertTrue(DeliveryPaths.classify(".claude/templates", null, true).isEmpty());
        assertTrue(DeliveryPaths.classify(".claude/rules/x.md", null, false).isEmpty());
        assertTrue(DeliveryPaths.classify(".claude/templates/HANDOFF.md", null, true).isEmpty());
    }

    @Test
    void providerShortcutOf_fixedPaths_returnTheirNameAndTarget() {
        assertEquals(ProviderShortcutName.ROOT_AGENTS_FILE, DeliveryPaths.providerShortcutOf("AGENTS.md").orElseThrow());
        assertEquals(ProviderShortcutName.CLAUDE_RULES, DeliveryPaths.providerShortcutOf(".claude/rules").orElseThrow());
        assertEquals(".agents/AGENTS.md", DeliveryPaths.providerShortcutTarget(ProviderShortcutName.ROOT_AGENTS_FILE));
        assertEquals("../.agents/rules", DeliveryPaths.providerShortcutTarget(ProviderShortcutName.CLAUDE_RULES));
        assertTrue(DeliveryPaths.providerShortcutOf(".agents/AGENTS.md").isEmpty());
    }
}
