package drive

import (
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// idKorur is the legal entity the documents of the tests are written in.
const idKorur = "0e000000-0000-4000-8000-000000000001"

// The folders the documents of the tests are filed in.
const (
	idFolderLegal = "f0000000-0000-4000-8000-000000000001"
	idFolderNDA   = "f0000000-0000-4000-8000-000000000002"
	foldersURL    = "/document-folders"
)

// folderJSON is a folder as GET /document-folders returns it; parent is the JSON of parentId.
func folderJSON(id, parent, name, count string) string {
	return `{"id":"` + id + `","parentId":` + parent + `,"name":"` + name + `","documentCount":` + count +
		`,"updatedBy":{"id":"u1","displayName":"Ada"},"updatedAt":"2026-12-01T10:00:00Z"}`
}

// runCLI runs "oba <args>" in process on a fresh command tree with only the drive command, as the
// oba root adds it.
func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	root := &cobra.Command{Use: "oba", SilenceUsage: true, SilenceErrors: true}
	root.AddCommand(NewCmd())
	return clitest.RunCLI(t, root, stdin, args...)
}
