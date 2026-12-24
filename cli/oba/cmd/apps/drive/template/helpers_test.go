package template

import (
	"os"
	"path/filepath"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	// idKorur is the legal entity the templates of the tests are bound to.
	idKorur       = "0e000000-0000-4000-8000-000000000001"
	idDocTemplate = "7e000000-0000-4000-8000-000000000001"
)

// documentAPI starts a mock API signed in to Acme.
func documentAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	api := clitest.NewMockAPI(t)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	return api
}

// runCLI runs "oba <args>" in process on a fresh "oba drive" tree with only this package's
// commands, as the oba root adds them.
func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, clitest.AppRoot("drive", NewCmd()), stdin, args...)
}

// writeHTML writes legal/nda/nda.html with a logo two levels up, as the document library lays it
// out, and returns its path.
func writeHTML(t *testing.T) string {
	t.Helper()
	root := t.TempDir()
	for name, content := range map[string]string{
		"images/logo.png":    "\x89PNG fake",
		"legal/nda/nda.html": `<html><img src="../../images/logo.png"><p>NDA</p></html>`,
	} {
		path := filepath.Join(root, name)
		if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
			t.Fatal(err)
		}
		if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
			t.Fatal(err)
		}
	}
	return filepath.Join(root, "legal/nda/nda.html")
}
