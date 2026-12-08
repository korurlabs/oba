package playbook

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
	api := newPlaybookAPI(t)
	api.Handle("GET "+listURL, func(w http.ResponseWriter, r *http.Request) {
		if got := r.URL.RawQuery; got != "search=restore" {
			t.Errorf("query = %q", got)
		}
		_, _ = io.WriteString(w, kpbk1List)
	})
	out, _, err := runCLI(t, "", "kazan", "playbook", "list", "--search", " restore ")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(out, "KEY      TITLE             STEPS  UPDATED\nKPBK-01  Restore database  2      ") {
		t.Errorf("out = %q", out)
	}
}

func TestListWithoutPlaybooks(t *testing.T) {
	api := newPlaybookAPI(t)
	api.Respond("GET "+listURL, http.StatusOK, noneList)
	out, _, err := runCLI(t, "", "kazan", "playbook", "list")
	if err != nil {
		t.Fatal(err)
	}
	if out != "No playbooks found.\n" {
		t.Errorf("out = %q", out)
	}
}

func TestGetPrintsEveryStepInFull(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, "KPBK-01", kpbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, kpbk1Body)
	out, _, err := runCLI(t, "", "kazan", "playbook", "get", " kpbk-01 ")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"Key:         KPBK-01\n",
		"Title:       Restore database\n",
		"Updated by:  Ada Lovelace\n",
		"Version:     3\n",
		"ID:          " + idKPBK1 + "\n",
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

func TestGetJSONPrintsThePlaybookNotTheLookup(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, "KPBK-01", kpbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, kpbk1Body)
	buf := withJSON(t)
	if _, _, err := runCLI(t, "", "kazan", "playbook", "get", "KPBK-01"); err != nil {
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
	api := newPlaybookAPI(t)
	// An exact filter for KPBK-1 finds nothing; a search would have found KPBK-10 to KPBK-19.
	respondByKey(t, api, "KPBK-1", noneList)
	_, _, err := runCLI(t, "", "kazan", "playbook", "get", "kpbk-1")
	if err == nil || err.Error() != "KAZ_NOT_032: playbook KPBK-1 not found in this organization" || client.ExitCode(err) != 2 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestGetSeveralMatchesAreRefusedWithTheirIDs(t *testing.T) {
	api := newPlaybookAPI(t)
	second := strings.Replace(kpbk1Row, idKPBK1, "f0000000-0000-4000-8000-000000000002", 1)
	respondByKey(t, api, "KPBK-01", `{"data":[`+kpbk1Row+`,`+second+`]}`)
	_, _, err := runCLI(t, "", "kazan", "playbook", "get", "KPBK-01")
	if err == nil || !strings.Contains(err.Error(), "2 playbooks have the key KPBK-01; pass the id instead") ||
		!strings.Contains(err.Error(), idKPBK1) || !strings.Contains(err.Error(), "f0000000-0000-4000-8000-000000000002") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestGetBareNumberIsRefusedBeforeAnyCall(t *testing.T) {
	api := newPlaybookAPI(t)
	_, _, err := runCLI(t, "", "kazan", "playbook", "get", "7")
	if err == nil || !strings.Contains(err.Error(), "KPBK-07") {
		t.Fatalf("err = %v", err)
	}
	if calls := api.Calls(); len(calls) != 0 {
		t.Errorf("calls = %v", calls)
	}
}

func TestCreateSendsStdinUnchanged(t *testing.T) {
	api := newPlaybookAPI(t)
	api.Respond("POST "+listURL, http.StatusCreated, kpbk1Body)
	in := `{"title": "Restore database", "steps": [{"title": "a", "instructions": "b", "command": null, "expectedOutcome": "c"}]}`
	out, _, err := runCLI(t, in, "kazan", "playbook", "create")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Created playbook KPBK-01 \"Restore database\"\n" {
		t.Errorf("out = %q", out)
	}
	want := `{"title":"Restore database","steps":[{"title":"a","instructions":"b","command":null,"expectedOutcome":"c"}]}`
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
		{"no stdin", ``, "no JSON on stdin; pass one JSON object, as 'oba kazan playbook create --help' shows", true},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newPlaybookAPI(t)
			if tt.terminal {
				clitest.FakeTerminal(t, &stdinIsTerminal, true)
			}
			_, _, err := runCLI(t, tt.stdin, "kazan", "playbook", "create")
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
	newPlaybookAPI(t)
	out, _, err := runCLI(t, "", "kazan", "playbook", "create", "--help")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{`"title": string,  (required)`, `"steps": array  (required)`, "Each step:",
		`"command": string | null,`, `"expectedOutcome": string  (required)`} {
		if !strings.Contains(out, want) {
			t.Errorf("help lacks %q:\n%s", want, out)
		}
	}
}

func TestUpdateMergesGivenKeysAndSendsTheVersionRead(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, "KPBK-01", kpbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, kpbk1Body)
	api.Respond("PUT "+itemURL, http.StatusOK, kpbk1Body)
	out, _, err := runCLI(t, `{"description": null}`, "kazan", "playbook", "update", "kpbk-01")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Updated playbook KPBK-01 \"Restore database\"\n" {
		t.Errorf("out = %q", out)
	}
	body := api.Request("PUT " + itemURL).Body
	for _, want := range []string{`"description":null`, `"title":"Restore database"`, `"version":3`,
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

	api := newPlaybookAPI(t)
	respondByKey(t, api, "KPBK-01", kpbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, kpbk1Body)
	out, _, err := runCLI(t, `{"steps": `+steps+`}`, "kazan", "playbook", "update", "KPBK-01")
	if err != nil || !strings.HasPrefix(out, "Nothing to update:") {
		t.Fatalf("equal steps with ids: out %q err %v", out, err)
	}

	api = newPlaybookAPI(t)
	respondByKey(t, api, "KPBK-01", kpbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, kpbk1Body)
	api.Respond("PUT "+itemURL, http.StatusOK, kpbk1Body)
	changed := strings.Replace(steps, `"Check the data"`, `"Check the orders"`, 1)
	if _, _, err := runCLI(t, `{"steps": `+changed+`}`, "kazan", "playbook", "update", "KPBK-01"); err != nil {
		t.Fatal(err)
	}
	body := api.Request("PUT " + itemURL).Body
	if !strings.Contains(body, `"title":"Check the orders"`) || strings.Contains(body, `"id"`) {
		t.Errorf("body = %s", body)
	}
}

func TestUpdateEqualValuesSendsNoPut(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, "KPBK-01", kpbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, kpbk1Body)
	out, _, err := runCLI(t, `{"title": "Restore database"}`, "kazan", "playbook", "update", "KPBK-01")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Nothing to update: KPBK-01 \"Restore database\" already has these values.\n" {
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
		{"empty object", `{}`, "KPBK-01", terminal.ErrNothingToUpdate.Error()},
		{"unknown key", `{"titel":"x"}`, "KPBK-01", `unknown field "titel". Did you mean "title"?`},
		{"bare number", `{"title":"x"}`, "1", "KPBK-01"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newPlaybookAPI(t)
			_, _, err := runCLI(t, tt.stdin, "kazan", "playbook", "update", tt.key)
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
	api := newPlaybookAPI(t)
	respondByKey(t, api, "KPBK-01", kpbk1List)
	api.Respond("DELETE "+itemURL, http.StatusNoContent, "")
	out, _, err := runCLI(t, "", "kazan", "playbook", "delete", "KPBK-01")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Deleted playbook KPBK-01 \"Restore database\"\n" {
		t.Errorf("out = %q", out)
	}
}

func TestDeleteInUseNamesTheTicketsAndVulnerabilities(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, "KPBK-01", kpbk1List)
	api.Respond("DELETE "+itemURL, http.StatusConflict, `{"error":{"code":"KAZ_STA_040",`+
		`"message":"Open drill tickets or vulnerabilities use this playbook. Point them at another playbook first.",`+
		`"errorValues":{"ticketKeys":["OPS-41"],"vulnerabilityKeys":["KVE-03"]}}}`)
	_, _, err := runCLI(t, "", "kazan", "playbook", "delete", "KPBK-01")
	if err == nil || !strings.Contains(err.Error(), "KAZ_STA_040") || !strings.Contains(err.Error(), `ticketKeys: ["OPS-41"]`) ||
		!strings.Contains(err.Error(), `vulnerabilityKeys: ["KVE-03"]`) {
		t.Fatalf("err = %v", err)
	}
}

func TestDeleteOnTerminalCanBeCancelled(t *testing.T) {
	api := newPlaybookAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	respondByKey(t, api, "KPBK-01", kpbk1List)
	out, _, err := runCLI(t, "n\n", "kazan", "playbook", "delete", "KPBK-01")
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
