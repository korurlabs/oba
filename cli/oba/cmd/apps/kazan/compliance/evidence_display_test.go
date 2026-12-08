package compliance

import (
	"net/http"
	"net/url"
	"strings"
	"testing"
)

// Evidence items with each kind of source, as the API sends them with the source's display fields.
const (
	idKEVD05   = "e0000000-0000-4000-8000-000000000005"
	idKEVD06   = "e0000000-0000-4000-8000-000000000006"
	prEvidence = `{"id":"` + idKEVD01 + `","key":"KEVD-01","number":1,"title":"Logs outside the cluster","type":"PULL_REQUEST",` +
		`"pullRequestId":"0b9d4c1e-0000-4000-8000-000000000207","pullRequestTitle":"Collect logs outside the cluster",` +
		`"pullRequestNumber":207,"pullRequestRepository":"acme/infrastructure","collectedAt":"2026-12-05","controls":[]}`
	ticketEvidence = `{"id":"` + idKEVD05 + `","key":"KEVD-05","number":5,"title":"Access review","type":"TICKET",` +
		`"ticketId":"0b9d4c1e-0000-4000-8000-000000000301","ticketKey":"OPS-42","ticketTitle":"Quarterly access review",` +
		`"collectedAt":"2026-12-05","controls":[]}`
	backupEvidence = `{"id":"` + idKEVD06 + `","key":"KEVD-06","number":6,"title":"Nightly backup","type":"BACKUP_RUN",` +
		`"backupRunId":"0b9d4c1e-0000-4000-8000-000000000401","backupRunName":"vm-prod-01-2026-12-05",` +
		`"backupRunCompletedAt":"2026-12-05T02:00:00Z","collectedAt":"2026-12-05","controls":[]}`
)

func TestEvidenceGetNamesItsSource(t *testing.T) {
	api := newAPI(t)
	serveItem(api, evidenceURL, "KEVD-01", idKEVD01, prEvidence)
	serveItem(api, evidenceURL, "KEVD-05", idKEVD05, ticketEvidence)
	serveItem(api, evidenceURL, "KEVD-06", idKEVD06, backupEvidence)
	for key, want := range map[string]string{
		"KEVD-01": "Pull request: acme/infrastructure#207 Collect logs outside the cluster\n",
		"KEVD-05": "Ticket:       OPS-42 Quarterly access review\n",
		"KEVD-06": "Backup run:   vm-prod-01-2026-12-05, completed ",
	} {
		out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "get", key)
		if err != nil {
			t.Fatal(err)
		}
		if !strings.Contains(out, want) || strings.Contains(out, "0b9d4c1e-") {
			t.Errorf("%s: out =\n%s", key, out)
		}
	}
}

// A source the API sends without display fields, as one deleted since or a ticket on a board the
// reader is not on (key and title null), is still named by its id.
func TestEvidenceGetFallsBackToTheSourceID(t *testing.T) {
	for name, fields := range map[string]string{"absent": "", "null": `"ticketKey":null,"ticketTitle":null,`} {
		api := newAPI(t)
		bare := `{"id":"` + idKEVD05 + `","key":"KEVD-05","number":5,"title":"Access review","type":"TICKET",` +
			fields + `"ticketId":"0b9d4c1e-0000-4000-8000-000000000301","collectedAt":"2026-12-05","controls":[]}`
		serveItem(api, evidenceURL, "KEVD-05", idKEVD05, bare)
		out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "get", "KEVD-05")
		if err != nil || !strings.Contains(out, "Ticket:       0b9d4c1e-0000-4000-8000-000000000301\n") {
			t.Errorf("%s: out %s err %v", name, out, err)
		}
	}
}

func TestEvidenceFileAddUploadsToTheEvidenceItem(t *testing.T) {
	api := newAPI(t)
	serveItem(api, evidenceURL, "KEVD-01", idKEVD01, kevd01JSON)
	api.Respond("POST /storage/attachments", http.StatusCreated,
		`{"data":[{"id":"f1","fileName":"restore.txt","entityType":"EVIDENCE","entityId":"`+idKEVD01+`"}]}`)
	path := writeFile(t, "restore.txt", "restore ran")
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "file", "add", "KEVD-01", "--file", path)
	if err != nil || !strings.Contains(out, "Attached 1 file(s) to evidence KEVD-01") || !strings.Contains(out, "restore.txt") {
		t.Fatalf("out %q err %v", out, err)
	}
	body := api.Request("POST /storage/attachments").Body
	if !strings.Contains(body, `"entityType":"EVIDENCE"`) || !strings.Contains(body, `"entityId":"`+idKEVD01+`"`) {
		t.Errorf("body = %s", body)
	}
}

func TestEvidenceFileListReadsTheEvidenceAttachments(t *testing.T) {
	api := newAPI(t)
	serveItem(api, evidenceURL, "KEVD-01", idKEVD01, kevd01JSON)
	q := url.Values{"entityType": {"EVIDENCE"}, "entityId": {idKEVD01}}
	api.Respond("GET /storage/attachments?"+q.Encode(), http.StatusOK,
		`{"data":[{"id":"f1","fileName":"restore.txt","contentType":"text/plain","fileSize":11,"createdAt":"2026-12-05T10:00:00Z"}]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "file", "list", "KEVD-01")
	if err != nil || !strings.Contains(out, "restore.txt") {
		t.Errorf("out %q err %v", out, err)
	}
}
