package guardrail

import (
	"errors"
	"fmt"
	"regexp"
	"strings"
	"unicode"
	"unicode/utf16"
)

const (
	// PatternsMax is the most patterns one PERMISSION guardrail holds.
	PatternsMax      = 20
	patternMaxLength = 500
	domainMaxLength  = 253
	// legacyWildcard is the older "any further words" form, which Claude Code reads only at the end.
	legacyWildcard = ":*"
)

var (
	// providerSpelling matches a pattern written the way one provider spells it, such as Bash(git push) or
	// mcp__server__tool: Skills adds that spelling per provider, so a guardrail never holds it.
	providerSpelling = regexp.MustCompile(`^(?:[A-Z][A-Za-z0-9]*\(.*\)|mcp__.*)$`)
	// domainPattern is an exact lower-case host: no scheme, path, port or wildcard.
	domainPattern = regexp.MustCompile(`^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+$`)
)

// length counts characters as Java counts them, the way Skills checks its limits.
func length(text string) int {
	return len(utf16.Encode([]rune(text)))
}

// CheckPatterns refuses the patterns of a PERMISSION guardrail that Skills would refuse: none or more
// than PatternsMax, and each pattern that is empty, has surrounding whitespace or a control
// character, is too long, repeats another, is written in a provider's spelling or breaks the value rule
// of the guard type. It names every refused pattern at once, so one run shows all of them.
func CheckPatterns(guardType string, patterns []string) error {
	if len(patterns) == 0 {
		return fmt.Errorf("a PERMISSION guardrail needs 1 to %d patterns; pass --pattern", PatternsMax)
	}
	if len(patterns) > PatternsMax {
		return fmt.Errorf("the guardrail has %d patterns; Skills takes at most %d, so split it into two guardrails",
			len(patterns), PatternsMax)
	}
	var problems []error
	seen := make(map[string]bool, len(patterns))
	for _, pattern := range patterns {
		if seen[pattern] {
			problems = append(problems, fmt.Errorf("the pattern %q appears twice", pattern))
			continue
		}
		seen[pattern] = true
		if err := checkPattern(guardType, pattern); err != nil {
			problems = append(problems, err)
		}
	}
	return errors.Join(problems...)
}

// checkPattern applies the rules every pattern shares, then the rule of its guard type.
func checkPattern(guardType, pattern string) error {
	if pattern == "" {
		return errors.New("a pattern is empty")
	}
	if strings.TrimSpace(pattern) != pattern {
		return fmt.Errorf("the pattern %q has whitespace around it", pattern)
	}
	if strings.IndexFunc(pattern, unicode.IsControl) >= 0 {
		return fmt.Errorf("the pattern %q holds a control character", pattern)
	}
	if size := length(pattern); size > patternMaxLength {
		return fmt.Errorf("a pattern has %d characters; Skills takes at most %d", size, patternMaxLength)
	}
	if providerSpelling.MatchString(pattern) {
		return fmt.Errorf("the pattern %q is a provider's spelling; write the plain value, such as git push * "+
			"for Bash(git push *), and Skills spells it per provider", pattern)
	}
	switch guardType {
	case GuardCommand:
		return checkCommand(pattern)
	case GuardFile:
		return checkFile(pattern)
	case GuardDomain:
		return checkDomain(pattern)
	}
	return fmt.Errorf("the guard type %q is not one of %s", guardType, strings.Join(GuardTypes, ", "))
}

// checkCommand holds a COMMAND pattern to Claude Code's Bash pattern language, where * may stand
// anywhere but :* only at the end.
func checkCommand(pattern string) error {
	at := strings.Index(pattern, legacyWildcard)
	if at >= 0 && at != len(pattern)-len(legacyWildcard) {
		return fmt.Errorf("the COMMAND pattern %q has :* before its end; :* stands only at the end, * anywhere", pattern)
	}
	return nil
}

// checkFile refuses a FILE pattern that names a URL or a domain instead of a path.
func checkFile(pattern string) error {
	if strings.Contains(pattern, "://") || strings.HasPrefix(pattern, "domain:") {
		return fmt.Errorf("the FILE pattern %q names a URL or a domain; write a path such as **/.env, "+
			"or use guard type DOMAIN for a host", pattern)
	}
	return nil
}

// checkDomain holds a DOMAIN pattern to one exact lower-case host.
func checkDomain(pattern string) error {
	if len(pattern) > domainMaxLength || !domainPattern.MatchString(pattern) {
		return fmt.Errorf("the DOMAIN pattern %q is not an exact lower-case host such as evil.io: "+
			"no scheme, path, port, wildcard or upper case, at most %d characters", pattern, domainMaxLength)
	}
	return nil
}
