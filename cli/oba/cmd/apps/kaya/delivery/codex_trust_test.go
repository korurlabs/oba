package delivery

import (
	"context"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/install"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/seed"
)

func TestCodexTrustProblems(t *testing.T) {
	const root = "/work/app"
	trusted := "[projects.\"/work/app\"]\ntrust_level = \"trusted\"\n"
	approved := "[hooks.state.\"/work/app/.codex/hooks.json:pre_tool_use:0:0\"]\ntrusted_hash = \"abc\"\n"
	cases := map[string]struct {
		config string
		hooks  bool
		want   []string
	}{
		"no config":                    {"", true, []string{"until you trust it", "approve the hooks"}},
		"trusted, hooks approved":      {trusted + approved, true, nil},
		"trusted, hooks not approved":  {trusted, true, []string{"approve the hooks"}},
		"trusted, rules only":          {trusted, false, nil},
		"untrusted":                    {"[projects.\"/work/app\"]\ntrust_level = \"untrusted\"\n", false, []string{"until you trust it"}},
		"another project trusted":      {"[projects.\"/work/other\"]\ntrust_level = \"trusted\"\n", false, []string{"until you trust it"}},
		"approval of another project":  {trusted + strings.ReplaceAll(approved, "/work/app", "/work/other"), true, []string{"approve the hooks"}},
		"unrelated keys are tolerated": {"model = \"x\"\n[tui]\nnotifications = true\n" + trusted, false, nil},
	}
	for name, c := range cases {
		t.Run(name, func(t *testing.T) {
			problems, err := codexTrustProblems([]byte(c.config), []string{root}, c.hooks)
			if err != nil {
				t.Fatal(err)
			}
			if len(problems) != len(c.want) {
				t.Fatalf("problems = %q, want %d naming %q", problems, len(c.want), c.want)
			}
			for i, want := range c.want {
				if !strings.Contains(problems[i], want) {
					t.Errorf("problem %d = %q, want it to name %q", i, problems[i], want)
				}
			}
		})
	}
	if _, err := codexTrustProblems([]byte("projects = ["), []string{root}, false); err == nil {
		t.Error("a config that is not TOML was accepted")
	}
}

func TestCheckCodexTrust(t *testing.T) {
	root := t.TempDir()
	if out, err := exec.Command("git", "init", "-q", root).CombinedOutput(); err != nil {
		t.Fatalf("git init: %v: %s", err, out)
	}
	root, err := filepath.EvalSymlinks(root)
	if err != nil {
		t.Fatal(err)
	}
	codex := t.TempDir()
	t.Setenv("CODEX_HOME", codex)
	run := func() doctorCheck {
		t.Helper()
		d := &doctor{ctx: context.Background(), opts: install.Options{Home: t.TempDir()}, checkout: &delivery.Checkout{Root: root}}
		d.checkCodexTrust()
		return checkNamed(t, d.report, "codex trust")
	}

	if check := run(); check.Status != checkSkipped {
		t.Fatalf("without Codex files: %+v, want skipped", check)
	}

	writeTestFile(t, filepath.Join(root, filepath.FromSlash(seed.CodexHooksPath)), "{}\n")
	if check := run(); check.Status != checkWarning || !strings.Contains(check.Detail, "start `codex` in "+root) {
		t.Fatalf("without a Codex config: %+v, want a warning to trust %s", check, root)
	}

	config := "[projects.\"" + root + "\"]\ntrust_level = \"trusted\"\n" +
		"[hooks.state.\"" + root + "/.codex/hooks.json:pre_tool_use:0:0\"]\ntrusted_hash = \"abc\"\n"
	if err := os.WriteFile(filepath.Join(codex, "config.toml"), []byte(config), 0o600); err != nil {
		t.Fatal(err)
	}
	if check := run(); check.Status != checkOK {
		t.Fatalf("trusted and approved: %+v, want ok", check)
	}

	if err := os.WriteFile(filepath.Join(codex, "config.toml"), []byte("projects = ["), 0o600); err != nil {
		t.Fatal(err)
	}
	if check := run(); check.Status != checkWarning || !strings.Contains(check.Detail, "not valid TOML") {
		t.Fatalf("broken config: %+v, want a warning naming it", check)
	}
}
