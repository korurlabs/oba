package guardrail

import (
	"reflect"
	"strings"
	"testing"

	"gopkg.in/yaml.v3"
)

func TestRender_writesThePermissionKeysOnlyAndTheReason(t *testing.T) {
	g := permission()
	g.Description = "Agents never delete Kagi secrets"

	content, err := Render(g)

	want := "---\ntype: PERMISSION\ncategory: SECURITY\ndescription: Agents never delete Kagi secrets\n" +
		"guardType: COMMAND\ndecision: DENY\npatterns:\n  - kagi secrets delete *\n---\n\nReason.\n"
	if err != nil || string(content) != want {
		t.Fatalf("content = %q, err = %v", content, err)
	}
}

func TestRender_writesTheHookKeysOnly(t *testing.T) {
	content, err := Render(hook())

	want := "---\ntype: HOOK\ncategory: QUALITY\nevent: PRE_TOOL_USE\nmatcher: Bash\n" +
		"script: pre-bash-attribution.sh\n---\n\nReason.\n"
	if err != nil || string(content) != want {
		t.Fatalf("content = %q, err = %v", content, err)
	}
}

func TestRender_patternsReadBackAsWritten(t *testing.T) {
	g := permission()
	g.GuardType = GuardFile
	g.Patterns = []string{"**/.env", "~/.ssh/*", "*.pem", "a: b", "#x", "'q'", "\"d\"", "[x]", "{y}", "yes", "null"}

	content, err := Render(g)
	if err != nil {
		t.Fatal(err)
	}
	head := strings.TrimPrefix(strings.SplitN(string(content), "\n---\n", 2)[0], "---\n")
	var read frontmatter
	if err := yaml.Unmarshal([]byte(head), &read); err != nil {
		t.Fatalf("frontmatter does not parse: %v\n%s", err, head)
	}
	if !reflect.DeepEqual(read.Patterns, g.Patterns) {
		t.Fatalf("patterns = %q, want %q", read.Patterns, g.Patterns)
	}
}
