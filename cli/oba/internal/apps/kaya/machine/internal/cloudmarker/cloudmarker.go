// Package cloudmarker holds where package machine looks for the cloud marker. It is a package of
// its own below machine so that machinetest can point the tests of any package at a marker of
// their own, or at none, while machine exports no way to move it: a real run always reads
// DefaultPath.
package cloudmarker

import "sync/atomic"

// DefaultPath is the file the setup script of a cloud environment writes as its last step, after
// oba, the git hooks and the settings are in place. It holds the oba version on its first line
// and, when the Kaya calls go to a host other than the default one, a line kaya_host=<host>. Its
// presence alone turns cloud mode on, so a session that changes CLAUDE_CODE_REMOTE cannot turn it
// off.
const DefaultPath = "/etc/oba-kaya/cloud"

// moved is the path a test chose, nil for DefaultPath. It is atomic because a test moves it while
// goroutines an earlier test started, such as the handlers of a fake Kaya, may still read it.
var moved atomic.Pointer[string]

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
