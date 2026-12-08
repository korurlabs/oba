package compliance

import (
	"net/http"
	"net/url"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

func TestControlListWithStatus(t *testing.T) {
	api := newAPI(t)
	var query string
	api.Handle("GET "+controlsURL, func(w http.ResponseWriter, r *http.Request) {
		query = r.URL.RawQuery
		clitest.WriteJSON(w, controlsJSON)
	})
	out, _, err := runCLI(t, "", "kazan", "compliance", "control", "list", "--status", "in-progress")
	if err != nil {
		t.Fatal(err)
	}
	if query != "status=IN_PROGRESS" {
		t.Errorf("query = %q", query)
	}
	want := "KEY      ID                                    NAME            CATEGORY  WEIGHT  OUTCOME  STATUS\n" +
		"KCTL-01  " + idMFA + "  MFA enforced    IDENTITY  10      PASS     DONE\n" +
		"KCTL-02  " + idBackup + "  Backups tested  -         5       TODO     NOT_STARTED\n"
	if out != want {
		t.Errorf("out =\n%s\nwant\n%s", out, want)
	}
}

// The filters reach the API as the query request's fields; the key is upper-cased, the search is
// sent as given, since the API ignores case and matches it in part.
func TestControlListSendsSearchAndKey(t *testing.T) {
	api := newAPI(t)
	var query url.Values
	api.Handle("GET "+controlsURL, func(w http.ResponseWriter, r *http.Request) {
		query = r.URL.Query()
		clitest.WriteJSON(w, `{"data":[`+mfaRowJSON+`]}`)
	})
	if _, _, err := runCLI(t, "", "kazan", "compliance", "control", "list", "--search", "Mfa",
		"--key", " kctl-01 ", "--status", "done"); err != nil {
		t.Fatal(err)
	}
	if query.Get("search") != "Mfa" || query.Get("key") != "KCTL-01" || query.Get("status") != "DONE" || len(query) != 3 {
		t.Errorf("query = %v", query)
	}
}

func TestControlListRefusesBadKeyAndSearchBeforeAnyCall(t *testing.T) {
	api := newAPI(t)
	calls := len(api.Calls())
	for _, tc := range []struct {
		args []string
		want string
	}{
		{[]string{"--key", "7"}, `"7" is a number, not a key: pass the whole key, such as KCTL-07`},
		{[]string{"--key", strings.Repeat("K", 33)}, "--key must be at most 32 characters, got 33"},
		{[]string{"--search", strings.Repeat("s", 256)}, "--search must be at most 255 characters, got 256"},
	} {
		args := append([]string{"kazan", "compliance", "control", "list"}, tc.args...)
		if _, _, err := runCLI(t, "", args...); err == nil || err.Error() != tc.want {
			t.Errorf("%v: err = %v", tc.args, err)
		}
	}
	if len(api.Calls()) != calls {
		t.Errorf("calls = %v", api.Calls())
	}
}

func TestControlListEmptyAndBadStatus(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+controlsURL, http.StatusOK, `{"data":[]}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "control", "list")
	if err != nil || out != "No controls found.\n" {
		t.Errorf("out %q err %v", out, err)
	}
	calls := len(api.Calls())
	if _, _, err := runCLI(t, "", "kazan", "compliance", "control", "list", "--status", "open"); err == nil ||
		!strings.Contains(err.Error(), `invalid status "open"`) || len(api.Calls()) != calls {
		t.Errorf("err %v calls %v", err, api.Calls())
	}
}

// A seed script reads the names of the existing controls from the --json list.
func TestControlListJSONIsTheArray(t *testing.T) {
	newAPI(t)
	out, err := runJSON(t, "kazan", "compliance", "control", "list")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(strings.TrimSpace(out), "[") || !strings.Contains(out, `"name": "Backups tested"`) {
		t.Errorf("out = %s", out)
	}
}
