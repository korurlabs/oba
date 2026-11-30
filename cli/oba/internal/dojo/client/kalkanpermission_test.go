package client

import (
	"net/http"
	"testing"
)

const kalkanPermissionJSON = `{"id":"g1","userId":"u1","displayName":"Ada","level":"VIEW"}`

func TestListKalkanPermissions(t *testing.T) {
	srv, reqs := kalkanServer(t, http.StatusOK, `{"data":[`+kalkanPermissionJSON+`]}`)
	grants, err := NewWithToken(srv.URL, "org-1", "tok").ListKalkanPermissions("r1")
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"GET", "/kalkan/pages/r1/permissions", "org-1", ""})
	if len(grants) != 1 || grants[0] != (KalkanPermission{ID: "g1", UserID: "u1", DisplayName: "Ada", Level: KalkanLevelView}) {
		t.Errorf("grants = %+v", grants)
	}
}

func TestReplaceKalkanPermissionsSendsTheList(t *testing.T) {
	srv, reqs := kalkanServer(t, http.StatusOK, `{"data":[`+kalkanPermissionJSON+`]}`)
	grants, err := NewWithToken(srv.URL, "org-1", "tok").ReplaceKalkanPermissions("r1",
		[]KalkanPermissionRequest{{UserID: "u1", Level: KalkanLevelView}, {GroupID: "g9", Level: KalkanLevelEdit}})
	if err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"PUT", "/kalkan/pages/r1/permissions", "org-1",
		`[{"userId":"u1","level":"VIEW"},{"groupId":"g9","level":"EDIT"}]`})
	if len(grants) != 1 || grants[0].ID != "g1" {
		t.Errorf("grants = %+v", grants)
	}
}

// Revoking the last grant sends an empty list, which the API reads as "revoke every grant".
func TestReplaceKalkanPermissionsSendsAnEmptyListForNil(t *testing.T) {
	srv, reqs := kalkanServer(t, http.StatusOK, `{"data":[]}`)
	if _, err := NewWithToken(srv.URL, "org-1", "tok").ReplaceKalkanPermissions("r1", nil); err != nil {
		t.Fatal(err)
	}
	onlyRequest(t, *reqs, recorded{"PUT", "/kalkan/pages/r1/permissions", "org-1", `[]`})
}
