package guardrail

import (
	"strings"
	"testing"
)

func TestValue_takesAnyCaseAndHyphens(t *testing.T) {
	cases := map[string]string{"deny": "DENY", " Ask ": "ASK", "pre-tool-use": "PRE_TOOL_USE", "HOOK": "HOOK"}
	for in, want := range cases {
		allowed := append(append(append([]string{}, Decisions...), Events...), Types...)
		got, err := Value("value", in, allowed)
		if err != nil || got != want {
			t.Errorf("Value(%q) = %q, %v; want %q", in, got, err, want)
		}
	}
}

func TestValue_refusesAnUnknownValueNamingTheAllowedOnes(t *testing.T) {
	_, err := Value("decision", "block", Decisions)

	if err == nil || !strings.Contains(err.Error(), "ALLOW, ASK, DENY") {
		t.Fatalf("err = %v", err)
	}
}
