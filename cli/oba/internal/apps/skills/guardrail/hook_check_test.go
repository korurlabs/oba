package guardrail

import (
	"strings"
	"testing"
)

func TestCheckMatcher(t *testing.T) {
	for _, ok := range []string{"", "*", "Bash", "Edit|Write|MultiEdit", "mcp__server__tool"} {
		if err := CheckMatcher(ok); err != nil {
			t.Errorf("CheckMatcher(%q) = %v", ok, err)
		}
	}
	for _, bad := range []string{"Bash.*", "Edit Write", "(Bash)", strings.Repeat("a", 201)} {
		if err := CheckMatcher(bad); err == nil {
			t.Errorf("CheckMatcher(%q) took a matcher Skills refuses", bad)
		}
	}
}

func TestCheckScript(t *testing.T) {
	for _, ok := range []string{"pre-bash-attribution.sh", "guards/check_env.py", "a.sh"} {
		if err := CheckScript(ok); err != nil {
			t.Errorf("CheckScript(%q) = %v", ok, err)
		}
	}
	for _, bad := range []string{"", "../escape.sh", "guards/../x.sh", "/abs.sh", "run.rb", ".hidden.sh", "a b.sh",
		strings.Repeat("a", 498) + ".sh"} {
		if err := CheckScript(bad); err == nil {
			t.Errorf("CheckScript(%q) took a script Skills refuses", bad)
		}
	}
}
