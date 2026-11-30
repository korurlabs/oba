package permission

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestPermissionList(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON("VIEW"))

	out, _, err := runCLI(t, "", "kalkan", "permission", "list", "/isms/")
	if err != nil {
		t.Fatal(err)
	}
	want := "NAME  LEVEL   USER ID\n" +
		"Ana   VIEW    " + anaID + "\n" +
		"Bo    MANAGE  " + boID + "\n"
	if out != want {
		t.Errorf("out =\n%s\nwant\n%s", out, want)
	}
}

func TestPermissionListJSONIsTheGrants(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusOK, grantsJSON(""))
	buf := captureJSON(t)

	if _, _, err := runCLI(t, "", "kalkan", "permission", "list", "isms"); err != nil {
		t.Fatal(err)
	}
	if got := compactJSON(t, buf); got != `[{"id":"g2","userId":"`+boID+`","displayName":"Bo","level":"MANAGE"}]` {
		t.Errorf("result = %s", got)
	}
}

func TestPermissionListRefusesASubpageBeforeAnyCall(t *testing.T) {
	api := newPermissionAPI(t, false)
	_, _, err := runCLI(t, "", "kalkan", "permission", "list", "isms/politikalar")
	if err == nil || !strings.Contains(err.Error(), "isms/politikalar is not a root page") {
		t.Fatalf("err = %v", err)
	}
	noCalls(t, api)
}

func TestPermissionListHiddenRootExits2(t *testing.T) {
	newPermissionAPI(t, false)
	_, _, err := runCLI(t, "", "kalkan", "permission", "list", "hukuk")
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), "No page at hukuk") {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
}

// Below MANAGE on the root the API answers 403, which exits 3.
func TestPermissionListBelowManageExits3(t *testing.T) {
	api := newPermissionAPI(t, false)
	api.Respond("GET "+permissionsPath, http.StatusForbidden,
		`{"message":"You need the MANAGE level on this page","code":"KLK_SEC_001"}`)
	_, _, err := runCLI(t, "", "kalkan", "permission", "list", "isms")
	if client.ExitCode(err) != 3 {
		t.Fatalf("err = %v, exit %d", err, client.ExitCode(err))
	}
}
