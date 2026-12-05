package mailsender

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestMailSenderListTable(t *testing.T) {
	api := newSenderAPI(t, false)
	api.Respond("GET "+mailSendersPath, http.StatusOK, sendersJSON)

	out, _, err := runCLI(t, "", "otak", "mail-sender", "list")
	if err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(strings.TrimSpace(out), "\n")
	if len(lines) != 3 || strings.Join(strings.Fields(lines[0]), " ") != "MAIL ADDRESS TYPE ID" {
		t.Fatalf("out =\n%s", out)
	}
	if got := strings.Fields(lines[1]); strings.Join(got, " ") != "Sales@Example.com SHARED "+mailSenderID {
		t.Errorf("row 1 = %q", lines[1])
	}
	if !strings.HasPrefix(lines[2], "zed@example.com") {
		t.Errorf("row 2 = %q", lines[2])
	}
}

// A mail address with terminal controls prints on one line, and an empty cell as "-".
func TestMailSenderListSanitizesCells(t *testing.T) {
	api := newSenderAPI(t, false)
	api.Respond("GET "+mailSendersPath, http.StatusOK,
		`{"data":[{"id":"`+mailSenderID+`","mailAddress":"a@b.c\n\u001b[31mx","type":""}]}`)

	out, _, err := runCLI(t, "", "otak", "mail-sender", "list")
	if err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(strings.TrimSpace(out), "\n")
	if len(lines) != 2 || strings.Contains(out, "\u001b") || !strings.Contains(lines[1], " - ") {
		t.Errorf("out = %q", out)
	}
}

func TestMailSenderListEmpty(t *testing.T) {
	api := newSenderAPI(t, false)
	api.Respond("GET "+mailSendersPath, http.StatusOK, `{"data":[]}`)

	out, _, err := runCLI(t, "", "otak", "mail-sender", "list")
	if err != nil || out != "No mail senders.\n" {
		t.Fatalf("out %q, err %v", out, err)
	}
}

func TestMailSenderListJSONIsTheArray(t *testing.T) {
	api := newSenderAPI(t, false)
	api.Respond("GET "+mailSendersPath, http.StatusOK, sendersJSON)
	buf := captureJSON(t)

	if _, _, err := runCLI(t, "", "otak", "mail-sender", "list"); err != nil {
		t.Fatal(err)
	}
	var got []client.MailSender
	if err := json.Unmarshal([]byte(flushJSON(t, buf)), &got); err != nil {
		t.Fatal(err)
	}
	if len(got) != 2 || got[0].ID != mailSenderID || got[1].MailAddress != "zed@example.com" {
		t.Errorf("result = %+v", got)
	}
}

func TestMailSenderListGuestForbidden(t *testing.T) {
	api := newSenderAPI(t, false)
	api.Respond("GET "+mailSendersPath, http.StatusForbidden, `{"error":{"code":"ORG_SEC_003","message":"Insufficient role"}}`)

	_, _, err := runCLI(t, "", "otak", "mail-sender", "list")
	if err == nil || err.Error() != "ORG_SEC_003: Insufficient role" || client.ExitCode(err) != 3 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
}
