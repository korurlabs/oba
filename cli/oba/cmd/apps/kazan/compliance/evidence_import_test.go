package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	sharesURL      = "/kazan/pull-request-shares"
	idShare49      = "50000000-0000-4000-8000-000000000049"
	idTicketOPS7   = "70000000-0000-4000-8000-000000000007"
	idKEVD07       = "e0000000-0000-4000-8000-000000000007"
	evidenceHeader = "key,title,description,type,source_ref,collected_at,valid_until,control_hints,kctl_hints\n"
	share49JSON    = `{"id":"` + idShare49 + `","repositoryFullName":"acme/infrastructure","number":49,` +
		`"title":"Write access through a GitHub App","url":"https://github.com/acme/infrastructure/pull/49","status":"OPEN"}`
	opsTicketJSON = `{"data":{"id":"` + idTicketOPS7 + `","key":"OPS-7","title":"Quarterly access review"}}`
	// kevd07JSON is the FILE item an earlier import created from BW-02, linked to KCTL-01.
	kevd07JSON = `{"id":"` + idKEVD07 + `","key":"KEVD-07","number":7,"title":"MFA enforcement in GitHub",` +
		`"description":"Org settings read.\n\nKalkan: BW-02","type":"FILE","pullRequestId":null,"ticketId":null,` +
		`"backupRunId":null,"collectedAt":"2026-11-08","validUntil":"2027-02-08",` +
		`"controls":[{"id":"` + idMFA + `","key":"KCTL-01","name":"MFA enforced","outcome":"PASS"}]}`
)

// kevd07Detail is the detail of kevd07JSON, as GET by id and every write answer it.
func kevd07Detail() string {
	return strings.TrimSuffix(kevd07JSON, "}") + `,"controlIds":["` + idMFA + `"],"version":3}`
}

// evidenceImportAPI serves the evidence items, the PR channel's one share of acme/infrastructure#49
// and the ticket OPS-7, besides the two controls newAPI serves.
func evidenceImportAPI(t *testing.T, evidence ...string) *clitest.MockAPI {
	t.Helper()
	api := newAPI(t)
	api.Respond("GET "+evidenceURL, http.StatusOK, data(evidence...))
	api.Respond("GET "+sharesURL, http.StatusOK,
		`{"data":[`+share49JSON+`],"pagination":{"currentPage":1,"totalPages":1,"totalElements":1,"last":true}}`)
	api.RespondTicketKey("OPS-7", opsTicketJSON)
	return api
}

// evidenceFile is a file in the seed's layout: the Annex A hints are ignored, kctl_hints are the
// controls, and a row has one of each source kind.
func evidenceFile(t *testing.T) string {
	t.Helper()
	return writeFile(t, "evidence.csv", evidenceHeader+
		"BW-23,Write access through a GitHub App,The PR that moved writes to an App.,PULL_REQUEST,"+
		"https://github.com/acme/infrastructure/pull/49,2026-11-19,,A.5.3;A.8.32,KCTL-02\n"+
		"BW-01,Production access review,Quarterly review.,TICKET,OPS-7,2026-07-03,2026-10-03,A.5.15,KCTL-01\n"+
		"BW-02,MFA enforcement in GitHub,Org settings read.,FILE,gh api output of 2026-11-08,2026-11-08,2027-02-08,A.5.16,KCTL-01\n")
}

func TestEvidenceImportDryRunPrintsThePlanAndTheFilesToAttach(t *testing.T) {
	api := evidenceImportAPI(t)
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "import", evidenceFile(t), "--dry-run")
	if err != nil {
		t.Fatal(err)
	}
	want := "create    BW-01 → new \"Production access review\"\n" +
		"  add controls: KCTL-01\n" +
		"create    BW-02 → new \"MFA enforcement in GitHub\"\n" +
		"  add controls: KCTL-01\n" +
		"  created without files; attach afterwards: gh api output of 2026-11-08\n" +
		"create    BW-23 → new \"Write access through a GitHub App\"\n" +
		"  add controls: KCTL-02\n" +
		"3 evidence item(s): 3 to create, 0 to update, 0 unchanged.\n" +
		"1 FILE item(s) are created without files: attach them afterwards with " +
		"oba kazan compliance evidence file add <key> --file <path>.\n" +
		"Dry run: nothing was changed.\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	assertOnlyReads(t, api.Calls())
}

// Kalkan keys are not kept: a create gets the next Kazan key, the note of its Kalkan key and the
// resolved source, its controls go in one update of the ID the create answers, against the version
// it answered, and FILE goes without files.
func TestEvidenceImportWritesWithTheNoteAndTheSource(t *testing.T) {
	api := evidenceImportAPI(t)
	created := strings.TrimSuffix(withKey(kevd07JSON, idKEVD07, "e8", "KEVD-07", "KEVD-08"), "}") + `,"controlIds":[],"version":0}`
	api.Respond("POST "+evidenceURL, http.StatusCreated, `{"data":`+created+`}`)
	api.Respond("PUT "+evidenceURL+"/e8", http.StatusOK, `{"data":`+created+`}`)
	path := writeFile(t, "evidence.csv", evidenceHeader+
		"BW-23,Write access through a GitHub App,The PR that moved writes to an App.,PULL_REQUEST,"+
		"acme/Infrastructure#49,2026-11-19,,A.5.3,KCTL-02\n")
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "import", path, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	want := "create    BW-23 → new \"Write access through a GitHub App\"\n" +
		"  add controls: KCTL-02\n" +
		"1 evidence item(s): 1 to create, 0 to update, 0 unchanged.\n" +
		"created   BW-23 → KEVD-08\n" +
		"Wrote 1 evidence item(s).\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	wantBody := `{"title":"Write access through a GitHub App","description":"The PR that moved writes to an App.\n\nKalkan: BW-23",` +
		`"type":"PULL_REQUEST","pullRequestId":"` + idShare49 + `","ticketId":null,"backupRunId":null,` +
		`"collectedAt":"2026-11-19","validUntil":null}`
	if body := api.Request("POST " + evidenceURL).Body; body != wantBody {
		t.Errorf("POST body = %s", body)
	}
	if body := api.Request("PUT " + evidenceURL + "/e8").Body; !strings.Contains(body, `"controlIds":["`+idBackup+`"],"version":0}`) {
		t.Errorf("PUT body = %s", body)
	}
}

func TestEvidenceImportCreatesAFileItemAndSaysToAttachItsFiles(t *testing.T) {
	api := evidenceImportAPI(t)
	api.Respond("POST "+evidenceURL, http.StatusCreated, `{"data":`+kevd07Detail()+`}`)
	api.Respond("PUT "+evidenceURL+"/"+idKEVD07, http.StatusOK, `{"data":`+kevd07Detail()+`}`)
	path := writeFile(t, "evidence.csv", evidenceHeader+
		"BW-02,MFA enforcement in GitHub,Org settings read.,FILE,gh api output,2026-11-08,2027-02-08,,KCTL-01\n")
	out, err := runJSON(t, "kazan", "compliance", "evidence", "import", path, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	for _, s := range []string{`"applied": 1`, `"kalkanKey": "BW-02"`, `"key": "KEVD-07"`, `"filesToAttach": true`,
		`"type": "FILE"`, `"controlsAdded": [`} {
		if !strings.Contains(out, s) {
			t.Errorf("out lacks %s:\n%s", s, out)
		}
	}
	body := api.Request("POST " + evidenceURL).Body
	if !strings.Contains(body, `"description":"Org settings read.\n\nKalkan: BW-02"`) ||
		!strings.Contains(body, `"pullRequestId":null,"ticketId":null,"backupRunId":null`) {
		t.Errorf("POST body = %s", body)
	}
}

// A second run finds the item of the first by its note and changes nothing.
func TestEvidenceImportRerunSkipsTheImportedItems(t *testing.T) {
	api := evidenceImportAPI(t, kevd07JSON)
	path := writeFile(t, "evidence.csv", evidenceHeader+
		"BW-02,MFA enforcement in GitHub,Org settings read.,FILE,gh api output of 2026-11-08,2026-11-08,2027-02-08,A.5.16,KCTL-01\n")
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "import", path, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	want := "unchanged BW-02 → KEVD-07 \"MFA enforcement in GitHub\"\n" +
		"1 evidence item(s): 0 to create, 0 to update, 1 unchanged.\n" +
		"Nothing to change.\n"
	if out != want {
		t.Errorf("out =\n%s", out)
	}
	assertOnlyReads(t, api.Calls())
}

func TestEvidenceImportUpdatesAChangedItem(t *testing.T) {
	api := evidenceImportAPI(t, kevd07JSON)
	api.Respond("GET "+evidenceURL+"/"+idKEVD07, http.StatusOK, `{"data":`+kevd07Detail()+`}`)
	api.Respond("PUT "+evidenceURL+"/"+idKEVD07, http.StatusOK, `{"data":`+kevd07Detail()+`}`)
	path := writeFile(t, "evidence.csv", evidenceHeader+
		"BW-02,MFA enforcement in GitHub,Org settings read.,FILE,,2026-11-08,2027-03-08,,KCTL-02\n")
	out, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "import", path, "--yes")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(out, "update    BW-02 → KEVD-07 \"MFA enforcement in GitHub\": validUntil, controls\n"+
		"  add controls: KCTL-02\n  remove controls: KCTL-01\n") || !strings.Contains(out, "Wrote 1 evidence item(s).") {
		t.Errorf("out =\n%s", out)
	}
	body := api.Request("PUT " + evidenceURL + "/" + idKEVD07).Body
	for _, s := range []string{`"validUntil":"2027-03-08"`, `"controlIds":["` + idBackup + `"]`, `"version":3`} {
		if !strings.Contains(body, s) {
			t.Errorf("PUT body lacks %s: %s", s, body)
		}
	}
	if n := strings.Count(strings.Join(api.Calls(), "\n"), "PUT "); n != 1 {
		t.Errorf("%d writes, want 1: %v", n, api.Calls())
	}
}

// An unknown control or source fails the dry run before any write, with every bad row listed.
func TestEvidenceImportRefusesUnknownControlsAndSources(t *testing.T) {
	api := evidenceImportAPI(t)
	api.RespondTicketKey("OPS-99", "")
	path := writeFile(t, "evidence.csv", evidenceHeader+
		"BW-02,MFA enforcement in GitHub,,FILE,,2026-11-08,,,KCTL-99\n"+
		"BW-23,Write access,,PULL_REQUEST,acme/infrastructure#50,2026-11-19,,,\n"+
		"BW-01,Access review,,TICKET,OPS-99,2026-07-03,,,\n"+
		"BW-14,Offboarding,,TICKET,Shared ISMS folder: signed checklist,2026-05-29,,,\n"+
		"BW-09,Audit log sample,,FILE,,2026-09-02,2026-08-01,,\n")
	for _, flag := range []string{"--dry-run", "--yes"} {
		_, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "import", path, flag)
		if err == nil {
			t.Fatalf("%s: no error", flag)
		}
		for _, s := range []string{"5 problem(s)", "nothing was changed",
			"line 2: BW-02: control KCTL-99 not found in this organization",
			"line 3: BW-23: pull request acme/infrastructure#50 is not shared in the PR channel",
			"line 4: BW-01: ticket OPS-99 not found",
			`line 5: BW-14: source "Shared ISMS folder: signed checklist" is not a ticket key`,
			"line 6: BW-09: valid_until 2026-08-01 is before collected_at 2026-09-02"} {
			if !strings.Contains(err.Error(), s) {
				t.Errorf("%s: err lacks %q:\n%v", flag, s, err)
			}
		}
	}
	assertOnlyReads(t, api.Calls())
}

// An unattended run must never change the organization's data by default.
func TestEvidenceImportWithoutATerminalOrYesWritesNothing(t *testing.T) {
	api := evidenceImportAPI(t)
	path := evidenceFile(t)
	_, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "import", path)
	if err == nil || !strings.Contains(err.Error(), "3 evidence item(s) would be written, but there is no terminal") ||
		!strings.Contains(err.Error(), "pass --yes") {
		t.Errorf("err = %v", err)
	}
	if _, err := runJSON(t, "kazan", "compliance", "evidence", "import", path); err == nil ||
		!strings.Contains(err.Error(), "nothing was changed") {
		t.Errorf("--json: err = %v", err)
	}
	assertOnlyReads(t, api.Calls())
}

// An item of the same title without the note, such as one made by hand, is refused before any write.
func TestEvidenceImportRefusesAnItemWithoutTheNote(t *testing.T) {
	handMade := strings.Replace(kevd07JSON, `\n\nKalkan: BW-02`, ``, 1)
	api := evidenceImportAPI(t, handMade)
	path := writeFile(t, "evidence.csv", evidenceHeader+
		"BW-02,MFA enforcement in GitHub,Org settings read.,FILE,,2026-11-08,,,\n")
	_, _, err := runCLI(t, "", "kazan", "compliance", "evidence", "import", path, "--yes")
	if err == nil || !strings.Contains(err.Error(),
		`line 2: "MFA enforcement in GitHub" already exists as KEVD-07 without the note "Kalkan: BW-02"`) {
		t.Errorf("err = %v", err)
	}
	assertOnlyReads(t, api.Calls())
}
