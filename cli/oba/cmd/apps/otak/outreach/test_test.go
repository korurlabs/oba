package outreach

import (
	"encoding/json"
	"net/http"
	"strings"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	testSendsRoute = outreachPath + "/test-sends"
	testSendID     = "cccccccc-cccc-4ccc-8ccc-cccccccccccc"
	testRecipient  = "ayse@korur.com"
	testSendJSON   = `{"id":"` + testSendID + `","outreachId":"` + outreachID + `","sentTo":"` + testRecipient +
		`","sentAt":"2026-12-01T09:00:00Z","mailSenderId":"` + mailSenderID + `","mailSenderAddress":"` + mailSenderAddress +
		`","subject":"Hallo","body":"Beste Jan","attachmentNames":["voorstel.pdf","prijzen.pdf"]}`
	testSentLine = "Sent a test of outreach " + outreachID + " (First contact) to " + testRecipient + " from " + mailSenderAddress + "\n"
)

// newTestAPI starts a signed-in mock API with a MAIL outreach of the given status, one mail
// sender and a test send that succeeds.
func newTestAPI(t *testing.T, status string) *clitest.MockAPI {
	t.Helper()
	api := clitest.NewSignedInAPI(t)
	api.Respond("GET "+outreachPath, http.StatusOK, `{"data":`+outreachJSON(status, `,"mail":null`)+`}`)
	api.Respond("GET "+mailSendersPath, http.StatusOK, mailSendersJSON)
	api.Respond("POST "+testSendsRoute, http.StatusCreated, `{"data":`+testSendJSON+`}`)
	return api
}

func runTest(t *testing.T, args ...string) (string, string, error) {
	t.Helper()
	return runCLI(t, append([]string{"otak", "outreach", "test", outreachID}, args...)...)
}

func TestOutreachTest(t *testing.T) {
	for _, status := range []string{"DRAFT", "FAILED"} {
		t.Run(status, func(t *testing.T) {
			api := newTestAPI(t, status)
			out, _, err := runTest(t, "--to", " "+testRecipient+" ", "--sender", "Sales@Korur.com")
			if err != nil {
				t.Fatal(err)
			}
			if out != testSentLine {
				t.Errorf("out = %q, want %q", out, testSentLine)
			}
			want := []string{"GET " + outreachPath, "GET " + mailSendersPath, "POST " + testSendsRoute}
			if calls := api.Calls(); strings.Join(calls, ",") != strings.Join(want, ",") {
				t.Errorf("calls = %v", calls)
			}
			wantBody := `{"mailSenderId":"` + mailSenderID + `","recipient":"` + testRecipient + `"}`
			if body := api.Request("POST " + testSendsRoute).Body; body != wantBody {
				t.Errorf("body = %q", body)
			}
		})
	}
}

// With --json, a test send gives the record the API returned, not the lookups before it.
func TestOutreachTestJSONIsTheTestSend(t *testing.T) {
	newTestAPI(t, "DRAFT")
	buf := startJSON(t)
	if _, _, err := runTest(t, "--to", testRecipient, "--sender", mailSenderID); err != nil {
		t.Fatal(err)
	}
	var got client.OutreachTestSend
	if err := json.Unmarshal([]byte(flushedJSON(t, buf)), &got); err != nil {
		t.Fatal(err)
	}
	if got.ID != testSendID || got.Body != "Beste Jan" || len(got.AttachmentNames) != 2 {
		t.Errorf("result = %+v", got)
	}
}

func TestOutreachTestNeedsFlags(t *testing.T) {
	api := newTestAPI(t, "DRAFT")
	for _, args := range [][]string{
		{"--sender", mailSenderID},
		{"--to", " ", "--sender", mailSenderID},
		{"--to", testRecipient},
		{"--to", testRecipient, "--sender", " "},
	} {
		_, _, err := runTest(t, args...)
		if err == nil || client.ExitCode(err) != 1 {
			t.Errorf("%v: err = %v", args, err)
		}
	}
	if _, _, err := runCLI(t, "otak", "outreach", "test", "--to", testRecipient, "--sender", mailSenderID); err == nil {
		t.Error("no outreach id: want an error")
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestOutreachTestRefusedLocally(t *testing.T) {
	tests := []struct {
		name, outreachType, status, wantErr string
	}{
		{"CALL", "CALL", "DRAFT", "outreach " + outreachID + " is a CALL; record it with 'oba otak outreach complete " + outreachID + "'"},
		{"SENT", "MAIL", "SENT", "outreach " + outreachID + " was already sent"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTestAPI(t, "DRAFT")
			api.Respond("GET "+outreachPath, http.StatusOK, `{"data":`+typedOutreachJSON(tt.outreachType, tt.status, `,"mail":null`)+`}`)
			_, _, err := runTest(t, "--to", testRecipient, "--sender", mailSenderID)
			if err == nil || err.Error() != tt.wantErr || client.ExitCode(err) != 1 {
				t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
			}
			if calls := api.Calls(); len(calls) != 1 || calls[0] != "GET "+outreachPath {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestOutreachTestUnknownSenderExits2(t *testing.T) {
	api := newTestAPI(t, "DRAFT")
	_, _, err := runTest(t, "--to", testRecipient, "--sender", "nobody@korur.com")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "OTK_NOT_006") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
	if calls := api.Calls(); len(calls) != 2 {
		t.Errorf("calls = %v", calls)
	}
}

func TestOutreachTestShowsAPIError(t *testing.T) {
	tests := []struct {
		name, body, wantErr string
		status, wantExit    int
	}{
		{"outsider", `{"error":{"code":"OTK_VAL_020","message":"The recipient is not internal."}}`,
			"OTK_VAL_020: The recipient is not internal.", http.StatusUnprocessableEntity, 1},
		{"member", `{"error":{"code":"ORG_SEC_003","message":"Insufficient role"}}`,
			"ORG_SEC_003: Insufficient role", http.StatusForbidden, 3},
		{"Graph down", `{"error":{"code":"NTF_UPS_001","message":"The mail service is not available."}}`,
			"NTF_UPS_001: The mail service is not available.", http.StatusBadGateway, 1},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newTestAPI(t, "DRAFT")
			api.Respond("POST "+testSendsRoute, tt.status, tt.body)
			_, _, err := runTest(t, "--to", testRecipient, "--sender", mailSenderID)
			if err == nil || err.Error() != tt.wantErr || client.ExitCode(err) != tt.wantExit {
				t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
			}
		})
	}
}

// SENT AT is shown in the viewer's zone: 09:00 UTC on 1 Dec is 10:00 in Amsterdam (CET).
func TestOutreachTestSends(t *testing.T) {
	amsterdam, err := time.LoadLocation("Europe/Amsterdam")
	if err != nil {
		t.Fatalf("cannot load Europe/Amsterdam: %v", err)
	}
	oldLocal := time.Local
	time.Local = amsterdam
	t.Cleanup(func() { time.Local = oldLocal })

	api := clitest.NewSignedInAPI(t)
	older := strings.Replace(strings.Replace(testSendJSON, testSendID, "t-older", 1),
		`"mailSenderId":"`+mailSenderID+`","mailSenderAddress":"`+mailSenderAddress+`"`, `"mailSenderId":null,"mailSenderAddress":null`, 1)
	api.Respond("GET "+testSendsRoute, http.StatusOK, `{"data":[`+testSendJSON+`,`+older+`]}`)
	out, _, err := runCLI(t, "otak", "outreach", "test-sends", outreachID)
	if err != nil {
		t.Fatal(err)
	}
	lines := strings.Split(strings.TrimSpace(out), "\n")
	if len(lines) != 3 || strings.Join(strings.Fields(lines[0]), " ") != "SENT AT SENT TO SENDER SUBJECT ATTACHMENTS ID" {
		t.Fatalf("out = %q", out)
	}
	wantRows := []string{
		"2026-12-01 10:00 " + testRecipient + " " + mailSenderAddress + " Hallo 2 " + testSendID,
		"2026-12-01 10:00 " + testRecipient + " - Hallo 2 t-older",
	}
	for i, want := range wantRows {
		if got := strings.Join(strings.Fields(lines[i+1]), " "); got != want {
			t.Errorf("row %d = %q, want %q", i, got, want)
		}
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestOutreachTestSendsEmptyAndJSON(t *testing.T) {
	api := clitest.NewSignedInAPI(t)
	api.Respond("GET "+testSendsRoute, http.StatusOK, `{"data":[]}`)
	out, _, err := runCLI(t, "otak", "outreach", "test-sends", outreachID)
	if err != nil || out != "No test sends.\n" {
		t.Fatalf("out = %q, err = %v", out, err)
	}

	api.Respond("GET "+testSendsRoute, http.StatusOK, `{"data":[`+testSendJSON+`]}`)
	buf := startJSON(t)
	if _, _, err := runCLI(t, "otak", "outreach", "test-sends", outreachID); err != nil {
		t.Fatal(err)
	}
	var got []client.OutreachTestSend
	if err := json.Unmarshal([]byte(flushedJSON(t, buf)), &got); err != nil {
		t.Fatal(err)
	}
	if len(got) != 1 || got[0].Body != "Beste Jan" || got[0].SentTo != testRecipient {
		t.Errorf("result = %+v", got)
	}
}

func TestOutreachTestSendsUnknownOutreachExits2(t *testing.T) {
	api := clitest.NewSignedInAPI(t)
	api.Respond("GET "+testSendsRoute, http.StatusNotFound, `{"error":{"code":"OTK_NOT_005","message":"Outreach not found."}}`)
	_, _, err := runCLI(t, "otak", "outreach", "test-sends", outreachID)
	if err == nil || err.Error() != "OTK_NOT_005: Outreach not found." || client.ExitCode(err) != 2 {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
}
