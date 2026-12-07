package guardrail

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestWrite_createsTheFileBelowTheDirectory(t *testing.T) {
	dir := t.TempDir()

	path, err := Write(dir, permission())

	want := filepath.Join(dir, ".agents", "rules", "guardrails", "protect-secrets.md")
	if err != nil || path != want {
		t.Fatalf("path = %q, err = %v", path, err)
	}
	content, err := os.ReadFile(path) // #nosec G304 -- a file the test wrote
	if err != nil || !strings.HasPrefix(string(content), "---\ntype: PERMISSION\n") {
		t.Fatalf("content = %q, err = %v", content, err)
	}
}

func TestWrite_refusesAnExistingFileAndLeavesIt(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, ".agents", "rules", "guardrails", "protect-secrets.md")
	if err := os.MkdirAll(filepath.Dir(path), 0o750); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(path, []byte("mine"), 0o600); err != nil {
		t.Fatal(err)
	}

	_, err := Write(dir, permission())

	content, _ := os.ReadFile(path) // #nosec G304 -- a file the test wrote
	if err == nil || !strings.Contains(err.Error(), "already exists") || string(content) != "mine" {
		t.Fatalf("err = %v, content = %q", err, content)
	}
}

func TestWrite_writesNothingForARefusedGuardrail(t *testing.T) {
	dir := t.TempDir()
	g := permission()
	g.Patterns = []string{"Bash(git push)"}

	_, err := Write(dir, g)

	if err == nil {
		t.Fatal("a provider spelling was written")
	}
	if _, statErr := os.Stat(filepath.Join(dir, ".agents")); !os.IsNotExist(statErr) {
		t.Fatalf("a refused guardrail created files: %v", statErr)
	}
}
