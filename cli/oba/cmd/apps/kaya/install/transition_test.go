package install

import (
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"
)

// setUpUnderKayaName gives the machine of hookedCheckout what an install under the former kaya
// name wrote: its git hooks, its shell block, its launcher links in the install folder and on
// PATH, and its cloud marker folder. It returns the two links and the folder.
func setUpUnderKayaName(t *testing.T, oba string) (string, string, string) {
	t.Helper()
	for _, event := range []string{"pre-commit", "post-checkout"} {
		for key, value := range map[string]string{
			"hook.kaya-" + event + ".command": oba + " kaya git-hook " + event,
			"hook.kaya-" + event + ".event":   event,
		} {
			if out, err := exec.Command("git", "config", "--global", key, value).CombinedOutput(); err != nil {
				t.Fatalf("git config %s: %v\n%s", key, err, out)
			}
		}
	}
	home := os.Getenv("HOME")
	block := "export EDITOR=vim\n\n# >>> oba kaya >>>\nclaude() { " + oba + " kaya launch claude \"$@\"; }\n# <<< oba kaya <<<\n"
	if err := os.WriteFile(filepath.Join(home, ".bashrc"), []byte(block), 0o600); err != nil {
		t.Fatal(err)
	}
	installed := filepath.Join(home, ".local", "share", "oba", "bin", "oba-kaya-launch")
	onPath := filepath.Join(filepath.Dir(oba), "oba-kaya-launch")
	for _, link := range []string{installed, onPath} {
		if err := os.MkdirAll(filepath.Dir(link), 0o750); err != nil {
			t.Fatal(err)
		}
		if err := os.Symlink(oba, link); err != nil {
			t.Fatal(err)
		}
	}
	etc := filepath.Join(t.TempDir(), "oba-kaya")
	if err := os.MkdirAll(etc, 0o750); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(etc, "cloud"), []byte("0.7.0\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	previous := kayaEtcDir
	kayaEtcDir = etc
	t.Cleanup(func() { kayaEtcDir = previous })
	return installed, onPath, etc
}

func TestInstall_writesOnlyTheSkillsNamesAndRemovesWhatTheKayaNameLeft(t *testing.T) {
	_, _, oba, _ := hookedCheckout(t)
	installed, onPath, etc := setUpUnderKayaName(t, oba)
	gitConfig := os.Getenv("GIT_CONFIG_GLOBAL")
	before := readText(t, gitConfig)

	out, err := run(t, "--dry-run")
	if err != nil {
		t.Fatalf("install --dry-run: %v\n%s", err, out)
	}
	for _, want := range []string{
		"Would remove the git hook hook.kaya-pre-commit in the global git config",
		"Would remove the git hook hook.kaya-post-checkout in the global git config",
		"Would remove the launcher link " + installed + "\n",
		"Would remove the launcher link " + onPath + "\n",
		"Would remove the folder " + etc + "\n",
	} {
		if !strings.Contains(out, want) {
			t.Fatalf("install --dry-run output lacks %q:\n%s", want, out)
		}
	}
	if readText(t, gitConfig) != before {
		t.Fatal("install --dry-run changed the global git config")
	}

	out, err = run(t)
	if err != nil {
		t.Fatalf("install: %v\n%s", err, out)
	}
	for _, want := range []string{
		"Removed the git hook hook.kaya-pre-commit in the global git config",
		"Removed the git hook hook.kaya-post-checkout in the global git config",
		"Removed the launcher link " + installed + "\n",
		"Removed the launcher link " + onPath + "\n",
		"Removed the folder " + etc + "\n",
	} {
		if !strings.Contains(out, want) {
			t.Fatalf("install output lacks %q:\n%s", want, out)
		}
	}

	config := readText(t, gitConfig)
	if strings.Contains(config, "kaya") || !strings.Contains(config, "[hook \"skills-pre-commit\"]") ||
		!strings.Contains(config, oba+" skills git-hook pre-commit") || !strings.Contains(config, oba+" skills git-hook post-checkout") {
		t.Fatalf("global git config after install:\n%s", config)
	}
	rc := readText(t, filepath.Join(os.Getenv("HOME"), ".bashrc"))
	if strings.Contains(rc, "kaya") || strings.Count(rc, "# >>> oba skills >>>") != 1 ||
		!strings.Contains(rc, "claude() { "+oba+` skills launch claude "$@"; }`) || !strings.HasPrefix(rc, "export EDITOR=vim\n") {
		t.Fatalf(".bashrc after install:\n%s", rc)
	}
	for _, gone := range []string{installed, onPath, etc} {
		if _, err := os.Lstat(gone); !os.IsNotExist(err) {
			t.Fatalf("%s is still there (%v)", gone, err)
		}
	}
	link := filepath.Join(os.Getenv("HOME"), ".local", "share", "oba", "bin", "oba-skills-launch")
	if target, err := os.Readlink(link); err != nil || target != oba {
		t.Fatalf("%s links to %q (%v)", link, target, err)
	}

	out, err = run(t)
	if err != nil || strings.Contains(out, "Removed ") || strings.Contains(out, "the global git config: set") {
		t.Fatalf("a second install still changes the machine: %v\n%s", err, out)
	}
}
