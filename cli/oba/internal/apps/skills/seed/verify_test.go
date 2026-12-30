package seed

import (
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
)

func TestCompare_skillsWrittenPathsMissingBeforeTheCutOverAreByDesign(t *testing.T) {
	release := client.Release{Files: []client.ReleaseEntry{
		{Path: RootAgentsLink, Mode: client.ModeSymlink, Target: ".agents/AGENTS.md"},
		{Path: ClaudeRulesLink, Mode: client.ModeSymlink, Target: "../.agents/rules"},
		{Path: CodexHooksPath, Mode: client.ModeFile, SHA256: "aa"},
		{Path: ".agents/AGENTS.md", Mode: client.ModeFile, SHA256: "bb"},
	}}

	before := Compare(release, map[string]Entry{}, false)
	after := Compare(release, map[string]Entry{}, true)

	byDesign := map[string]bool{}
	for _, mismatch := range before {
		byDesign[mismatch.Path] = mismatch.ByDesign
	}
	want := map[string]bool{RootAgentsLink: true, ClaudeRulesLink: true, CodexHooksPath: true, ".agents/AGENTS.md": false}
	if len(before) != len(want) {
		t.Fatalf("mismatches = %+v", before)
	}
	for path, designed := range want {
		if byDesign[path] != designed {
			t.Errorf("%s by design = %v, want %v", path, byDesign[path], designed)
		}
	}
	for _, mismatch := range after {
		if mismatch.ByDesign {
			t.Errorf("after the cut-over %s is by design; the disk is Skills' output", mismatch.Path)
		}
	}
}

func TestCompare_aRegularRootAgentsFileIsNeverByDesign(t *testing.T) {
	release := client.Release{Files: []client.ReleaseEntry{{Path: RootAgentsLink, Mode: client.ModeFile, SHA256: "aa"}}}
	mismatches := Compare(release, map[string]Entry{}, false)
	if len(mismatches) != 1 || mismatches[0].ByDesign {
		t.Fatalf("mismatches = %+v, want the missing root AGENTS.md file", mismatches)
	}
}
