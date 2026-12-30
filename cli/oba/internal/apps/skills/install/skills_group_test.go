package install

import (
	"encoding/json"
	"errors"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/jsonedit"
)

func hookGroups(n int) string {
	groups := make([]string, n)
	for i := range groups {
		groups[i] = `{"hooks":[{"type":"command","command":"guard.sh"}]}`
	}
	return `{"PreToolUse":[` + strings.Join(groups, ",") + `]}`
}

func TestWithoutSkillsGroup_boundsTheHookGroupsOfAnEvent(t *testing.T) {
	tests := []struct {
		name     string
		groups   int
		wantKept int
		wantErr  error
	}{
		{name: "no groups", groups: 0, wantKept: 0},
		{name: "groups at the limit", groups: maxHookGroups, wantKept: maxHookGroups},
		{name: "groups above the limit", groups: maxHookGroups + 1, wantErr: ErrTooManyHookGroups},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			hooks, err := jsonedit.Parse([]byte(hookGroups(tt.groups)))
			if err != nil {
				t.Fatal(err)
			}
			kept, err := withoutSkillsGroup(hooks, "PreToolUse", "pre-tool-use")
			if !errors.Is(err, tt.wantErr) {
				t.Fatalf("err = %v, want %v", err, tt.wantErr)
			}
			if len(kept) != tt.wantKept {
				t.Fatalf("kept %d groups, want %d", len(kept), tt.wantKept)
			}
		})
	}
}

// settingsWithHook is a Claude Code settings file whose Stop event runs command.
func settingsWithHook(t *testing.T, command string) []byte {
	t.Helper()
	data, err := json.Marshal(map[string]any{"hooks": map[string]any{"Stop": []any{
		map[string]any{"hooks": []any{map[string]any{"type": "command", "command": command}}},
	}}})
	if err != nil {
		t.Fatal(err)
	}
	return data
}

func TestRegistersRecordHook_findsEverySpellingTheShellRunsAsTheRecordHook(t *testing.T) {
	for command, want := range map[string]bool{
		"oba skills hook record":                                            true,
		"/opt/homebrew/bin/oba skills hook record":                          true,
		`'/Users/a b/bin/oba' skills hook record`:                           true,
		`'/Users/it'\''s/bin/oba' skills hook record`:                       true,
		"oba  skills   hook    record":                                      true,
		"oba\tskills\nhook record":                                          true,
		`"oba" "skills" "hook" "record"`:                                    true,
		`oba 'skills' hook "record"`:                                        true,
		`oba skills hook rec"or"d`:                                          true,
		`oba skills hook re\cord`:                                           true,
		`sh -c 'oba skills hook record'`:                                    true,
		`cd "$CLAUDE_PROJECT_DIR" && oba skills hook record>/dev/null 2>&1`: true,
		"$(command -v oba) skills hook record":                              true,
		"/usr/local/bin/skills hook record":                                 true,
		"skills hook record":                                                true,
		"oba skills hook session-start":                                     false,
		"oba skills hook recorder":                                          false,
		"oba skills statusline":                                             false,
		"oba hook record":                                                   false,
		"oba skillsk hook record":                                           false,
		"oba skills-hook record":                                            false,
		"":                                                                  false,
	} {
		if got := RegistersRecordHook(settingsWithHook(t, command)); got != want {
			t.Errorf("RegistersRecordHook(%q) = %v, want %v", command, got, want)
		}
	}
}

func TestRegistersRecordHook_findsTheHookOfEveryDropInAndReadsTheFileAsJSON(t *testing.T) {
	for _, obaPath := range []string{"/opt/homebrew/bin/oba", "/Users/dev/my tools/oba", "/Users/it's/bin/oba"} {
		_, content := renderDropIn(t, obaPath)
		if !RegistersRecordHook(content) {
			t.Errorf("the drop-in of %s does not register the record hook:\n%s", obaPath, content)
		}
	}
	for text, want := range map[string]bool{
		// JSON escapes between the words, which only a JSON reading turns into whitespace.
		`{"hooks": {"Stop": [{"hooks": [{"command": "oba skills hook\trecord"}]}]}}`: true,
		// Not JSON, for the trailing comma: searched as text.
		`{"hooks": {"Stop": [{"hooks": [{"command": "oba skills hook record"}]}]},}`:        true,
		`{"hooks": {"Stop": [{"hooks": [{"command": "oba skills hook session-start"}]}]},}`: false,
		`{"permissions": {"deny": ["Bash(rm -rf /)"]}}`:                                     false,
	} {
		if got := RegistersRecordHook([]byte(text)); got != want {
			t.Errorf("RegistersRecordHook(%s) = %v, want %v", text, got, want)
		}
	}
}
