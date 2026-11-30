package permission

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestPermissionGrantCreates(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON(""))
	api.Respond("PUT "+permissionsPath, http.StatusOK, grantsJSON("VIEW"))

	out, _, err := runCLI(t, "", "kalkan", "permission", "grant", "isms", "--user", "ana@example.com", "--level", "View")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Granted VIEW on isms to Ana\n" {
		t.Errorf("out = %q", out)
	}
	body := api.Request("PUT " + permissionsPath).Body
	if body != `[{"userId":"`+boID+`","level":"MANAGE"},{"userId":"`+anaID+`","level":"VIEW"}]` {
		t.Errorf("body = %s", body)
	}
}

func TestPermissionGrantChangesTheLevel(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON("VIEW"))
	api.Respond("PUT "+permissionsPath, http.StatusOK, grantsJSON("EDIT"))

	out, _, err := runCLI(t, "", "kalkan", "permission", "grant", "isms", "--user", anaID, "--level", "edit")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Changed Ana's level on isms from VIEW to EDIT\n" {
		t.Errorf("out = %q", out)
	}
	body := api.Request("PUT " + permissionsPath).Body
	if body != `[{"userId":"`+anaID+`","level":"EDIT"},{"userId":"`+boID+`","level":"MANAGE"}]` {
		t.Errorf("body = %s", body)
	}
}

// A grant the member already holds sends nothing, so a fill script can run it again.
func TestPermissionGrantUnchangedSendsNothing(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON("VIEW"))

	out, _, err := runCLI(t, "", "kalkan", "permission", "grant", "isms", "--user", "ana@example.com", "--level", "view")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Ana already holds VIEW on isms; nothing changed\n" {
		t.Errorf("out = %q", out)
	}
	noPut(t, api)
}

func TestPermissionGrantJSONIsTheGrantsAfter(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON(""))
	api.Respond("PUT "+permissionsPath, http.StatusOK, grantsJSON("VIEW"))
	buf := captureJSON(t)

	if _, _, err := runCLI(t, "", "kalkan", "permission", "grant", "isms", "--user", anaID, "--level", "view"); err != nil {
		t.Fatal(err)
	}
	if got := compactJSON(t, buf); !strings.HasPrefix(got, `[{"id":"g1","userId":"`+anaID+`"`) {
		t.Errorf("result = %s", got)
	}
}

func TestPermissionGrantInvalidLevelBeforeAnyCall(t *testing.T) {
	api := newPermissionAPI(t, false)
	_, _, err := runCLI(t, "", "kalkan", "permission", "grant", "isms", "--user", anaID, "--level", "owner")
	if err == nil || !strings.Contains(err.Error(), `invalid level "owner": use one of view, edit, manage`) {
		t.Fatalf("err = %v", err)
	}
	noCalls(t, api)
}

func TestPermissionGrantUnknownEmail(t *testing.T) {
	api := newPermissionAPI(t, false)
	_, _, err := runCLI(t, "", "kalkan", "permission", "grant", "isms", "--user", "nobody@example.com", "--level", "view")
	if err == nil || !strings.Contains(err.Error(), "nobody@example.com") {
		t.Fatalf("err = %v", err)
	}
	noPut(t, api)
}

// A guest above view is refused by the API with a 422, which exits 1.
func TestPermissionGrantGuestAboveViewExits1(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON(""))
	api.Respond("PUT "+permissionsPath, http.StatusUnprocessableEntity,
		`{"message":"A guest can hold at most VIEW","code":"KLK_VAL_003"}`)
	_, _, err := runCLI(t, "", "kalkan", "permission", "grant", "isms", "--user", anaID, "--level", "edit")
	if client.ExitCode(err) != 1 || !strings.Contains(err.Error(), "at most VIEW") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
}
