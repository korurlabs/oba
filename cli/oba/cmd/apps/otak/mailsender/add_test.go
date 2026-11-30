package mailsender

import (
	"encoding/json"
	"net/http"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const createdJSON = `{"data":{"id":"` + mailSenderID + `","mailAddress":"jane@example.com","type":"PERSONAL",` +
	`"addedBy":"u1","createdAt":"2026-11-30T09:00:00Z"}}`

func decodeBody(t *testing.T, body string) client.NewMailSender {
	t.Helper()
	var in client.NewMailSender
	if err := json.Unmarshal([]byte(body), &in); err != nil {
		t.Fatalf("body %q: %v", body, err)
	}
	return in
}

func TestMailSenderAdd(t *testing.T) {
	tests := []struct {
		name     string
		args     []string
		wantType string
	}{
		{"default personal", nil, client.EmailTypePersonal},
		{"shared, case ignored", []string{"--type", "SHARED"}, client.EmailTypeShared},
		{"personal, spaces", []string{"--type", " Personal "}, client.EmailTypePersonal},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newSenderAPI(t, false)
			api.Respond("POST "+mailSendersPath, http.StatusCreated, createdJSON)

			args := append([]string{"otak", "mail-sender", "add", " jane@example.com "}, tt.args...)
			out, _, err := runCLI(t, "", args...)
			if err != nil {
				t.Fatal(err)
			}
			got := decodeBody(t, api.Request("POST "+mailSendersPath).Body)
			if got.Type != tt.wantType || got.MailAddress != "jane@example.com" {
				t.Errorf("body = %+v", got)
			}
			if out != "Added mail sender "+mailSenderID+" (jane@example.com, PERSONAL)\n" {
				t.Errorf("out = %q", out)
			}
		})
	}
}

func TestMailSenderAddUnknownTypeMakesNoCall(t *testing.T) {
	api := newSenderAPI(t, false)

	_, _, err := runCLI(t, "", "otak", "mail-sender", "add", "jane@example.com", "--type", "x")
	if err == nil || err.Error() != `unknown mail sender type "x"; use personal or shared` || client.ExitCode(err) != 1 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
	noCalls(t, api)
}

func TestMailSenderAddAPIErrors(t *testing.T) {
	tests := []struct {
		name, body, wantErr string
		status, wantExit    int
	}{
		{"address taken", `{"error":{"code":"OTK_STA_008","message":"Mail address already added"}}`,
			"OTK_STA_008: Mail address already added", http.StatusConflict, 1},
		{"no such mailbox", `{"error":{"code":"OTK_VAL_004","message":"Mailbox not found"}}`,
			"OTK_VAL_004: Mailbox not found", http.StatusUnprocessableEntity, 1},
		{"member", `{"error":{"code":"ORG_SEC_003","message":"Insufficient role"}}`,
			"ORG_SEC_003: Insufficient role", http.StatusForbidden, 3},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newSenderAPI(t, false)
			api.Respond("POST "+mailSendersPath, tt.status, tt.body)

			out, _, err := runCLI(t, "", "otak", "mail-sender", "add", "jane@example.com")
			if err == nil || err.Error() != tt.wantErr || client.ExitCode(err) != tt.wantExit {
				t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
			}
			if out != "" {
				t.Errorf("out = %q", out)
			}
		})
	}
}
