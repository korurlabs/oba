package mailsender

import (
	"bytes"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	mailSenderID    = "eeeeeeee-eeee-4eee-8eee-eeeeeeeeeeee"
	mailSendersPath = "/otak/mail-senders"
	mailSenderPath  = mailSendersPath + "/" + mailSenderID
)

// sendersJSON is the organization's mail senders, by mail address, as the API lists them.
const sendersJSON = `{"data":[` +
	`{"id":"` + mailSenderID + `","mailAddress":"Sales@Example.com","type":"SHARED","addedBy":"u1","createdAt":"2026-11-30T09:00:00Z"},` +
	`{"id":"ffffffff-ffff-4fff-8fff-ffffffffffff","mailAddress":"zed@example.com","type":"PERSONAL","addedBy":"u1","createdAt":"2026-11-30T10:00:00Z"}` +
	`]}`

// newRoot builds a fresh "oba otak" tree with only this package's commands, as the oba root adds them.
func newRoot() *cobra.Command {
	return clitest.AppRoot("otak", NewCmd())
}

// runCLI runs "oba <args>" in process on a fresh tree; see clitest.RunCLI.
func runCLI(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLI(t, newRoot(), stdin, args...)
}

// newSenderAPI starts a mock API signed in to clitest.OrgIDAcme, with a terminal on stdin or not.
func newSenderAPI(t *testing.T, isTerminal bool) *clitest.MockAPI {
	t.Helper()
	clitest.FakeTerminal(t, &stdinIsTerminal, isTerminal)
	return clitest.NewSignedInAPI(t)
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

// noCalls fails the test when the run sent any request.
func noCalls(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	if got := api.Calls(); len(got) != 0 {
		t.Errorf("calls = %v", got)
	}
}
