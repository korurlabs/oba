// Package machinetest makes the tests that reach the Kaya machine calls independent of the machine
// that runs them. A Claude Code session on the web sets CLAUDE_CODE_REMOTE and has the cloud
// marker, and either one turns the cloud mode of package machine on: a test of a laptop would take
// the cloud path there, while a test of a cloud run should need no real cloud environment.
//
// Every package whose test binary links package machine, apart from machine and this package,
// runs its tests through AsLaptop from its TestMain, so a test that does not ask for a cloud run
// gets a laptop on any machine.
package machinetest

import (
	"fmt"
	"os"
	"path/filepath"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine/internal/cloudmarker"
)

// AsLaptop runs run as on a developer's laptop and returns its exit code: CLAUDE_CODE_REMOTE is
// unset and package machine finds no cloud marker, whatever the machine running it has. Both are
// put back afterwards. A TestMain passes m.Run; a test of a cloud run then turns cloud mode on
// itself, with Cloud or with t.Setenv of CLAUDE_CODE_REMOTE. A test binary that runs itself as oba
// in a child process calls AsLaptop around that run as well: the child inherits the unset
// variable, but not the absent marker.
func AsLaptop(run func() int) int {
	dir, err := os.MkdirTemp("", "machinetest-")
	if err != nil {
		_, _ = fmt.Fprintf(os.Stderr, "machinetest: create a folder without a cloud marker: %v\n", err)
		return 1
	}
	defer func() {
		if err := os.RemoveAll(dir); err != nil {
			_, _ = fmt.Fprintf(os.Stderr, "machinetest: remove %s: %v\n", dir, err)
		}
	}()
	restoreMarker := cloudmarker.Move(filepath.Join(dir, "absent"))
	defer restoreMarker()

	remote, wasSet := os.LookupEnv(machine.EnvRemote)
	if err := os.Unsetenv(machine.EnvRemote); err != nil {
		_, _ = fmt.Fprintf(os.Stderr, "machinetest: unset %s: %v\n", machine.EnvRemote, err)
		return 1
	}
	if wasSet {
		defer func() {
			if err := os.Setenv(machine.EnvRemote, remote); err != nil {
				_, _ = fmt.Fprintf(os.Stderr, "machinetest: restore %s: %v\n", machine.EnvRemote, err)
			}
		}()
	}
	return run()
}

// Cloud makes the test a cloud run by its cloud marker, a file that holds marker as the setup
// script of a cloud environment writes it, and returns the marker's path. The marker alone turns
// cloud mode on, and a line kaya_host=<host> in it chooses the Kaya host. Package machine reads one
// marker per process, so Cloud is not for parallel tests.
func Cloud(t testing.TB, marker string) string {
	t.Helper()
	path := filepath.Join(t.TempDir(), "cloud")
	if err := os.WriteFile(path, []byte(marker), 0o600); err != nil {
		t.Fatal(err)
	}
	t.Cleanup(cloudmarker.Move(path))
	return path
}
