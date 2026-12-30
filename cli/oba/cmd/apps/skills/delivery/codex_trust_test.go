package delivery

import (
	"context"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/install"
	"github.com/korurlabs/oba-cli/internal/apps/skills/seed"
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

func TestCheckCodexTrust_linkedWorktreeTakesTheTrustOfItsMainCheckout(t *testing.T) {
	main := t.TempDir()
	gitIn := func(dir string, args ...string) {
		t.Helper()
		cmd := exec.Command("git", append([]string{"-C", dir, "-c", "user.name=t", "-c", "user.email=t@example.com"}, args...)...)
		if out, err := cmd.CombinedOutput(); err != nil {
			t.Fatalf("git %v: %v: %s", args, err, out)
		}
	}
	gitIn(main, "init", "-q")
	gitIn(main, "commit", "-q", "--allow-empty", "-m", "first")
	main, err := filepath.EvalSymlinks(main)
	if err != nil {
		t.Fatal(err)
	}
	linked := filepath.Join(t.TempDir(), "linked")
	gitIn(main, "worktree", "add", "-q", linked)
	linked, err = filepath.EvalSymlinks(linked)
	if err != nil {
		t.Fatal(err)
	}
	writeTestFile(t, filepath.Join(linked, filepath.FromSlash(seed.CodexHooksPath)), "{}\n")
	codex := t.TempDir()
	t.Setenv("CODEX_HOME", codex)
	run := func() doctorCheck {
		t.Helper()
		d := &doctor{ctx: context.Background(), opts: install.Options{Home: t.TempDir()}, checkout: &delivery.Checkout{Root: linked}}
		d.checkCodexTrust()
		return checkNamed(t, d.report, "codex trust")
	}
	writeConfig := func(content string) {
		t.Helper()
		if err := os.WriteFile(filepath.Join(codex, "config.toml"), []byte(content), 0o600); err != nil {
			t.Fatal(err)
		}
	}

	d := &doctor{ctx: context.Background(), checkout: &delivery.Checkout{Root: linked}}
	roots, err := d.codexProjectRoots()
	if err != nil {
		t.Fatal(err)
	}
	if len(roots) < 2 || roots[0] != main || roots[1] != linked {
		t.Fatalf("roots = %q, want the main checkout %s first, then %s", roots, main, linked)
	}

	writeConfig("[projects.\"" + main + "\"]\ntrust_level = \"trusted\"\n" +
		"[hooks.state.\"" + main + "/.codex/hooks.json:pre_tool_use:0:0\"]\ntrusted_hash = \"abc\"\n")
	if check := run(); check.Status != checkOK || !strings.Contains(check.Detail, main) {
		t.Fatalf("trust keyed by the main checkout: %+v, want ok naming %s", check, main)
	}

	writeConfig("[projects.\"" + linked + "\"]\ntrust_level = \"trusted\"\n" +
		"[hooks.state.\"" + linked + "/.codex/hooks.json:pre_tool_use:0:0\"]\ntrusted_hash = \"abc\"\n")
	if check := run(); check.Status != checkOK {
		t.Fatalf("trust keyed by the worktree itself: %+v, want ok", check)
	}

	writeConfig("[projects.\"/elsewhere\"]\ntrust_level = \"trusted\"\n")
	if check := run(); check.Status != checkWarning || !strings.Contains(check.Detail, "start `codex` in "+main) {
		t.Fatalf("no trust for either root: %+v, want a warning naming the main checkout %s", check, main)
	}
}
