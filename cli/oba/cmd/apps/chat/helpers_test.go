package chat

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

const (
	spaceEng   = "aaaaaaaa-0000-4000-8000-000000000001"
	spaceSales = "aaaaaaaa-0000-4000-8000-000000000002"

	chanGeneral  = "cccccccc-0000-4000-8000-000000000001"
	chanReleases = "cccccccc-0000-4000-8000-000000000002"
	chanOps1     = "cccccccc-0000-4000-8000-000000000003"
	chanOps2     = "cccccccc-0000-4000-8000-000000000004"

	userAda  = "dddddddd-0000-4000-8000-000000000001"
	userBob1 = "dddddddd-0000-4000-8000-000000000002"
	userBob2 = "dddddddd-0000-4000-8000-000000000003"
	userGone = "dddddddd-0000-4000-8000-000000000009"

	msgRoot   = "eeeeeeee-0000-4000-8000-000000000001"
	msgReply  = "eeeeeeee-0000-4000-8000-000000000002"
	threadID  = "ffffffff-0000-4000-8000-000000000001"
	directID  = "cccccccc-0000-4000-8000-0000000000dd"
	sentMsgID = "eeeeeeee-0000-4000-8000-0000000000ff"

	spacesJSON = `{"data":[` +
		`{"id":"` + spaceEng + `","name":"Engineering","position":0,"member":true,"memberCount":4},` +
		`{"id":"` + spaceSales + `","name":"Sales","position":1,"member":false,"memberCount":2}]}`

	channelsJSON = `{"data":[` +
		`{"id":"` + chanGeneral + `","name":"General","slug":"general","type":"TEXT","purpose":"GENERAL","spaceId":null,"topic":null},` +
		`{"id":"` + chanReleases + `","name":"Releases","slug":"releases","type":"TEXT","purpose":"GENERAL","spaceId":"` + spaceEng + `","topic":"Ship it"},` +
		`{"id":"` + chanOps1 + `","name":"Ops","slug":"ops-team","type":"TEXT","purpose":"GENERAL","spaceId":"` + spaceEng + `"},` +
		`{"id":"` + chanOps2 + `","name":"Ops","slug":"ops-team-2","type":"TEXT","purpose":"GENERAL","spaceId":"` + spaceSales + `"}]}`

	membersJSON = `{"data":[` +
		`{"userId":"` + userAda + `","firstName":"Ada","lastName":"Lovelace","email":"ada@example.com"},` +
		`{"userId":"` + userBob1 + `","firstName":"Bob","lastName":"Stone","email":"bob@example.com"},` +
		`{"userId":"` + userBob2 + `","firstName":"Bob","lastName":"Stone","email":"bob2@example.com"}]}`

	// pageJSON is a channel page: a message from Ada that mentions Bob and starts a thread, then
	// Bob's answer.
	pageJSON = `{"data":{"items":[` +
		`{"id":"` + msgRoot + `","channelId":"` + chanGeneral + `","author":{"userId":"` + userAda + `","firstName":"Ada","lastName":"Lovelace","email":"ada@example.com"},` +
		`"content":"Release is out, thanks <@` + userBob1 + `>!","createdAt":"2026-12-24T08:15:00Z",` +
		`"thread":{"threadId":"` + threadID + `","messageCount":3},` +
		`"users":{"` + userBob1 + `":{"userId":"` + userBob1 + `","firstName":"Bob","lastName":"Stone","email":"bob@example.com","member":true}}},` +
		`{"id":"` + msgReply + `","channelId":"` + chanGeneral + `","author":{"userId":"` + userBob1 + `","firstName":"Bob","lastName":"Stone"},` +
		`"content":"Great","createdAt":"2026-12-24T08:16:00Z","attachments":[{}]}` +
		`],"hasOlder":false,"hasNewer":false}}`

	sentJSON = `{"data":{"id":"` + sentMsgID + `","channelId":"` + chanGeneral + `","content":"hi","createdAt":"2026-12-24T09:00:00Z"}}`
)

// newRoot builds a fresh "oba" tree holding only the chat command, as the oba root adds it.
func newRoot() *cobra.Command {
	root := &cobra.Command{Use: "oba", SilenceUsage: true, SilenceErrors: true}
	root.AddCommand(NewCmd())
	return root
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

// newChatAPI starts a mock API, signed in with Acme as the current organization and no terminal
// on stdin.
func newChatAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	clitest.SetupHome(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, false)
	api := clitest.NewMockAPI(t)
	clitest.LoginTo(t, api.URL(), clitest.OrgIDAcme)
	return api
}

// sentRequest is the "message" part of a send.
type sentRequest struct {
	Content     string `json:"content"`
	ChannelID   string `json:"channelId"`
	ThreadID    string `json:"threadId"`
	ClientNonce string `json:"clientNonce"`
}

// handleSend answers POST /chat/messages with sentJSON and stores the "message" part it got.
func handleSend(t *testing.T, api *clitest.MockAPI, got *sentRequest) {
	t.Helper()
	api.Handle("POST /chat/messages", func(w http.ResponseWriter, r *http.Request) {
		part := clitest.ReadMultipart(t, r)["message"]
		if part.ContentType != "application/json" {
			t.Errorf("message part content type = %q", part.ContentType)
		}
		if err := json.Unmarshal([]byte(part.Data), got); err != nil {
			t.Errorf("message part %q: %v", part.Data, err)
		}
		clitest.WriteJSON(w, sentJSON)
	})
}

// wantCalls fails the test unless the API received exactly calls, in order.
func wantCalls(t *testing.T, api *clitest.MockAPI, calls ...string) {
	t.Helper()
	if got := api.Calls(); strings.Join(got, "\n") != strings.Join(calls, "\n") {
		t.Errorf("calls = %v, want %v", got, calls)
	}
}
