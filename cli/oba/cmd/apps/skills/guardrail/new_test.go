package guardrail

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestNew_writesAPermissionAndPrintsTheProposeLine(t *testing.T) {
	dir := t.TempDir()

	out, err := run(t, "guardrail", "new", "protect-env-files", "--guard-type", "file", "--decision", "deny",
		"--pattern", "**/.env", "--body", "Env files hold secrets.", "--dir", dir)

	if err != nil {
		t.Fatal(err)
	}
	path := filepath.Join(dir, ".agents", "rules", "guardrails", "protect-env-files.md")
	if !strings.Contains(out, "Wrote "+path) ||
		!strings.Contains(out, "oba skills propose --from "+dir+" .agents/rules/guardrails/protect-env-files.md") {
		t.Fatalf("out = %q", out)
	}
	content, err := os.ReadFile(path) // #nosec G304 -- a file the test wrote
	want := "---\ntype: PERMISSION\ncategory: SECURITY\nguardType: FILE\ndecision: DENY\npatterns:\n  - '**/.env'\n---\n\n" +
		"Env files hold secrets.\n"
	if err != nil || string(content) != want {
		t.Fatalf("content = %q, err = %v", content, err)
	}
}

func TestNew_writesAHook(t *testing.T) {
	dir := t.TempDir()

	_, err := run(t, "guardrail", "new", "attribution", "--type", "hook", "--category", "quality",
		"--event", "pre-tool-use", "--matcher", "Bash", "--script", "pre-bash-attribution.sh",
		"--description", "No AI credit in commits", "--dir", dir)

	if err != nil {
		t.Fatal(err)
	}
	content, err := os.ReadFile(filepath.Join(dir, ".agents", "rules", "guardrails", "attribution.md")) // #nosec G304 -- a file the test wrote
	want := "---\ntype: HOOK\ncategory: QUALITY\ndescription: No AI credit in commits\nevent: PRE_TOOL_USE\n" +
		"matcher: Bash\nscript: pre-bash-attribution.sh\n---\n\nNo AI credit in commits\n"
	if err != nil || string(content) != want {
		t.Fatalf("content = %q, err = %v", content, err)
	}
}

func TestNew_quotesADirectoryWithSpaces(t *testing.T) {
	dir := filepath.Join(t.TempDir(), "scratch dir")

	out, err := run(t, "guardrail", "new", "x", "--guard-type", "DOMAIN", "--decision", "DENY",
		"--pattern", "evil.io", "--description", "d", "--dir", dir)

	if err != nil || !strings.Contains(out, "--from '"+dir+"' ") {
		t.Fatalf("out = %q, err = %v", out, err)
	}
}

func TestNew_refusesBeforeWriting(t *testing.T) {
	permission := []string{"--guard-type", "COMMAND", "--decision", "DENY", "--description", "d"}
	cases := []struct {
		name string
		args []string
		want string
	}{
		{"provider spelling", append([]string{"--pattern", "Bash(git push)"}, permission...), "provider's spelling"},
		{"bad DOMAIN", []string{"--guard-type", "DOMAIN", "--decision", "DENY", "--description", "d", "--pattern", "https://evil.io"}, "exact lower-case host"},
		{"21 patterns", append(manyPatterns(21), permission...), "at most 20"},
		{"unknown decision", []string{"--guard-type", "COMMAND", "--decision", "block", "--pattern", "x", "--description", "d"}, "decision"},
		{"unknown type", append([]string{"--type", "instruct", "--pattern", "x"}, permission...), "type"},
		{"no reason", []string{"--guard-type", "COMMAND", "--decision", "DENY", "--pattern", "x"}, "reason is empty"},
		{"hook flags on a permission", append([]string{"--pattern", "x", "--script", "a.sh"}, permission...), "belong to a HOOK"},
		{"bad name", []string{"Bad_Name", "--pattern", "x", "--guard-type", "COMMAND", "--decision", "DENY", "--description", "d"}, "lower case"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			dir := t.TempDir()
			args := []string{"guardrail", "new"}
			if !strings.HasPrefix(tc.args[0], "Bad") {
				args = append(args, "g")
			}
			args = append(append(args, tc.args...), "--dir", dir)
			_, err := run(t, args...)
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("err = %v, want %q", err, tc.want)
			}
			if _, statErr := os.Stat(filepath.Join(dir, ".agents")); !os.IsNotExist(statErr) {
				t.Fatalf("a refused guardrail created files: %v", statErr)
			}
		})
	}
}

func TestNew_refusesAnExistingFile(t *testing.T) {
	dir := t.TempDir()
	args := []string{"guardrail", "new", "g", "--guard-type", "COMMAND", "--decision", "DENY", "--pattern", "x",
		"--description", "d", "--dir", dir}
	if _, err := run(t, args...); err != nil {
		t.Fatal(err)
	}

	_, err := run(t, args...)

	if err == nil || !strings.Contains(err.Error(), "already exists") {
		t.Fatalf("err = %v", err)
	}
}

func manyPatterns(n int) []string {
	args := make([]string, 0, 2*n)
	for i := range n {
		args = append(args, "--pattern", "cmd"+strings.Repeat("x", i))
	}
	return args
}
