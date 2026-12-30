package agentrun

import (
	"context"
	"fmt"
	"os/exec"
	"regexp"
	"strconv"
	"strings"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
)

const (
	// ReasonPolicyNotInForce is the reason a start fails its run with when CloudPolicyInForce
	// finds that Skills' cloud policy does not hold in the session.
	ReasonPolicyNotInForce = "POLICY_NOT_IN_FORCE"
	// claudeVersionTimeout bounds claude --version.
	claudeVersionTimeout = 10 * time.Second
)

// minClaudeVersion is the oldest Claude Code that applies permissions.denyInsteadOfPrompting, the
// key of the cloud policy that denies every call a person would otherwise be asked about.
var minClaudeVersion = [3]int{2, 1, 319}

// claudeVersion is the version claude --version prints first, as in "2.1.319 (Claude Code)".
var claudeVersion = regexp.MustCompile(`^(\d+)\.(\d+)\.(\d+)$`)

// CloudPolicyInForce answers why Skills' cloud policy does not hold in this session, or nil when it
// does or when this is no cloud environment, with the text claude --version printed, "" when it
// was not read. It runs only where the setup script wrote the cloud marker, the only place that
// installs the policy, so a laptop and a session that only sets CLAUDE_CODE_REMOTE are not checked.
// The policy holds when this Claude Code applies all of it and when Claude Code read it, which the
// policy sentinel of its PreToolUse hook shows.
func CloudPolicyInForce(ctx context.Context) (version string, err error) {
	if !machine.CloudMarked() {
		return "", nil
	}
	// The version is read first, so the caller can print it whatever the outcome: which Claude Code
	// a hosted session runs is known nowhere else. An older Claude Code reads the drop-in but not
	// denyInsteadOfPrompting, so the policy would not hold in full. A version that cannot be read is
	// refused too, since it may be such a one.
	ctx, cancel := context.WithTimeout(ctx, claudeVersionTimeout)
	defer cancel()
	out, err := exec.CommandContext(ctx, "claude", "--version").Output()
	if err != nil {
		return "", fmt.Errorf("the Claude Code version cannot be read, and the cloud policy of Skills needs %s or later: "+
			"claude --version: %w", minVersionText(), err)
	}
	version = cut(strings.TrimSpace(string(out)), 100)
	if fields := strings.Fields(version); len(fields) == 0 || !versionAtLeast(fields[0]) {
		return version, fmt.Errorf("claude --version printed %q, and the cloud policy of Skills needs Claude Code %s or later "+
			"for permissions.denyInsteadOfPrompting", version, minVersionText())
	}
	// The hook of the drop-in runs before every tool call, this one included, and leaves the
	// sentinel. Without it, Claude Code did not read the drop-in, so the session runs without the
	// deny rules and without the push check.
	loaded, err := machine.PolicyLoaded()
	if err != nil {
		return version, fmt.Errorf("the cloud policy of Skills cannot be shown to hold: %w", err)
	}
	if !loaded {
		return version, fmt.Errorf("the cloud policy of Skills did not load: its PreToolUse hook left no file at %s, so Claude Code "+
			"did not run that hook before this call, which happens when it did not read the drop-in in "+
			"/etc/claude-code/managed-settings.d", machine.PolicySentinel())
	}
	return version, nil
}

// versionAtLeast reports whether version, major.minor.patch in digits, is minClaudeVersion or
// later. Any other text is not.
func versionAtLeast(version string) bool {
	match := claudeVersion.FindStringSubmatch(version)
	if match == nil {
		return false
	}
	for i, want := range minClaudeVersion {
		got, err := strconv.Atoi(match[i+1])
		if err != nil {
			// A number too long for an int is no version Claude Code prints.
			return false
		}
		// The first part that differs decides, as in 2.2.0 against 2.1.319.
		if got != want {
			return got > want
		}
	}
	return true
}

// minVersionText is minClaudeVersion as Claude Code prints a version.
func minVersionText() string {
	return fmt.Sprintf("%d.%d.%d", minClaudeVersion[0], minClaudeVersion[1], minClaudeVersion[2])
}
