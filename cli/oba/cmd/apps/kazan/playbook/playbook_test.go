package playbook

import (
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// bodyOf decodes the body of the request sent to route.
func bodyOf(t *testing.T, api *clitest.MockAPI, route string) map[string]any {
	t.Helper()
	var got map[string]any
	if err := json.Unmarshal([]byte(api.Request(route).Body), &got); err != nil {
		t.Fatalf("body of %s: %v", route, err)
	}
	return got
}

// noWrite fails the test when the run sent anything but a read.
func noWrite(t *testing.T, api *clitest.MockAPI) {
	t.Helper()
	for _, call := range api.Calls() {
		if !strings.HasPrefix(call, "GET ") {
			t.Errorf("a write was sent: %v", api.Calls())
		}
	}
}

func TestListPrintsTheTableAndSendsTheSearch(t *testing.T) {
	api := newPlaybookAPI(t)
	api.Handle("GET "+listURL, func(w http.ResponseWriter, r *http.Request) {
		if got := r.URL.RawQuery; got != "search=ransom" {
			t.Errorf("query = %q", got)
		}
		_, _ = io.WriteString(w, kpbk1List)
	})
	out, _, err := runCLI(t, "", "kazan", "playbook", "list", "--search", " ransom ")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(out, "KEY      TITLE       RUNBOOKS  UPDATED\nKPBK-01  Ransomware  2         ") {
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

func TestGetPrintsEveryRunbookWithItsCondition(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, listURL, "KPBK-01", kpbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, kpbk1Body)
	out, _, err := runCLI(t, "", "kazan", "playbook", "get", " kpbk-01 ")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{
		"Key:         KPBK-01\n",
		"Title:       Ransomware\n",
		"Updated by:  Ada Lovelace\n",
		"Version:     3\n",
		"ID:          " + idKPBK1 + "\n",
		"\nDescription:\n  Files are encrypted.\n  A ransom note appears.\n",
		"\nRunbooks (2):\n",
		"\n1. KRBK-04 Isolate hosts\n   Runbook ID: " + idKRBK4 + "\n   When:\n     Always first.\n",
		"\n2. KRBK-01 Restore database\n   Runbook ID: " + idKRBK1 + "\n   When:\n     When backups are intact.\n     Otherwise skip it.\n",
	} {
		if !strings.Contains(out, want) {
			t.Errorf("out lacks %q:\n%s", want, out)
		}
	}
	if calls := api.Calls(); len(calls) != 2 || calls[0] != "GET "+listURL || calls[1] != "GET "+itemURL {
		t.Errorf("calls = %v", calls)
	}
}

func TestGetJSONPrintsThePlaybookNotTheLookup(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, listURL, "KPBK-01", kpbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, kpbk1Body)
	buf := withJSON(t)
	if _, _, err := runCLI(t, "", "kazan", "playbook", "get", "KPBK-01"); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	got := strings.TrimSpace(buf.String())
	if !strings.HasPrefix(got, "{") || !strings.Contains(got, `"condition": "Always first."`) || strings.Contains(got, `"runbookCount"`) {
		t.Errorf("json = %s", got)
	}
}

func TestGetUnknownKeyExits2(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, listURL, "KPBK-1", noneList)
	_, _, err := runCLI(t, "", "kazan", "playbook", "get", "kpbk-1")
	if err == nil || err.Error() != "KAZ_NOT_033: playbook KPBK-1 not found in this organization" || client.ExitCode(err) != 2 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
	if calls := api.Calls(); len(calls) != 1 {
		t.Errorf("calls = %v", calls)
	}
}

func TestGetSeveralMatchesAreRefusedWithTheirIDs(t *testing.T) {
	api := newPlaybookAPI(t)
	second := strings.Replace(kpbk1Row, idKPBK1, "e0000000-0000-4000-8000-000000000002", 1)
	respondByKey(t, api, listURL, "KPBK-01", `{"data":[`+kpbk1Row+`,`+second+`]}`)
	_, _, err := runCLI(t, "", "kazan", "playbook", "get", "KPBK-01")
	if err == nil || !strings.Contains(err.Error(), "2 playbooks have the key KPBK-01; pass the id instead") ||
		!strings.Contains(err.Error(), "e0000000-0000-4000-8000-000000000002") {
		t.Fatalf("err = %v", err)
	}
}

func TestCreateResolvesTheRunbookKeysAndSendsThePairsInOrder(t *testing.T) {
	api := newPlaybookAPI(t)
	runbookKRBK1(t, api)
	api.Respond("POST "+listURL, http.StatusCreated, kpbk1Body)
	out, _, err := runCLI(t, "", "kazan", "playbook", "create", "--title", " Ransomware ",
		"--runbook", idKRBK4, "--when", " Always first. ",
		"--runbook", "krbk-01", "--when", "When backups are intact.")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Created playbook KPBK-01 \"Ransomware\"\n" {
		t.Errorf("out = %q", out)
	}
	want := `{"title":"Ransomware","description":null,"runbooks":[` +
		`{"runbookId":"` + idKRBK4 + `","condition":"Always first."},` +
		`{"runbookId":"` + idKRBK1 + `","condition":"When backups are intact."}]}`
	if got := api.Request("POST " + listURL).Body; got != want {
		t.Errorf("body = %s\nwant   %s", got, want)
	}
	if calls := api.Calls(); len(calls) != 2 || calls[0] != "GET "+runbooksURL {
		t.Errorf("calls = %v", calls)
	}
}

func TestCreateJSONPrintsTheCreatedPlaybookNotTheLookup(t *testing.T) {
	api := newPlaybookAPI(t)
	runbookKRBK1(t, api)
	api.Respond("POST "+listURL, http.StatusCreated, kpbk1Body)
	buf := withJSON(t)
	if _, _, err := runCLI(t, "", "kazan", "playbook", "create", "--title", "Ransomware",
		"--runbook", "KRBK-01", "--when", "Always."); err != nil {
		t.Fatal(err)
	}
	if err := jsonout.Flush(); err != nil {
		t.Fatal(err)
	}
	if got := buf.String(); !strings.Contains(got, `"key": "KPBK-01"`) || strings.Contains(got, `"stepCount"`) {
		t.Errorf("json = %s", got)
	}
}

func TestCreateRefusalsMakeNoCall(t *testing.T) {
	pairs := func(n int) []string {
		var args []string
		for i := 1; i <= n; i++ {
			args = append(args, "--runbook", fmt.Sprintf("KRBK-%02d", i), "--when", "w")
		}
		return args
	}
	tests := []struct {
		name string
		args []string
		want string
	}{
		{"no title", []string{"--runbook", "KRBK-01", "--when", "w"}, "--title is required"},
		{"blank title", []string{"--title", " ", "--runbook", "KRBK-01", "--when", "w"}, "--title must not be blank"},
		{"no runbook", []string{"--title", "t"}, "a playbook needs at least one runbook"},
		{"runbook without when", []string{"--title", "t", "--runbook", "KRBK-01", "--runbook", "KRBK-02", "--when", "w"},
			"every --runbook needs its --when: got 2 --runbook and 1 --when"},
		{"when without runbook", []string{"--title", "t", "--when", "w"}, "got 0 --runbook and 1 --when"},
		{"blank when", []string{"--title", "t", "--runbook", "KRBK-01", "--when", "  "}, "--when 1 is blank: say when the agent runs KRBK-01"},
		{"runbook twice", []string{"--title", "t", "--runbook", "KRBK-01", "--when", "a", "--runbook", "krbk-01", "--when", "b"},
			"runbook krbk-01 is given twice (--runbook 1 and 2)"},
		{"bare runbook number", []string{"--title", "t", "--runbook", "4", "--when", "a"}, "--runbook 1: \"4\" is a number, not a key: pass the whole key, such as KRBK-04"},
		{"too many runbooks", append([]string{"--title", "t"}, pairs(21)...), "a playbook has at most 20 runbooks, got 21"},
		{"when too long", []string{"--title", "t", "--runbook", "KRBK-01", "--when", strings.Repeat("x", 2001)},
			"--when 1 must be at most 2000 characters, got 2001"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newPlaybookAPI(t)
			_, _, err := runCLI(t, "", append([]string{"kazan", "playbook", "create"}, tt.args...)...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestCreateKeyAndIDOfTheSameRunbookAreRefusedBeforeTheWrite(t *testing.T) {
	api := newPlaybookAPI(t)
	runbookKRBK1(t, api)
	_, _, err := runCLI(t, "", "kazan", "playbook", "create", "--title", "t",
		"--runbook", idKRBK1, "--when", "a", "--runbook", "KRBK-01", "--when", "b")
	if err == nil || !strings.Contains(err.Error(), "--runbook 1 and 2 name the same runbook "+idKRBK1) {
		t.Fatalf("err = %v", err)
	}
	noWrite(t, api)
}

func TestCreateUnknownRunbookExits2(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, runbooksURL, "KRBK-09", noneList)
	_, _, err := runCLI(t, "", "kazan", "playbook", "create", "--title", "t", "--runbook", "KRBK-09", "--when", "a")
	if err == nil || client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "--runbook 1: KAZ_NOT_032: runbook KRBK-09 not found") {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
	noWrite(t, api)
}

// updateAPI serves KPBK-01 and answers its update.
func updateAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	api := newPlaybookAPI(t)
	respondByKey(t, api, listURL, "KPBK-01", kpbk1List)
	api.Respond("GET "+itemURL, http.StatusOK, kpbk1Body)
	api.Respond("PUT "+itemURL, http.StatusOK, kpbk1Body)
	return api
}

func TestUpdateTitleKeepsEverythingElseAndSendsTheVersionRead(t *testing.T) {
	api := updateAPI(t)
	out, _, err := runCLI(t, "", "kazan", "playbook", "update", "kpbk-01", "--title", "Ransomware on a laptop")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Updated playbook KPBK-01 \"Ransomware\"\n" {
		t.Errorf("out = %q", out)
	}
	want := map[string]any{
		"title": "Ransomware on a laptop", "description": "Files are encrypted.\nA ransom note appears.", "version": float64(3),
		"runbooks": []any{
			map[string]any{"runbookId": idKRBK4, "condition": "Always first."},
			map[string]any{"runbookId": idKRBK1, "condition": "When backups are intact.\nOtherwise skip it."},
		},
	}
	if got := bodyOf(t, api, "PUT "+itemURL); !reflect.DeepEqual(got, want) {
		t.Errorf("body = %v\nwant   %v", got, want)
	}
}

func TestUpdatePairsReplaceTheRunbooksAndEmptyDescriptionClearsIt(t *testing.T) {
	api := updateAPI(t)
	runbookKRBK1(t, api)
	if _, _, err := runCLI(t, "", "kazan", "playbook", "update", "KPBK-01", "--description", "",
		"--runbook", "KRBK-01", "--when", "Always."); err != nil {
		t.Fatal(err)
	}
	want := map[string]any{
		"title": "Ransomware", "description": nil, "version": float64(3),
		"runbooks": []any{map[string]any{"runbookId": idKRBK1, "condition": "Always."}},
	}
	if got := bodyOf(t, api, "PUT "+itemURL); !reflect.DeepEqual(got, want) {
		t.Errorf("body = %v\nwant   %v", got, want)
	}
}

func TestUpdateEqualValuesSendsNoPut(t *testing.T) {
	api := updateAPI(t)
	out, _, err := runCLI(t, "", "kazan", "playbook", "update", "KPBK-01", "--title", "Ransomware",
		"--runbook", idKRBK4, "--when", "Always first.",
		"--runbook", idKRBK1, "--when", "When backups are intact.\nOtherwise skip it.")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Nothing to update: KPBK-01 \"Ransomware\" already has these values.\n" {
		t.Errorf("out = %q", out)
	}
	noWrite(t, api)
}

func TestUpdateRefusalsMakeNoCall(t *testing.T) {
	tests := []struct {
		name string
		args []string
		want string
	}{
		{"no flag", []string{"KPBK-01"}, terminal.ErrNothingToUpdate.Error()},
		{"blank title", []string{"KPBK-01", "--title", ""}, "--title must not be blank"},
		{"unpaired runbook", []string{"KPBK-01", "--runbook", "KRBK-01"}, "every --runbook needs its --when"},
		{"bare number", []string{"1", "--title", "x"}, "KPBK-01"},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newPlaybookAPI(t)
			_, _, err := runCLI(t, "", append([]string{"kazan", "playbook", "update"}, tt.args...)...)
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestUpdateStaleVersionShowsTheAPIError(t *testing.T) {
	api := updateAPI(t)
	api.Respond("PUT "+itemURL, http.StatusConflict, `{"error":{"code":"KAZ_STA_041",`+
		`"message":"The playbook was changed meanwhile; reload it and apply your change again."}}`)
	_, _, err := runCLI(t, "", "kazan", "playbook", "update", "KPBK-01", "--title", "x")
	if err == nil || !strings.Contains(err.Error(), "KAZ_STA_041") {
		t.Fatalf("err = %v", err)
	}
}

func TestDeleteWithoutTerminalDeletes(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, listURL, "KPBK-01", kpbk1List)
	api.Respond("DELETE "+itemURL, http.StatusNoContent, "")
	out, _, err := runCLI(t, "", "kazan", "playbook", "delete", "KPBK-01")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Deleted playbook KPBK-01 \"Ransomware\"\n" {
		t.Errorf("out = %q", out)
	}
}

func TestDeleteInUseNamesTheTicketsAndAlertRoutes(t *testing.T) {
	api := newPlaybookAPI(t)
	respondByKey(t, api, listURL, "KPBK-01", kpbk1List)
	api.Respond("DELETE "+itemURL, http.StatusConflict, `{"error":{"code":"KAZ_STA_042",`+
		`"message":"Open incident or drill tickets or alert routes use this playbook. Point them at another playbook first.",`+
		`"errorValues":{"ticketKeys":["OPS-41"],"alertRouteSystemKeys":["billing"]}}}`)
	_, _, err := runCLI(t, "", "kazan", "playbook", "delete", "KPBK-01")
	if err == nil || !strings.Contains(err.Error(), "KAZ_STA_042") || !strings.Contains(err.Error(), `ticketKeys: ["OPS-41"]`) ||
		!strings.Contains(err.Error(), `alertRouteSystemKeys: ["billing"]`) {
		t.Fatalf("err = %v", err)
	}
}

func TestDeleteOnTerminalCanBeCancelled(t *testing.T) {
	api := newPlaybookAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	respondByKey(t, api, listURL, "KPBK-01", kpbk1List)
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
