package drive

import (
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// idKorur is the legal entity the documents and templates of the tests are written in.
const idKorur = "0e000000-0000-4000-8000-000000000001"

// runCLI runs "oba <args>" in process on a fresh command tree with only the drive command, as the
// oba root adds it.
func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	root := &cobra.Command{Use: "oba", SilenceUsage: true, SilenceErrors: true}
	root.AddCommand(NewCmd())
	return clitest.RunCLI(t, root, stdin, args...)
}
