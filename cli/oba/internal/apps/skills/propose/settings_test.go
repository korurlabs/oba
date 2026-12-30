package propose

import (
	"reflect"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
)

func TestSettingsProblems_namesEveryGeneratedKey(t *testing.T) {
	const path = ".claude/settings.json"
	hint := " comes from the guardrails; write a PERMISSION or HOOK guardrail instead (see oba skills guardrail --help)"
	cases := map[string]struct {
		content string
		want    []string
	}{
		"other keys":         {`{"model": "opus", "env": {"A": "1"}, "permissions": {"defaultMode": "plan"}}`, []string{}},
		"empty object":       {`{}`, []string{}},
		"hooks":              {`{"hooks": {}}`, []string{path + ": hooks" + hint}},
		"null hooks":         {`{"hooks": null}`, []string{path + ": hooks" + hint}},
		"every list, empty":  {`{"permissions": {"deny": [], "allow": [], "ask": []}}`, []string{path + ": permissions.allow" + hint, path + ": permissions.ask" + hint, path + ": permissions.deny" + hint}},
		"hooks and deny":     {`{"permissions": {"deny": ["Bash(rm *)"]}, "hooks": {}}`, []string{path + ": hooks" + hint, path + ": permissions.deny" + hint}},
		"permissions a list": {`{"permissions": ["deny"]}`, []string{}},
		"permissions null":   {`{"permissions": null}`, []string{}},
		"not an object":      {`[1]`, []string{path + ": is not a JSON object"}},
		"null":               {`null`, []string{path + ": is not a JSON object"}},
		"not JSON":           {`{`, []string{path + ": is not a JSON object"}},
	}
	for name, tc := range cases {
		got := settingsProblems(path, []byte(tc.content))
		if got == nil {
			got = []string{}
		}
		if !reflect.DeepEqual(got, tc.want) {
			t.Errorf("%s: got %q, want %q", name, got, tc.want)
		}
	}
}

func TestAsDelivered_onlyTheMergeOfAnOlderReleaseIsNoChange(t *testing.T) {
	base := []byte("{\n  \"model\": \"sonnet\"\n}\n")
	deny := []string{"Read(./.env)", "Bash(rm:*)", "Read(./.env)"}
	merged, err := delivery.MergeDeny(base, deny...)
	if err != nil {
		t.Fatal(err)
	}

	got, err := asDelivered(merged, base, deny)
	if err != nil || string(got) != string(base) {
		t.Fatalf("merged settings = %q, %v", got, err)
	}

	edited := []byte(string(merged) + " ")
	got, err = asDelivered(edited, base, deny)
	if err != nil || string(got) != string(edited) {
		t.Fatalf("edited settings = %q, %v", got, err)
	}

	got, err = asDelivered(edited, base, nil)
	if err != nil || string(got) != string(edited) {
		t.Fatalf("no deny rules = %q, %v", got, err)
	}

	if _, err := asDelivered(edited, []byte("[1]"), deny); err == nil {
		t.Fatal("a release settings file that is not an object was merged")
	}
}
