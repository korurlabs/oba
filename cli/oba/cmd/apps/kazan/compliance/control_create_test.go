package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// newWriteAPI is newAPI that also serves the request schemas of the compliance records, which
// create and update read to check the given keys and to list the fields in --help.
func newWriteAPI(t *testing.T) *clitest.MockAPI {
	t.Helper()
	api := newAPI(t)
	api.ServeDocs("testdata/api-docs-compliance.json")
	return api
}

func TestControlCreateSendsStdinUnchanged(t *testing.T) {
	api := newWriteAPI(t)
	api.Respond("POST "+controlsURL, http.StatusCreated, `{"data":`+mfaJSON+`}`)
	in := `{"name": "MFA enforced",  "expected": "Every account signs in with MFA", "weight": 10, "category": "IDENTITY"}`
	out, _, err := runCLI(t, in, "kazan", "compliance", "control", "create")
	if err != nil || out != `Created control KCTL-01 "MFA enforced" (`+idMFA+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"name":"MFA enforced","expected":"Every account signs in with MFA","weight":10,"category":"IDENTITY"}`
	if body := api.Request("POST " + controlsURL).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestControlCreateRefusals(t *testing.T) {
	tests := []struct {
		name, stdin, want string
		terminal          bool
	}{
		{"unknown key", `{"name":"x","sortOrder":0}`, `unknown field "sortOrder"`, false},
		{"near key", `{"name":"x","wieght":10}`, `unknown field "wieght". Did you mean "weight"?`, false},
		{"invalid JSON", `{"name": "x",`, "stdin is not valid JSON", false},
		{"not an object", `[1]`, "stdin must hold one JSON object, not an array", false},
		{"empty stdin", ``, "no JSON on stdin; pass one JSON object (see --help for the input forms)", false},
		{"no stdin", ``, "no JSON on stdin; pass one JSON object, as 'oba kazan compliance control create --help' shows", true},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newWriteAPI(t)
			clitest.FakeTerminal(t, &stdinIsTerminal, tt.terminal)
			_, _, err := runCLI(t, tt.stdin, "kazan", "compliance", "control", "create")
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if calls := api.Calls(); len(calls) != 0 {
				t.Errorf("calls = %v", calls)
			}
		})
	}
}

func TestControlCreateFlagsAreGone(t *testing.T) {
	newWriteAPI(t)
	_, _, err := runCLI(t, `{}`, "kazan", "compliance", "control", "create", "--name", "x")
	if err == nil || !strings.Contains(err.Error(), "unknown flag: --name") {
		t.Fatalf("err = %v", err)
	}
}

func TestControlCreateHelpListsLiveFields(t *testing.T) {
	newWriteAPI(t)
	out, _, err := runCLI(t, "", "kazan", "compliance", "control", "create", "--help")
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{`"name": string,  (required)`, `"weight": integer (int32),  (required)`,
		`"outcome": "TODO" | "PASS" | "PARTIAL" | "FAIL" | "NO_LICENSE" | "NOT_APPLICABLE" | null,`} {
		if !strings.Contains(out, want) {
			t.Errorf("help lacks %q:\n%s", want, out)
		}
	}
}

func TestControlCreateServerErrors(t *testing.T) {
	for _, tc := range []struct {
		status int
		body   string
		want   string
		exit   int
	}{
		{http.StatusConflict, `{"error":{"code":"KAZ_STA_020","message":"A control with this name already exists"}}`,
			"KAZ_STA_020: A control with this name already exists", 1},
		{http.StatusForbidden, `{"error":{"code":"ORG_SEC_003","message":"Insufficient organization role"}}`,
			"ORG_SEC_003: Insufficient organization role", 3},
	} {
		api := newWriteAPI(t)
		api.Respond("POST "+controlsURL, tc.status, tc.body)
		_, _, err := runCLI(t, `{"name":"MFA enforced","expected":"x","weight":10}`, "kazan", "compliance", "control", "create")
		if err == nil || err.Error() != tc.want || client.ExitCode(err) != tc.exit {
			t.Errorf("err %v exit %d", err, client.ExitCode(err))
		}
	}
}
