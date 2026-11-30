package permission

import (
	"bytes"
	"encoding/json"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	pagesPath       = "/kalkan/pages"
	rootID          = "dddddddd-dddd-4ddd-8ddd-dddddddddddd"
	permissionsPath = pagesPath + "/" + rootID + "/permissions"
	membersPath     = "/organizations/" + clitest.OrgIDAcme + "/members"
	anaID           = "0b000000-0000-4000-8000-000000000001"
	boID            = "0b000000-0000-4000-8000-000000000002"
)

// treeJSON holds the root isms and one page below it, as the API lists the tree.
const treeJSON = `{"data":[` +
	`{"id":"` + rootID + `","slug":"isms","path":"isms","position":0,"compliance":true,"titles":{"EN":"ISMS"},"level":"MANAGE"},` +
	`{"id":"p2","parentId":"` + rootID + `","rootId":"` + rootID + `","slug":"politikalar","path":"isms/politikalar","position":0,"compliance":true,"titles":{}}` +
	`]}`

const membersJSON = `{"data":[` +
	`{"id":"o1","userId":"` + anaID + `","email":"Ana@Example.com","role":"MEMBER","status":"ACTIVE"},` +
	`{"id":"o2","userId":"` + boID + `","email":"bo@example.com","role":"MEMBER","status":"ACTIVE"}]}`

// grantsJSON is the live grant list with Bo holding MANAGE, and Ana holding anaLevel when it is set.
func grantsJSON(anaLevel string) string {
	list := `{"id":"g2","userId":"` + boID + `","displayName":"Bo","level":"MANAGE"}`
	if anaLevel != "" {
		list = `{"id":"g1","userId":"` + anaID + `","displayName":"Ana","level":"` + anaLevel + `"},` + list
	}
	return `{"data":[` + list + `]}`
}

// newRoot builds a fresh "oba kalkan" tree with only this package's commands, as the oba root adds them.
func newRoot() *cobra.Command {
	return clitest.AppRoot("kalkan", NewCmd())
}

// runCLI runs "oba <args>" in process on a fresh tree with stdin; see clitest.RunCLI.
func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), stdin, args...)
}

// newPermissionAPI starts a mock API signed in to clitest.OrgIDAcme that lists the tree and the
// members, with a terminal on stdin or not.
func newPermissionAPI(t *testing.T, isTerminal bool) *clitest.MockAPI {
	t.Helper()
	clitest.FakeTerminal(t, &stdinIsTerminal, isTerminal)
	api := clitest.NewSignedInAPI(t)
	api.Respond("GET "+pagesPath, 200, treeJSON)
	api.Respond("GET "+membersPath, 200, membersJSON)
	return api
}

// captureJSON turns --json on for the test and returns the buffer the result is flushed to.
func captureJSON(t *testing.T) *bytes.Buffer {
	t.Helper()
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	return &buf
}

// flushJSON writes the --json result and returns it without surrounding space.
func flushJSON(t *testing.T, buf *bytes.Buffer) string {
	t.Helper()
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	return string(bytes.TrimSpace(buf.Bytes()))
}

// compactJSON flushes the --json result and returns it without indentation.
func compactJSON(t *testing.T, buf *bytes.Buffer) string {
	t.Helper()
	var out bytes.Buffer
	if err := json.Compact(&out, []byte(flushJSON(t, buf))); err != nil {
		t.Fatal(err)
	}
	return out.String()
}

// noCalls fails the test when the run sent any request.
func noCalls(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	if got := api.Calls(); len(got) != 0 {
		t.Errorf("calls = %v", got)
	}
}

// noPut fails the test when the run replaced the grants.
func noPut(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	for _, call := range api.Calls() {
		if call == "PUT "+permissionsPath {
			t.Errorf("grants replaced: %v", api.Calls())
		}
	}
}
