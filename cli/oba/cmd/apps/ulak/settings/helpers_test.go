package settings

import (
	"strings"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

// newRoot builds a fresh "oba ulak" tree with only this package's commands, as the oba root adds them.
func newRoot() *cobra.Command {
	return clitest.AppRoot("ulak", NewCmd())
}

// runCLI runs "oba <args>" in process on a fresh tree; see clitest.RunCLI.
func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), stdin, args...)
}

// runJSON runs "oba <args>" with --json on and returns the JSON the run writes.
func runJSON(t *testing.T, stdin string, args ...string) (string, error) {
	t.Helper()
	var buf strings.Builder
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	if _, _, err := runCLI(t, stdin, args...); err != nil {
		return "", err
	}
	if err := jsonout.Flush(); err != nil {
		return "", err
	}
	return buf.String(), nil
}

// newSettingsAPI starts a mock API serving /users/me, signed in with Acme as the current
// organization and no terminal on stdin.
func newSettingsAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	api := clitest.NewMockAPI(t)
	api.Respond("GET /users/me", 200, clitest.UserMeJSON)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	return api
}
