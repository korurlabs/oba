// Package cloudmarker holds where package machine looks for the cloud marker and for the policy
// sentinel. It is a package of its own below machine so that machinetest can point the tests of any
// package at a marker and a sentinel of their own, or at none, while machine exports no way to move
// them: a real run always reads DefaultPath and DefaultSentinelPath.
package cloudmarker

import "sync/atomic"

// DefaultPath is the file the setup script of a cloud environment writes as its last step, after
// oba, the git hooks and the settings are in place. It holds the oba version on its first line
// and, when the Skills calls go to a host other than the default one, a line skills_host=<host>. Its
// presence alone turns cloud mode on, so a session that changes CLAUDE_CODE_REMOTE cannot turn it
// off.
const DefaultPath = "/etc/oba-skills/cloud"

// DefaultSentinelPath is the file the PreToolUse hook of a marked cloud environment leaves before
// each tool call, which shows that Claude Code loaded Skills' cloud policy. It is in the system temp
// folder, named in full rather than through TMPDIR: Claude Code gives a sandboxed Bash command a
// TMPDIR of its own while a hook keeps the session's, so the two would look in different folders.
const DefaultSentinelPath = "/tmp/oba-skills-policy-loaded"

// moved and movedSentinel are the paths a test chose, nil for the defaults. They are atomic
// because a test moves them while goroutines an earlier test started, such as the handlers of a
// fake Skills, may still read them.
var moved, movedSentinel atomic.Pointer[string]

// Path is where machine looks for the cloud marker.
func Path() string {
	if path := moved.Load(); path != nil {
		return *path
	}
	return DefaultPath
}

// Move points machine at the cloud marker path and returns the function that puts the previous
// one back.
func Move(path string) (restore func()) {
	previous := moved.Swap(&path)
	return func() { moved.Store(previous) }
}

// SentinelPath is where machine leaves and looks for the policy sentinel.
func SentinelPath() string {
	if path := movedSentinel.Load(); path != nil {
		return *path
	}
	return DefaultSentinelPath
}

// MoveSentinel points machine at the policy sentinel path and returns the function that puts the
// previous one back.
func MoveSentinel(path string) (restore func()) {
	previous := movedSentinel.Swap(&path)
	return func() { movedSentinel.Store(previous) }
}
