package compliance

import (
	"net/http"
	"reflect"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestControlGetByMultiWordName(t *testing.T) {
	newAPI(t)
	out, _, err := runCLI(t, "", "kazan", "compliance", "control", "get", "mfa", "ENFORCED")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"Name:         MFA enforced\n", "ID:           " + idMFA + "\n", "Category:     IDENTITY\n",
		"Weight:       10\n", "Outcome:      PASS\n", "Expected:     Every account signs in with MFA\n", "Version:      3\n",
		"Requirements: " + idNIS2 + "\n", "Description:  Why\n"} {
		if !strings.Contains(out, want) {
			t.Errorf("out misses %q:\n%s", want, out)
		}
	}
}

// An id is read directly, and the detail, with its version and requirement ids, is the --json result.
func TestControlGetJSONIsTheDetail(t *testing.T) {
	api := newAPI(t)
	out, err := runJSON(t, "kazan", "compliance", "control", "get", idBackup)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(strings.TrimSpace(out), "{") || !strings.Contains(out, `"description": null`) ||
		!strings.Contains(out, `"version": 7`) || !strings.Contains(out, `"requirementIds": [`) ||
		!strings.Contains(out, idA813) || strings.Contains(out, "MFA enforced") {
		t.Errorf("out = %s", out)
	}
	if calls := api.Calls(); !reflect.DeepEqual(calls, []string{controlRoute("GET", idBackup, "")}) {
		t.Errorf("calls = %v", calls)
	}
}

func TestControlGetWithoutRequirementsShowsDash(t *testing.T) {
	api := newAPI(t)
	api.Respond(controlRoute("GET", idBackup, ""), http.StatusOK,
		`{"data":`+strings.Replace(backupJSON, `["`+idA813+`"]`, `[]`, 1)+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "control", "get", idBackup)
	if err != nil || !strings.Contains(out, "Requirements: -\n") {
		t.Errorf("out %q err %v", out, err)
	}
}

func TestControlGetUnknownIDExitsTwo(t *testing.T) {
	api := newAPI(t)
	const other = "c0000000-0000-4000-8000-000000000099"
	api.Respond(controlRoute("GET", other, ""), http.StatusNotFound, `{"error":{"code":"KAZ_NOT_020","message":"Control not found"}}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "get", other)
	if client.ExitCode(err) != 2 {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
}

func TestControlGetUnknown(t *testing.T) {
	newAPI(t)
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "get", "Disk", "encryption")
	if err == nil || err.Error() != `control "Disk encryption" not found. Available controls: MFA enforced, Backups tested` ||
		client.ExitCode(err) != 1 {
		t.Errorf("err = %v", err)
	}
}

func TestControlGetForbiddenExitsThree(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+controlsURL, http.StatusForbidden, `{"error":{"code":"ORG_SEC_001","message":"Not a member"}}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "get", "MFA enforced")
	if client.ExitCode(err) != 3 {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
}
