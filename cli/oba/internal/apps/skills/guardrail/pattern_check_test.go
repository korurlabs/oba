package guardrail

import (
	"strings"
	"testing"
)

func TestCheckPatterns_takesThePlainValueOfEachGuardType(t *testing.T) {
	cases := []struct {
		guardType string
		patterns  []string
	}{
		{GuardCommand, []string{"git push *", "kagi secrets delete *", "npm run test:*", "rm -rf */tmp"}},
		{GuardFile, []string{"**/.env", "//etc/hosts", "~/.ssh/*", "/secrets/**", "config/*.pem"}},
		{GuardDomain, []string{"evil.io", "api.example.co.uk", "a-b.c0"}},
	}
	for _, tc := range cases {
		t.Run(tc.guardType, func(t *testing.T) {
			if err := CheckPatterns(tc.guardType, tc.patterns); err != nil {
				t.Fatalf("err = %v", err)
			}
		})
	}
}

func TestCheckPatterns_refusesWhatSkillsRefuses(t *testing.T) {
	cases := []struct {
		name      string
		guardType string
		patterns  []string
		want      string
	}{
		{"none", GuardCommand, nil, "1 to 20 patterns"},
		{"21 patterns", GuardCommand, twentyOne(), "at most 20"},
		{"duplicate", GuardCommand, []string{"git push *", "git push *"}, "appears twice"},
		{"empty", GuardCommand, []string{""}, "is empty"},
		{"surrounding space", GuardCommand, []string{" git push"}, "whitespace"},
		{"control character", GuardCommand, []string{"git\tpush"}, "control character"},
		{"over 500", GuardCommand, []string{strings.Repeat("x", 501)}, "at most 500"},
		{"Bash spelling", GuardCommand, []string{"Bash(git push)"}, "provider's spelling"},
		{"Read spelling", GuardFile, []string{"Read(**/.env)"}, "provider's spelling"},
		{"mcp spelling", GuardCommand, []string{"mcp__x__y"}, "provider's spelling"},
		{"COMMAND :* before the end", GuardCommand, []string{"git:* push"}, ":* before its end"},
		{"FILE domain prefix", GuardFile, []string{"domain:x"}, "URL or a domain"},
		{"FILE url", GuardFile, []string{"https://evil.io/x"}, "URL or a domain"},
		{"DOMAIN scheme", GuardDomain, []string{"https://evil.io"}, "exact lower-case host"},
		{"DOMAIN path", GuardDomain, []string{"evil.io/path"}, "exact lower-case host"},
		{"DOMAIN wildcard", GuardDomain, []string{"*.evil.io"}, "exact lower-case host"},
		{"DOMAIN port", GuardDomain, []string{"evil.io:443"}, "exact lower-case host"},
		{"DOMAIN upper case", GuardDomain, []string{"Evil.io"}, "exact lower-case host"},
		{"DOMAIN single label", GuardDomain, []string{"localhost"}, "exact lower-case host"},
		{"DOMAIN over 253", GuardDomain, []string{strings.Repeat("a.", 127) + "io"}, "exact lower-case host"},
		{"unknown guard type", "URL", []string{"x"}, "guard type"},
	}
	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			err := CheckPatterns(tc.guardType, tc.patterns)
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Fatalf("err = %v, want %q", err, tc.want)
			}
		})
	}
}

func TestCheckPatterns_namesEveryRefusedPattern(t *testing.T) {
	err := CheckPatterns(GuardCommand, []string{"Bash(a)", "git push *", "mcp__b"})

	if err == nil || !strings.Contains(err.Error(), "Bash(a)") || !strings.Contains(err.Error(), "mcp__b") {
		t.Fatalf("err = %v", err)
	}
}

func twentyOne() []string {
	patterns := make([]string, 0, 21)
	for i := range 21 {
		patterns = append(patterns, "cmd"+strings.Repeat("x", i))
	}
	return patterns
}
