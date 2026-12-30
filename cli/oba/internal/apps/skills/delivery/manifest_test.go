package delivery

import (
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/seed"
)

func TestIsRegularPath(t *testing.T) {
	for path, want := range map[string]bool{
		SettingsPath:                    true,
		seed.CodexHooksPath:             true,
		seed.CodexRulesPath:             true,
		".codex/rules/other.rules":      false,
		".agents/AGENTS.md":             false,
		".claude/settings.local.json":   false,
		".agents/rules/guardrails/x.md": false,
	} {
		if got := IsRegularPath(path); got != want {
			t.Errorf("IsRegularPath(%s) = %v, want %v", path, got, want)
		}
	}
}

func TestSync_placesTheCodexFilesAsRegularFiles(t *testing.T) {
	f := newFixture(t)
	hooks := "{\n  \"hooks\": {}\n}\n"
	rules := "prefix_rule(pattern=[\"git\", \"push\"], decision=\"forbidden\")\n"
	files := append(baseFiles("v1\n"),
		spec{path: seed.CodexHooksPath, content: hooks},
		spec{path: seed.CodexRulesPath, content: rules})
	f.release(1, files)

	out := f.sync(Pin)

	if !out.Switched || out.Active != 1 {
		t.Fatalf("outcome = %+v", out)
	}
	for path, want := range map[string]string{seed.CodexHooksPath: hooks, seed.CodexRulesPath: rules} {
		info, err := os.Lstat(filepath.Join(f.root, path))
		if err != nil || !info.Mode().IsRegular() {
			t.Fatalf("%s is not a regular file: %v", path, err)
		}
		if got := f.read(path); got != want {
			t.Fatalf("%s = %q, want %q", path, got, want)
		}
	}

	if err := os.WriteFile(filepath.Join(f.root, seed.CodexRulesPath), []byte("# emptied\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	problems := f.d.Checkout.Inspect(mustActive(t, f).Manifest, f.d.Cache)
	if len(problems) != 1 || problems[0].Path != seed.CodexRulesPath {
		t.Fatalf("problems = %v, want the changed rules file", problems)
	}

	f.release(2, baseFiles("v1\n"))
	if out = f.sync(Force); !out.Switched || out.Active != 2 {
		t.Fatalf("outcome = %+v", out)
	}
	for _, path := range []string{seed.CodexHooksPath, seed.CodexRulesPath} {
		if _, err := os.Lstat(filepath.Join(f.root, path)); !os.IsNotExist(err) {
			t.Errorf("%s outlived the release that dropped it: %v", path, err)
		}
	}
}

func TestFileProblem_refusesACodexFileAsALink(t *testing.T) {
	for _, path := range []string{seed.CodexHooksPath, seed.CodexRulesPath} {
		link := ManifestFile{Path: path, Mode: ModeSymlink, Target: "../.agents/x"}
		if problem := fileProblem(link); !strings.Contains(problem, "never a link") {
			t.Errorf("fileProblem(%s as a link) = %q, want it refused", path, problem)
		}
		file := ManifestFile{Path: path, Mode: ModeFile, SHA256: strings.Repeat("a", 64)}
		if problem := fileProblem(file); problem != "" {
			t.Errorf("fileProblem(%s) = %q, want none", path, problem)
		}
	}
}
