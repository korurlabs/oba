package guardrail

import (
	"strings"
	"testing"
)

func permission() Guardrail {
	return Guardrail{Name: "protect-secrets", Type: TypePermission, Category: "SECURITY", Body: "Reason.",
		GuardType: GuardCommand, Decision: "DENY", Patterns: []string{"kagi secrets delete *"}}
}

func hook() Guardrail {
	return Guardrail{Name: "attribution", Type: TypeHook, Category: "QUALITY", Body: "Reason.",
		Event: "PRE_TOOL_USE", Matcher: "Bash", Script: "pre-bash-attribution.sh"}
}

func TestCheck_takesAValidPermissionAndHook(t *testing.T) {
	if err := Check(permission()); err != nil {
		t.Fatalf("permission: %v", err)
	}
	if err := Check(hook()); err != nil {
		t.Fatalf("hook: %v", err)
	}
	noMatcher := hook()
	noMatcher.Matcher = ""
	if err := Check(noMatcher); err != nil {
		t.Fatalf("hook without matcher: %v", err)
	}
}

func TestCheck_refusesWhatSkillsRefuses(t *testing.T) {
	cases := []struct {
		name   string
		change func(*Guardrail)
		base   func() Guardrail
		want   string
	}{
		{"upper case name", func(g *Guardrail) { g.Name = "Protect" }, permission, "lower case"},
		{"name over 60", func(g *Guardrail) { g.Name = strings.Repeat("a", 61) }, permission, "1 to 60"},
		{"unknown type", func(g *Guardrail) { g.Type = "INSTRUCT" }, permission, "type"},
		{"unknown category", func(g *Guardrail) { g.Category = "MISC" }, permission, "category"},
		{"description over 4000", func(g *Guardrail) { g.Description = strings.Repeat("d", 4001) }, permission, "at most 4000"},
		{"empty reason", func(g *Guardrail) { g.Body = " \n" }, permission, "reason is empty"},
		{"reason over 4000", func(g *Guardrail) { g.Body = strings.Repeat("r", 4001) }, permission, "at most 4000"},
		{"permission without guard type", func(g *Guardrail) { g.GuardType = "" }, permission, "--guard-type"},
		{"permission without decision", func(g *Guardrail) { g.Decision = "" }, permission, "--decision"},
		{"permission with a bad decision", func(g *Guardrail) { g.Decision = "BLOCK" }, permission, "decision"},
		{"permission without patterns", func(g *Guardrail) { g.Patterns = nil }, permission, "--pattern"},
		{"permission with hook keys", func(g *Guardrail) { g.Script = "x.sh" }, permission, "belong to a HOOK"},
		{"hook with permission keys", func(g *Guardrail) { g.Patterns = []string{"git push"} }, hook, "belong to a PERMISSION"},
		{"hook without event", func(g *Guardrail) { g.Event = "" }, hook, "--event"},
		{"hook with a Claude-only event", func(g *Guardrail) { g.Event = "NOTIFICATION" }, hook, "event"},
		{"hook with a regex matcher", func(g *Guardrail) { g.Matcher = "Bash.*" }, hook, "matcher"},
		{"hook without script", func(g *Guardrail) { g.Script = "" }, hook, "--script"},
		{"hook script outside hooks", func(g *Guardrail) { g.Script = "../x.sh" }, hook, "below .agents/hooks/"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			g := tc.base()
			tc.change(&g)
			err := Check(g)
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("err = %v, want %q", err, tc.want)
			}
		})
	}
}
