package outreach

import (
	"bytes"
	"encoding/json"
	"errors"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

const (
	mailSenderID      = "bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
	mailSenderAddress = "sales@korur.com"
	mailSendersPath   = "/otak/mail-senders"
	outreachPath      = outreachesPath + "/" + outreachID
	sendRoute         = "POST " + outreachPath + "/send"
)

const mailSendersJSON = `{"data":[{"id":"` + mailSenderID + `","mailAddress":"` + mailSenderAddress +
	`","type":"SHARED","addedBy":"Ayse","createdAt":"2026-11-01T09:00:00Z"}]}`

func sentOutreachJSON() string {
	return strings.Replace(outreachJSON("SENT", `,"mail":null`),
		`"sentTo":null,"sentAt":null,"mailSenderAddress":null`,
		`"sentTo":"jan@example.com","sentAt":"2026-11-30T09:00:00Z","mailSenderAddress":"`+mailSenderAddress+`"`, 1)
}

// newSendAPI starts a signed-in mock API with a MAIL outreach of the given status, one mail
// sender and a send that succeeds, and stands in for a terminal as asked.
func newSendAPI(t *testing.T, status string, isTerminal bool) *clitest.MockAPI {
	t.Helper()
	api := clitest.NewSignedInAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, isTerminal)
	api.Respond("GET "+outreachPath, http.StatusOK, `{"data":`+outreachJSON(status, `,"mail":null`)+`}`)
	api.Respond("GET "+mailSendersPath, http.StatusOK, mailSendersJSON)
	api.Respond(sendRoute, http.StatusOK, `{"data":`+sentOutreachJSON()+`}`)
	return api
}

func runSend(t *testing.T, stdin string, args ...string) (string, string, error) {
	t.Helper()
	return clitest.RunCLILines(t, newRoot(), stdin, append([]string{"otak", "outreach", "send", outreachID}, args...)...)
}

func sent(api *clitest.MockAPI) bool {
	for _, call := range api.Calls() {
		if call == sendRoute {
			return true
		}
	}
	return false
}

// startJSON records the --json result of the run, as the oba root does with --json.
func startJSON(t *testing.T) *bytes.Buffer {
	t.Helper()
	var buf bytes.Buffer
	jsonout.Start(&buf)
	t.Cleanup(jsonout.Stop)
	return &buf
}

// flushedJSON writes the --json result and returns it without surrounding space.
func flushedJSON(t *testing.T, buf *bytes.Buffer) string {
	t.Helper()
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	return string(bytes.TrimSpace(buf.Bytes()))
}

const (
	sendQuestion = `Send outreach "First contact" to Jan de Vries from ` + mailSenderAddress + `? (y/n) `
	sentLine     = "Sent outreach " + outreachID + " (First contact, MAIL, SENT to jan@example.com from " + mailSenderAddress + ")\n"
)

func TestOutreachSend(t *testing.T) {
	tests := []struct {
		name, status, stdin string
		args                []string
		terminal            bool
		wantSend            bool
		wantOut             string
		wantErr             error
	}{
		{"--yes by id", "DRAFT", "", []string{"--sender", mailSenderID, "--yes"}, false, true, sentLine, nil},
		{"--yes by address in another case", "DRAFT", "", []string{"--sender", " Sales@Korur.com ", "-y"}, false, true, sentLine, nil},
		{"FAILED is sent again", "FAILED", "", []string{"--sender", mailSenderID, "--yes"}, false, true, sentLine, nil},
		{"confirmed", "DRAFT", "y\n", []string{"--sender", mailSenderAddress}, true, true, sendQuestion + sentLine, nil},
		{"declined", "DRAFT", "n\n", []string{"--sender", mailSenderAddress}, true, false, sendQuestion + "Cancelled.\n", nil},
		{"no terminal", "DRAFT", "", []string{"--sender", mailSenderAddress}, false, false, "", terminal.ErrSendNeedsYes},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newSendAPI(t, tt.status, tt.terminal)
			out, _, err := runSend(t, tt.stdin, tt.args...)
			if !errors.Is(err, tt.wantErr) {
				t.Fatalf("err = %v, want %v", err, tt.wantErr)
			}
			if out != tt.wantOut {
				t.Errorf("out = %q, want %q", out, tt.wantOut)
			}
			if sent(api) != tt.wantSend {
				t.Errorf("calls = %v", api.Calls())
			}
			if tt.wantSend {
				if body := api.Request(sendRoute).Body; body != `{"mailSenderId":"`+mailSenderID+`"}` {
					t.Errorf("body = %q", body)
				}
			}
			if tt.wantErr != nil && len(api.Calls()) != 0 {
				t.Errorf("calls = %v", api.Calls())
			}
		})
	}
}

// With --json, a send gives the outreach the send returned, not the lookups before it.
func TestOutreachSendJSONIsTheSentOutreach(t *testing.T) {
	newSendAPI(t, "DRAFT", false)
	buf := startJSON(t)
	if _, _, err := runSend(t, "", "--sender", mailSenderID, "--yes"); err != nil {
		t.Fatal(err)
	}
	var got client.Outreach
	if err := json.Unmarshal([]byte(flushedJSON(t, buf)), &got); err != nil {
		t.Fatal(err)
	}
	if got.ID != outreachID || got.Status != "SENT" || got.MailSenderAddress == nil || *got.MailSenderAddress != mailSenderAddress {
		t.Errorf("result = %+v", got)
	}
}

// With --json, a cancelled send gives null, not the outreach and the senders read to ask.
func TestOutreachSendCancelledJSONIsNull(t *testing.T) {
	newSendAPI(t, "DRAFT", true)
	buf := startJSON(t)
	if _, _, err := runSend(t, "n\n", "--sender", mailSenderID); err != nil {
		t.Fatal(err)
	}
	if got := flushedJSON(t, buf); got != "null" {
		t.Errorf("result = %q, want null", got)
	}
}

func TestOutreachSendRefusedLocally(t *testing.T) {
	tests := []struct {
		name, outreachType, status, wantErr string
	}{
		{"CALL", "CALL", "DRAFT", "outreach " + outreachID + " is a CALL; record it with 'oba otak outreach complete " + outreachID + "'"},
		{"WHATSAPP", "WHATSAPP", "DRAFT", "outreach " + outreachID + " is a WHATSAPP; record it with 'oba otak outreach complete " + outreachID + "'"},
		{"SENT", "MAIL", "SENT", "outreach " + outreachID + " was already sent"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newSendAPI(t, "DRAFT", true)
			api.Respond("GET "+outreachPath, http.StatusOK, `{"data":`+typedOutreachJSON(tt.outreachType, tt.status, `,"mail":null`)+`}`)
			out, _, err := runSend(t, "y\n", "--sender", mailSenderID)
			if err == nil || err.Error() != tt.wantErr || client.ExitCode(err) != 1 {
				t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
			}
			if out != "" {
				t.Errorf("out = %q", out)
			}
			if calls := api.Calls(); len(calls) != 1 || calls[0] != "GET "+outreachPath {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestOutreachSendUnknownSenderExits2(t *testing.T) {
	api := newSendAPI(t, "DRAFT", false)
	_, _, err := runSend(t, "", "--sender", "nobody@korur.com", "--yes")
	want := "OTK_NOT_006: no mail sender nobody@korur.com in this organization; 'oba otak mail-sender list' lists them"
	if err == nil || err.Error() != want || client.ExitCode(err) != 2 {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	if sent(api) {
		t.Errorf("calls = %v", api.Calls())
	}
}

func TestOutreachSendShowsAPIError(t *testing.T) {
	tests := []struct {
		name     string
		route    string
		status   int
		body     string
		wantErr  string
		wantExit int
	}{
		{"contact without mail address", sendRoute, http.StatusUnprocessableEntity,
			`{"error":{"code":"OTK_VAL_007","message":"The contact has no mail address."}}`,
			"OTK_VAL_007: The contact has no mail address.", 1},
		{"Graph down", sendRoute, http.StatusBadGateway,
			`{"error":{"code":"NTF_UPS_001","message":"The mail service is not available."}}`,
			"NTF_UPS_001: The mail service is not available.", 1},
		{"member", sendRoute, http.StatusForbidden,
			`{"error":{"code":"ORG_SEC_003","message":"Insufficient role"}}`,
			"ORG_SEC_003: Insufficient role", 3},
		{"unknown outreach", "GET " + outreachPath, http.StatusNotFound,
			`{"error":{"code":"OTK_NOT_005","message":"Outreach not found."}}`,
			"OTK_NOT_005: Outreach not found.", 2},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newSendAPI(t, "DRAFT", false)
			api.Respond(tt.route, tt.status, tt.body)
			_, _, err := runSend(t, "", "--sender", mailSenderID, "--yes")
			if err == nil || err.Error() != tt.wantErr || client.ExitCode(err) != tt.wantExit {
				t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
			}
		})
	}
}

func TestOutreachSendNeedsSender(t *testing.T) {
	api := newSendAPI(t, "DRAFT", false)
	for _, args := range [][]string{{"--yes"}, {"--sender", " ", "--yes"}} {
		_, _, err := runSend(t, "", args...)
		if err == nil || !strings.Contains(err.Error(), "sender") || client.ExitCode(err) != 1 {
			t.Errorf("%v: err = %v", args, err)
		}
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

// The create and complete help point to 'oba otak outreach send', not to the web app.
func TestOutreachHelpNamesSend(t *testing.T) {
	clitest.NewSignedInAPI(t)
	for _, command := range []string{"create", "complete"} {
		out, _, err := runCLI(t, "otak", "outreach", command, "--help")
		if err != nil {
			t.Fatal(err)
		}
		if !strings.Contains(out, "oba otak outreach send") || strings.Contains(out, "web app") {
			t.Errorf("%s help = %q", command, out)
		}
	}
}
