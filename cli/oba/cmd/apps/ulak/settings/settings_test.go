package settings

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	keySequencesPath = "/organizations/" + clitest.OrgIDAcme + "/key-sequences"
	prefixesJSON     = `{"data":[{"kind":"CONTROL","prefix":"KCTL"},{"kind":"POLICY","prefix":"KPOL"},{"kind":"VULNERABILITY","prefix":"KVE"}]}`
	updatedJSON      = `{"data":[{"kind":"CONTROL","prefix":"KCTL"},{"kind":"POLICY","prefix":"POL"},{"kind":"VULNERABILITY","prefix":"KSE"}]}`
)

func TestSettingsGetPrintsTable(t *testing.T) {
	api := newSettingsAPI(t)
	api.Respond("GET "+keySequencesPath, http.StatusOK, prefixesJSON)
	out, _, err := runCLI(t, "", "ulak", "settings", "get")
	if err != nil {
		t.Fatal(err)
	}
	if out != "KIND           PREFIX\nCONTROL        KCTL\nPOLICY         KPOL\nVULNERABILITY  KVE\n" {
		t.Errorf("out = %q", out)
	}
	if got := api.Request("GET " + keySequencesPath).Org; got != clitest.OrgIDAcme {
		t.Errorf("organization header = %q", got)
	}
}

func TestSettingsGetJSONIsTheAPIData(t *testing.T) {
	api := newSettingsAPI(t)
	api.Respond("GET "+keySequencesPath, http.StatusOK, prefixesJSON)
	out, err := runJSON(t, "", "ulak", "settings", "get")
	if err != nil || !strings.HasPrefix(out, "[\n  {\n    \"kind\": \"CONTROL\",\n    \"prefix\": \"KCTL\"\n  },") {
		t.Errorf("json = %s, err = %v", out, err)
	}
}

func TestSettingsUpdateSendsOnlyTheGivenKinds(t *testing.T) {
	api := newSettingsAPI(t)
	api.Respond("GET "+keySequencesPath, http.StatusOK, prefixesJSON)
	api.Respond("PUT "+keySequencesPath, http.StatusOK, updatedJSON)
	out, _, err := runCLI(t, `{"VULNERABILITY":"KSE","POLICY":"POL"}`, "ulak", "settings", "update")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(out, "Updated the key prefixes of Acme\n") || !strings.Contains(out, "VULNERABILITY  KSE") {
		t.Errorf("out = %q", out)
	}
	put := api.Request("PUT " + keySequencesPath)
	if put.Body != `{"prefixes":[{"kind":"POLICY","prefix":"POL"},{"kind":"VULNERABILITY","prefix":"KSE"}]}` || put.Org != clitest.OrgIDAcme {
		t.Errorf("body = %s, organization header = %q", put.Body, put.Org)
	}
}

func TestSettingsUpdateJSONIsThePutData(t *testing.T) {
	api := newSettingsAPI(t)
	api.Respond("GET "+keySequencesPath, http.StatusOK, prefixesJSON)
	api.Respond("PUT "+keySequencesPath, http.StatusOK, updatedJSON)
	out, err := runJSON(t, `{"POLICY":"POL"}`, "ulak", "settings", "update")
	if err != nil || !strings.Contains(out, `"prefix": "KSE"`) {
		t.Errorf("json = %s, err = %v", out, err)
	}
}

func TestSettingsUpdateEqualValuesSendNoPut(t *testing.T) {
	api := newSettingsAPI(t)
	api.Respond("GET "+keySequencesPath, http.StatusOK, prefixesJSON)
	out, _, err := runCLI(t, `{ "VULNERABILITY" : "KVE" }`, "ulak", "settings", "update")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Nothing to update: the key prefixes already have these values.\n" {
		t.Errorf("out = %q", out)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "PUT ") {
			t.Errorf("calls = %v", api.Calls())
		}
	}
}

func TestSettingsUpdateRefusals(t *testing.T) {
	tests := []struct {
		name, stdin, want string
		terminal          bool
	}{
		{"empty object", `{}`, "Nothing to update.", false},
		{"unknown kind", `{"VULNERABILTY":"KSE"}`, `unknown kind "VULNERABILTY". Did you mean "VULNERABILITY"?`, false},
		{"prefix not a string", `{"POLICY":null}`, `the prefix of POLICY must be a JSON string, such as "KPOL"`, false},
		{"no stdin", ``, "no JSON on stdin; pass one JSON object, as 'oba ulak settings update --help' shows", true},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newSettingsAPI(t)
			api.Respond("GET "+keySequencesPath, http.StatusOK, prefixesJSON)
			clitest.FakeTerminal(t, &stdinIsTerminal, tt.terminal)
			_, _, err := runCLI(t, tt.stdin, "ulak", "settings", "update")
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			for _, call := range api.Calls() {
				if strings.HasPrefix(call, "PUT ") {
					t.Errorf("calls = %v", api.Calls())
				}
			}
		})
	}
}

func TestSettingsRefuseAnAppArgument(t *testing.T) {
	for _, args := range [][]string{{"ulak", "settings", "get", "kazan"}, {"ulak", "settings", "update", "kazan"}} {
		api := newSettingsAPI(t)
		if _, _, err := runCLI(t, `{"POLICY":"POL"}`, args...); err == nil {
			t.Errorf("%v: no error", args)
		}
		if got := api.Calls(); len(got) != 0 {
			t.Errorf("%v: calls = %v", args, got)
		}
	}
}

func TestSettingsUpdateForbidden(t *testing.T) {
	api := newSettingsAPI(t)
	api.Respond("GET "+keySequencesPath, http.StatusOK, prefixesJSON)
	api.Respond("PUT "+keySequencesPath, http.StatusForbidden, `{"error":{"code":"ORG_SEC_003","message":"Insufficient organization role"}}`)
	_, _, err := runCLI(t, `{"POLICY":"POL"}`, "ulak", "settings", "update")
	if err == nil || !strings.Contains(err.Error(), "ORG_SEC_003") || client.ExitCode(err) == 0 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
}
