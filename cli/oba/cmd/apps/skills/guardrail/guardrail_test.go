package guardrail

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestGuardrail_helpExplainsTheFormatTheConversionAndWhatCodexDoesNotMap(t *testing.T) {
	out, err := run(t, "guardrail")

	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"guardType", "COMMAND, FILE or DOMAIN", "ALLOW", "ASK", "DENY", "Never a provider's spelling",
		"Bash(p)", "Read(p) and Edit(p)", "WebFetch(domain:p)", "prefix_rule", `decision="prompt"`,
		`decision="forbidden"`, ".codex/hooks.json", "What Codex does not map", "Codex has no per-fetch rule",
		"NotebookEdit", "oba skills guardrail new protect-secrets", "new",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("help lacks %q", want)
		}
	}
	if strings.ContainsRune(out, 0x2014) {
		t.Error("help holds an em dash")
	}
}

// TestGuardrail_helpExampleIsWhatNewWrites runs the command of the help's example and compares the
// file with the one the help shows, so the example cannot drift from the command.
func TestGuardrail_helpExampleIsWhatNewWrites(t *testing.T) {
	shown := exampleFile(t, guardrailHelp)
	dir := t.TempDir()

	_, err := run(t, "guardrail", "new", "protect-secrets", "--guard-type", "COMMAND", "--decision", "DENY",
		"--pattern", "kagi secrets delete *", "--pattern", "kagi environments delete *",
		"--description", "Agents never delete Kagi secrets or environments", "--dir", dir)

	if err != nil {
		t.Fatal(err)
	}
	written, err := os.ReadFile(filepath.Join(dir, ".agents", "rules", "guardrails", "protect-secrets.md")) // #nosec G304 -- a file the test wrote
	if err != nil {
		t.Fatal(err)
	}
	if string(written) != shown {
		t.Fatalf("written:\n%s\nhelp shows:\n%s", written, shown)
	}
}

// exampleFile cuts the example file out of the help: the indented lines between the line that names
// the file and the line that starts the delivered spellings.
func exampleFile(t *testing.T, help string) string {
	t.Helper()
	_, rest, found := strings.Cut(help, "writes .agents/rules/guardrails/protect-secrets.md:\n\n")
	block, _, ends := strings.Cut(rest, "\n\nwhich Skills delivers as:")
	if !found || !ends {
		t.Fatal("the help has no example file")
	}
	var file strings.Builder
	for _, line := range strings.Split(block, "\n") {
		file.WriteString(strings.TrimPrefix(line, "  "))
		file.WriteString("\n")
	}
	return file.String()
}
