package mailsender

import (
	"errors"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

func TestMailSenderDelete(t *testing.T) {
	const deleted = "Deleted mail sender " + mailSenderID + " (Sales@Example.com)\n"
	const question = "Delete mail sender Sales@Example.com? (y/n) "
	tests := []struct {
		name, stdin string
		args        []string
		terminal    bool
		wantCalls   string
		wantOut     string
		wantErr     error
	}{
		{"id with --yes", "", []string{mailSenderID, "--yes"}, false,
			"GET " + mailSendersPath + ";DELETE " + mailSenderPath, deleted, nil},
		{"address in another case", "", []string{"sales@example.COM", "-y"}, false,
			"GET " + mailSendersPath + ";DELETE " + mailSenderPath, deleted, nil},
		{"confirmed", "y\n", []string{"sales@example.com"}, true,
			"GET " + mailSendersPath + ";DELETE " + mailSenderPath, question + deleted, nil},
		{"declined", "n\n", []string{"sales@example.com"}, true,
			"GET " + mailSendersPath, question + "Cancelled.\n", nil},
		{"no terminal", "", []string{"sales@example.com"}, false, "", "", terminal.ErrDeleteNeedsYes},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newSenderAPI(t, tt.terminal)
			api.Respond("GET "+mailSendersPath, http.StatusOK, sendersJSON)
			api.Respond("DELETE "+mailSenderPath, http.StatusOK, `{"message":"ok"}`)

			out, _, err := clitest.RunCLILines(t, newRoot(), tt.stdin, append([]string{"otak", "mail-sender", "delete"}, tt.args...)...)
			if !errors.Is(err, tt.wantErr) {
				t.Fatalf("err = %v, want %v", err, tt.wantErr)
			}
			if out != tt.wantOut {
				t.Errorf("out = %q", out)
			}
			if got := strings.Join(api.Calls(), ";"); got != tt.wantCalls {
				t.Errorf("calls = %q, want %q", got, tt.wantCalls)
			}
		})
	}
}

// With --json, a cancelled delete gives null, not the list read to find the sender.
func TestMailSenderDeleteCancelledJSONIsNull(t *testing.T) {
	api := newSenderAPI(t, true)
	api.Respond("GET "+mailSendersPath, http.StatusOK, sendersJSON)
	buf := captureJSON(t)

	if _, _, err := runCLI(t, "n\n", "otak", "mail-sender", "delete", mailSenderID); err != nil {
		t.Fatal(err)
	}
	if got := flushJSON(t, buf); got != "null" {
		t.Errorf("result = %q, want null", got)
	}
}

func TestMailSenderDeleteUnknownRefExits2(t *testing.T) {
	api := newSenderAPI(t, false)
	api.Respond("GET "+mailSendersPath, http.StatusOK, sendersJSON)

	_, _, err := runCLI(t, "", "otak", "mail-sender", "delete", "nobody@example.com", "--yes")
	want := "OTK_NOT_006: no mail sender nobody@example.com in this organization; 'oba otak mail-sender list' lists them"
	if err == nil || err.Error() != want || client.ExitCode(err) != 2 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
	if got := strings.Join(api.Calls(), ";"); got != "GET "+mailSendersPath {
		t.Errorf("calls = %q", got)
	}
}

func TestMailSenderDeleteMemberForbidden(t *testing.T) {
	api := newSenderAPI(t, false)
	api.Respond("GET "+mailSendersPath, http.StatusOK, sendersJSON)
	api.Respond("DELETE "+mailSenderPath, http.StatusForbidden, `{"error":{"code":"ORG_SEC_003","message":"Insufficient role"}}`)

	_, _, err := runCLI(t, "", "otak", "mail-sender", "delete", mailSenderID, "--yes")
	if err == nil || err.Error() != "ORG_SEC_003: Insufficient role" || client.ExitCode(err) != 3 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
}
