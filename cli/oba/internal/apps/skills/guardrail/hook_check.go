package guardrail

import (
	"fmt"
	"regexp"
	"strings"
)

const scriptMaxLength = 500

var (
	// matcherPattern holds only the characters Claude Code and Codex both read as an exact tool list,
	// so neither provider falls back to a regex: names joined by |, or * or empty for every tool.
	matcherPattern = regexp.MustCompile(`^[A-Za-z0-9_|*]{0,200}$`)
	// scriptPattern is a relative path below .agents/hooks/ ending in .sh or .py; the .. check is
	// separate, as Go's regexp has no lookahead.
	scriptPattern = regexp.MustCompile(`^[A-Za-z0-9_-][A-Za-z0-9_./-]{0,496}\.(sh|py)$`)
)

// CheckMatcher refuses a HOOK matcher Skills would refuse. An empty matcher runs for every tool.
func CheckMatcher(matcher string) error {
	if !matcherPattern.MatchString(matcher) {
		return fmt.Errorf("the matcher %q may hold only letters, digits, _, | and *, at most 200 characters, "+
			"such as Bash or Edit|Write", matcher)
	}
	return nil
}

// CheckScript refuses a HOOK script path that could leave .agents/hooks/ or that Skills would refuse.
func CheckScript(script string) error {
	if script == "" {
		return fmt.Errorf("a HOOK guardrail needs --script, the script below .agents/hooks/ it runs")
	}
	if len(script) > scriptMaxLength || strings.Contains(script, "..") || !scriptPattern.MatchString(script) {
		return fmt.Errorf("the script %q must be a path below .agents/hooks/ without .., ending in .sh or .py, "+
			"such as pre-bash-attribution.sh", script)
	}
	return nil
}
