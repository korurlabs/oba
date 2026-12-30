package guardrail

import (
	"fmt"
	"strings"
)

// The values Skills takes for each enum key of the frontmatter, in the order its enums declare them.
var (
	Types      = []string{TypePermission, TypeHook}
	Categories = []string{"SECURITY", "LANGUAGE", "QUALITY", "DATA", "OTHER"}
	GuardTypes = []string{GuardCommand, GuardFile, GuardDomain}
	Decisions  = []string{"ALLOW", "ASK", "DENY"}
	Events     = []string{
		"PRE_TOOL_USE", "POST_TOOL_USE", "PERMISSION_REQUEST", "USER_PROMPT_SUBMIT", "SESSION_START",
		"SESSION_END", "STOP", "SUBAGENT_START", "SUBAGENT_STOP", "PRE_COMPACT", "POST_COMPACT",
	}
)

// Value turns a flag value into the frontmatter value of the enum key, so that deny and pre-tool-use
// are taken as DENY and PRE_TOOL_USE; it refuses a value Skills would refuse, naming the ones it takes.
func Value(key, value string, allowed []string) (string, error) {
	upper := strings.ToUpper(strings.ReplaceAll(strings.TrimSpace(value), "-", "_"))
	for _, candidate := range allowed {
		if upper == candidate {
			return candidate, nil
		}
	}
	return "", fmt.Errorf("the %s %q is not one of %s", key, value, strings.Join(allowed, ", "))
}
