package com.korur.oba.apps.kaya.render.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.List;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.kaya.render.enums.ToolLinkName;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The links a release derives from what it delivers: a link needs a delivered source and a free path,
 * and nothing else gives a link.
 */
class ToolLinksUnitTest {

    @Test
    void required_everyToolLink_isNeededByATool() {
        assertEquals(Set.of(ToolLinkName.values()), ToolLinks.required());
    }

    @Test
    void derivable_agentsDirectoryFileDelivered_givesTheRootAgentsFileLink() {
        assertEquals(List.of(ToolLinkName.ROOT_AGENTS_FILE), ToolLinks.derivable(Set.of(".agents/AGENTS.md")));
    }

    @Test
    void derivable_ruleDelivered_givesTheClaudeRulesLink() {
        assertEquals(List.of(ToolLinkName.CLAUDE_RULES), ToolLinks.derivable(Set.of(".agents/rules/core.md")));
    }

    @Test
    void derivable_guardrailAlone_givesTheClaudeRulesLink() {
        assertEquals(List.of(ToolLinkName.CLAUDE_RULES), ToolLinks.derivable(Set.of(".agents/rules/guardrails/git.md")));
    }

    @Test
    void derivable_noSource_givesNoLink() {
        assertTrue(ToolLinks.derivable(Set.of(".agents/roles/a.md", ".agents/AGENTS.md.bak", "docs/private/conventions/a.md")).isEmpty());
        assertTrue(ToolLinks.derivable(Set.of()).isEmpty());
    }

    @Test
    void derivable_regularRootAgentsFile_blocksOnlyItsOwnLink() {
        List<ToolLinkName> links = ToolLinks.derivable(Set.of("AGENTS.md", ".agents/AGENTS.md", ".agents/rules/core.md"));

        assertEquals(List.of(ToolLinkName.CLAUDE_RULES), links);
    }

    @Test
    void derivable_fileUnderTheLinkPath_blocksTheLink() {
        assertTrue(ToolLinks.derivable(Set.of(".claude/rules/x.md", ".agents/rules/core.md")).isEmpty());
    }

    @Test
    void derivable_bothSources_giveBothLinksInEnumOrder() {
        assertEquals(List.of(ToolLinkName.ROOT_AGENTS_FILE, ToolLinkName.CLAUDE_RULES),
                ToolLinks.derivable(Set.of(".agents/rules/a.md", ".agents/AGENTS.md")));
    }

    @Test
    void isSource_fileSourceMatchesOnlyItself_folderSourceMatchesBelow() {
        assertTrue(ToolLinks.isSource(ToolLinkName.ROOT_AGENTS_FILE, ".agents/AGENTS.md"));
        assertFalse(ToolLinks.isSource(ToolLinkName.ROOT_AGENTS_FILE, ".agents/AGENTS.md.bak"));
        assertTrue(ToolLinks.isSource(ToolLinkName.CLAUDE_RULES, ".agents/rules/a/b.md"));
        assertFalse(ToolLinks.isSource(ToolLinkName.CLAUDE_RULES, ".agents/rulesx/a.md"));
        assertFalse(ToolLinks.isSource(ToolLinkName.CLAUDE_RULES, null));
    }
}
