package permission

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

func TestPermissionRevokeWithYes(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON("VIEW"))
	api.Respond("PUT "+permissionsPath, http.StatusOK, grantsJSON(""))

	out, _, err := runCLI(t, "", "kalkan", "permission", "revoke", "isms", "--user", "ana@example.com", "--yes")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Revoked Ana's VIEW on isms\n" {
		t.Errorf("out = %q", out)
	}
	if body := api.Request("PUT " + permissionsPath).Body; body != `[{"userId":"`+boID+`","level":"MANAGE"}]` {
		t.Errorf("body = %s", body)
	}
}

// Revoking the only grant sends an empty list rather than null.
func TestPermissionRevokeTheLastGrantSendsAnEmptyList(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusOK, `{"data":[{"id":"g2","userId":"`+boID+`","displayName":"Bo","level":"MANAGE"}]}`)
	api.Respond("PUT "+permissionsPath, http.StatusOK, `{"data":[]}`)

	if _, _, err := runCLI(t, "", "kalkan", "permission", "revoke", "isms", "--user", boID, "-y"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("PUT " + permissionsPath).Body; body != `[]` {
		t.Errorf("body = %s", body)
	}
}

func TestPermissionRevokeWithoutTerminalNeedsYes(t *testing.T) {
	api := newPermissionAPI(t, false)
	_, _, err := runCLI(t, "", "kalkan", "permission", "revoke", "isms", "--user", anaID)
	if err != terminal.ErrRevokeNeedsYes {
		t.Fatalf("err = %v", err)
	}
	noCalls(t, api)
}

func TestPermissionRevokeAsksAndConfirms(t *testing.T) {
	api := newPermissionAPI(t, true)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON("EDIT"))
	api.Respond("PUT "+permissionsPath, http.StatusOK, grantsJSON(""))

	out, _, err := runCLI(t, "y\n", "kalkan", "permission", "revoke", "isms", "--user", anaID)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Revoke Ana's EDIT on isms?") || !strings.HasSuffix(out, "Revoked Ana's EDIT on isms\n") {
		t.Errorf("out = %q", out)
	}
}

func TestPermissionRevokeAsksAndCancels(t *testing.T) {
	api := newPermissionAPI(t, true)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON("EDIT"))
	buf := captureJSON(t)

	out, _, err := runCLI(t, "n\n", "kalkan", "permission", "revoke", "isms", "--user", anaID)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasSuffix(out, "Cancelled.\n") {
		t.Errorf("out = %q", out)
	}
	noPut(t, api)
	if got := flushJSON(t, buf); got != "null" {
		t.Errorf("result = %q, want null", got)
	}
}

// A member without a grant is reported, nothing is sent and the run succeeds, so a script that
// revokes twice does not fail.
func TestPermissionRevokeNoGrantSendsNothing(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON(""))

	out, errOut, err := runCLI(t, "", "kalkan", "permission", "revoke", "isms", "--user", "ana@example.com", "--yes")
	if err != nil {
		t.Fatal(err)
	}
	if out != "" || errOut != "ana@example.com holds no grant on isms; nothing to revoke\n" {
		t.Errorf("out = %q, stderr = %q", out, errOut)
	}
	noPut(t, api)
}
