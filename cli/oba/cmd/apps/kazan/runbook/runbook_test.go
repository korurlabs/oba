package runbook

import (
	"io"
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

func TestListPrintsTheTableAndSendsTheSearch(t *testing.T) {
	api := newRunbookAPI(t)
	api.Handle("GET "+listURL, func(w http.ResponseWriter, r *http.Request) {
		if got := r.URL.RawQuery; got != "search=restore" {
			t.Errorf("query = %q", got)
		}
		_, _ = io.WriteString(w, krbk1List)
	})
	out, _, err := runCLI(t, "", "kazan", "runbook", "list", "--search", " restore ")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(out, "KEY      TITLE             STEPS  UPDATED\nKRBK-01  Restore database  2      ") {
		t.Errorf("out = %q", out)
	}
}

func TestListWithoutRunbooks(t *testing.T) {
	api := newRunbookAPI(t)
	api.Respond("GET "+listURL, http.StatusOK, noneList)
	out, _, err := runCLI(t, "", "kazan", "runbook", "list")
	if err != nil {
		t.Fatal(err)
	}
	if out != "No runbooks found.\n" {
		t.Errorf("out = %q", out)
	}
}

func TestGetPrintsEveryStepInFull(t *testing.T) {
	api := newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	out, _, err := runCLI(t, "", "kazan", "runbook", "get", " krbk-01 ")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"Key:         KRBK-01\n",
		"Title:       Restore database\n",
		"Updated by:  Ada Lovelace\n",
		"Version:     3\n",
		"ID:          " + idKRBK1 + "\n",
		"\nDescription:\n  Proves the restore.\n  Within the RTO.\n",
		"\nSteps (2):\n",
		"\n1. Find the restore point\n" +
			"   ID: " + idStep1 + "\n" +
			"   Instructions:\n     Read the earliest\n     and latest restore time.\n" +
			"   Command:\n     az postgres flexible-server show --name production-db\n" +
			"   Expected outcome:\n     Both times are printed.\n",
		"\n2. Check the data\n" +
			"   ID: " + idStep2 + "\n" +
			"   Instructions:\n     Count the rows of the orders table.\n" +
			"   Expected outcome:\n     The count matches production.\n",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
	if strings.Count(out, "Command:") != 1 {
		t.Errorf("a step without a command printed one:\n%s", out)
	}
	if calls := api.Calls(); len(calls) != 2 || calls[0] != "GET "+listURL || calls[1] != "GET "+itemURL {
		t.Errorf("calls = %v", calls)
	}
}

func TestGetJSONPrintsTheRunbookNotTheLookup(t *testing.T) {
	api := newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	buf := withJSON(t)
	if _, _, err := runCLI(t, "", "kazan", "runbook", "get", "KRBK-01"); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	got := strings.TrimSpace(buf.String())
	if !strings.HasPrefix(got, "{") || !strings.Contains(got, `"expectedOutcome": "Both times are printed."`) {
		t.Errorf("json = %s", got)
	}
}

func TestGetUnknownKeyExits2(t *testing.T) {
	api := newRunbookAPI(t)
	// An exact filter for KRBK-1 finds nothing; a search would have found KRBK-10 to KRBK-19.
	respondByKey(t, api, "KRBK-1", noneList)
	_, _, err := runCLI(t, "", "kazan", "runbook", "get", "krbk-1")
	if err == nil || err.Error() != "KAZ_NOT_032: runbook KRBK-1 not found in this organization" || client.ExitCode(err) != 2 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestGetSeveralMatchesAreRefusedWithTheirIDs(t *testing.T) {
	api := newRunbookAPI(t)
	second := strings.Replace(krbk1Row, idKRBK1, "f0000000-0000-4000-8000-000000000002", 1)
	respondByKey(t, api, "KRBK-01", `{"data":[`+krbk1Row+`,`+second+`]}`)
	_, _, err := runCLI(t, "", "kazan", "runbook", "get", "KRBK-01")
	if err == nil || !strings.Contains(err.Error(), "2 runbooks have the key KRBK-01; pass the id instead") ||
		!strings.Contains(err.Error(), idKRBK1) || !strings.Contains(err.Error(), "f0000000-0000-4000-8000-000000000002") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestGetBareNumberIsRefusedBeforeAnyCall(t *testing.T) {
	api := newRunbookAPI(t)
	_, _, err := runCLI(t, "", "kazan", "runbook", "get", "7")
	if err == nil || !strings.Contains(err.Error(), "KRBK-07") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

// Without --control and --asset the runbook is created with empty sets, which the API needs on
// every write; the values of stdin go out as they were given.
func TestCreateSendsStdinValuesAndEmptyLinks(t *testing.T) {
	api := newRunbookAPI(t)
	api.Respond("POST "+listURL, http.StatusCreated, krbk1Body)
	in := `{"title": "Restore database", "steps": [{"title": "a", "instructions": "b", "command": null, "expectedOutcome": "c"}]}`
	out, _, err := runCLI(t, in, "kazan", "runbook", "create")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Created runbook KRBK-01 \"Restore database\"\n" {
		t.Errorf("out = %q", out)
	}
	want := `{"assetIds":[],"controlIds":[],"steps":[{"title":"a","instructions":"b","command":null,"expectedOutcome":"c"}],"title":"Restore database"}`
	if got := api.Request("POST " + listURL).Body; got != want {
		t.Errorf("body = %s", got)
	}
}

func TestCreateRefusals(t *testing.T) {
	tests := []struct {
		name, stdin, want string
		terminal          bool
	}{
		{"unknown key", `{"titel":"x","steps":[]}`, `unknown field "titel". Did you mean "title"?`, false},
		{"unknown step key", `{"title":"x","steps":[{"title":"a"},{"title":"b","expectedOutcom":"c"}]}`,
			`step 2: unknown field "expectedOutcom". Did you mean "expectedOutcome"?`, false},
		{"not an object", `[1]`, "not an array", false},
		{"no stdin", ``, "no JSON on stdin; pass one JSON object, as 'oba kazan runbook create --help' shows", true},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newRunbookAPI(t)
			if tt.terminal {
				clitest.FakeTerminal(t, &stdinIsTerminal, true)
			}
			_, _, err := runCLI(t, tt.stdin, "kazan", "runbook", "create")
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestCreateHelpListsTheLiveFieldsAndTheStepFields(t *testing.T) {
	newRunbookAPI(t)
	out, _, err := runCLI(t, "", "kazan", "runbook", "create", "--help")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{`"title": string,  (required)`, `"steps": array,  (required)`, `"controlIds": array,  (required)`, "Each step:",
		`"command": string | null,`, `"expectedOutcome": string  (required)`} {
		if !strings.Contains(out, want) {
			t.Errorf("help lacks %q:\n%s", want, out)
		}
	}
}

func TestUpdateMergesGivenKeysAndSendsTheVersionRead(t *testing.T) {
	api := newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	api.Respond("PUT "+itemURL, http.StatusOK, krbk1Body)
	out, _, err := runCLI(t, `{"description": null}`, "kazan", "runbook", "update", "krbk-01")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Updated runbook KRBK-01 \"Restore database\"\n" {
		t.Errorf("out = %q", out)
	}
	body := api.Request("PUT " + itemURL).Body
	for _, want := range []string{`"description":null`, `"title":"Restore database"`, `"version":3`,
		`"controlIds":["` + idKCTL7 + `"]`, `"assetIds":["` + idKAST3 + `"]`,
		`"title":"Find the restore point"`, `"title":"Check the data"`} {
		if !strings.Contains(body, want) {
			t.Errorf("body lacks %s: %s", want, body)
		}
	}
	if strings.Contains(body, `"key"`) || strings.Contains(body, `"updatedById"`) || strings.Contains(body, `"id"`) {
		t.Errorf("body carries response-only fields: %s", body)
	}
}

// The steps of 'get --json' carry their ids, which the request does not take: piped back, they
// pass the key check, count as unchanged when equal, and go out without their ids.
func TestUpdateTakesStepsWithTheirIDsFromGetJSON(t *testing.T) {
	steps := `[{"id":"` + idStep1 + `","title":"Find the restore point","instructions":"Read the earliest\nand latest restore time.",` +
		`"command":"az postgres flexible-server show --name production-db","expectedOutcome":"Both times are printed."},` +
		`{"id":"` + idStep2 + `","title":"Check the data","instructions":"Count the rows of the orders table.","command":null,` +
		`"expectedOutcome":"The count matches production."}]`

	api := newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	out, _, err := runCLI(t, `{"steps": `+steps+`}`, "kazan", "runbook", "update", "KRBK-01")
	if err != nil || !strings.HasPrefix(out, "Nothing to update:") {
		t.Fatalf("equal steps with ids: out %q err %v", out, err)
	}

	api = newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	api.Respond("PUT "+itemURL, http.StatusOK, krbk1Body)
	changed := strings.Replace(steps, `"Check the data"`, `"Check the orders"`, 1)
	if _, _, err := runCLI(t, `{"steps": `+changed+`}`, "kazan", "runbook", "update", "KRBK-01"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + itemURL).Body
	if !strings.Contains(body, `"title":"Check the orders"`) || strings.Contains(body, `"id"`) {
		t.Errorf("body = %s", body)
	}
}

func TestUpdateEqualValuesSendsNoPut(t *testing.T) {
	api := newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, krbk1Body)
	out, _, err := runCLI(t, `{"title": "Restore database"}`, "kazan", "runbook", "update", "KRBK-01")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Nothing to update: KRBK-01 \"Restore database\" already has these values.\n" {
		t.Errorf("out = %q", out)
	}
	if calls := api.Calls(); len(calls) != 2 || calls[1] != "GET "+itemURL {
		t.Errorf("calls = %v", calls)
	}
}

func TestUpdateRefusals(t *testing.T) {
	tests := []struct {
		name, stdin, key, want string
	}{
		{"empty object", `{}`, "KRBK-01", terminal.ErrNothingToUpdate.Error()},
		{"unknown key", `{"titel":"x"}`, "KRBK-01", `unknown field "titel". Did you mean "title"?`},
		{"bare number", `{"title":"x"}`, "1", "KRBK-01"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newRunbookAPI(t)
			_, _, err := runCLI(t, tt.stdin, "kazan", "runbook", "update", tt.key)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestDeleteWithoutTerminalDeletes(t *testing.T) {
	api := newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("DELETE "+itemURL, http.StatusNoContent, "")
	out, _, err := runCLI(t, "", "kazan", "runbook", "delete", "KRBK-01")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Deleted runbook KRBK-01 \"Restore database\"\n" {
		t.Errorf("out = %q", out)
	}
}

func TestDeleteInUseNamesTheTicketsVulnerabilitiesAndPlaybooks(t *testing.T) {
	api := newRunbookAPI(t)
	respondByKey(t, api, "KRBK-01", krbk1List)
	api.Respond("DELETE "+itemURL, http.StatusConflict, `{"error":{"code":"KAZ_STA_040",`+
		`"message":"Open drill tickets, vulnerabilities or playbooks use this runbook. Point them at another runbook first.",`+
		`"errorValues":{"ticketKeys":["OPS-41"],"vulnerabilityKeys":["KVE-03"],"playbookKeys":["KPBK-02"]}}}`)
	_, _, err := runCLI(t, "", "kazan", "runbook", "delete", "KRBK-01")
	if err == nil || !strings.Contains(err.Error(), "KAZ_STA_040") || !strings.Contains(err.Error(), `ticketKeys: ["OPS-41"]`) ||
		!strings.Contains(err.Error(), `vulnerabilityKeys: ["KVE-03"]`) || !strings.Contains(err.Error(), `playbookKeys: ["KPBK-02"]`) ||
		!strings.Contains(err.Error(), "Open drill tickets, vulnerabilities or playbooks use this runbook.") {
		t.Fatalf("err = %v", err)
	}
}

func TestDeleteOnTerminalCanBeCancelled(t *testing.T) {
	api := newRunbookAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	respondByKey(t, api, "KRBK-01", krbk1List)
	out, _, err := runCLI(t, "n\n", "kazan", "runbook", "delete", "KRBK-01")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasSuffix(out, "Cancelled.\n") {
		t.Errorf("out = %q", out)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}
