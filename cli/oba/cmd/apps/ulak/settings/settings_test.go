package settings

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

const (
	kazanPath    = "/kazan/vulnerability-settings"
	kazanKVEJSON = `{"data":{"vulnerabilityKeyPrefix":"KVE"}}`
)

func TestSettingsGetKazanPrintsTable(t *testing.T) {
	api := newSettingsAPI(t)
	api.Respond("GET "+kazanPath, http.StatusOK, kazanKVEJSON)
	out, _, err := runCLI(t, "", "ulak", "settings", "get", "kazan")
	if err != nil {
		t.Fatal(err)
	}
	if out != "KEY                     VALUE\nvulnerabilityKeyPrefix  KVE\n" {
		t.Errorf("out = %q", out)
	}
	if got := api.Request("GET " + kazanPath).Org; got != clitest.OrgIDAcme {
		t.Errorf("organization header = %q", got)
	}
}

func TestSettingsUpdateKazanSendsMergedBody(t *testing.T) {
	api := newSettingsAPI(t)
	api.Respond("GET "+kazanPath, http.StatusOK, kazanKVEJSON)
	api.Respond("PUT "+kazanPath, http.StatusOK, `{"data":{"vulnerabilityKeyPrefix":"KSE"}}`)
	out, _, err := runCLI(t, `{"vulnerabilityKeyPrefix":"KSE"}`, "ulak", "settings", "update", "kazan")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.HasPrefix(out, "Updated kazan settings of Acme\n") || !strings.Contains(out, "vulnerabilityKeyPrefix  KSE") {
		t.Errorf("out = %q", out)
	}
	put := api.Request("PUT " + kazanPath)
	if put.Body != `{"vulnerabilityKeyPrefix":"KSE"}` || put.Org != clitest.OrgIDAcme {
		t.Errorf("body = %s, organization header = %q", put.Body, put.Org)
	}
}

func TestSettingsUpdateEqualValuesSendNoPut(t *testing.T) {
	api := newSettingsAPI(t)
	api.Respond("GET "+kazanPath, http.StatusOK, kazanKVEJSON)
	out, _, err := runCLI(t, `{ "vulnerabilityKeyPrefix" : "KVE" }`, "ulak", "settings", "update", "kazan")
	if err != nil {
		t.Fatal(err)
	}
	if out != "Nothing to update: kazan settings already have these values.\n" {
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
		{"unknown key", `{"vulnerabilityKeyPrefx":"X"}`, `unknown field "vulnerabilityKeyPrefx". Did you mean "vulnerabilityKeyPrefix"?`, false},
		{"no stdin", ``, "no JSON on stdin; pass one JSON object, as 'oba ulak settings update --help' shows", true},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newSettingsAPI(t)
			clitest.FakeTerminal(t, &stdinIsTerminal, tt.terminal)
			_, _, err := runCLI(t, tt.stdin, "ulak", "settings", "update", "kazan")
			if err == nil || !strings.Contains(err.Error(), tt.want) {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			for _, call := range api.Calls() {
				if strings.Contains(call, kazanPath) {
					t.Errorf("calls = %v", api.Calls())
				}
			}
		})
	}
}

func TestSettingsUnknownAppFailsBeforeAnyCall(t *testing.T) {
	tests := []struct {
		name string
		args []string
		want string
	}{
		{"get kaya", []string{"ulak", "settings", "get", "kaya"}, `unknown app "kaya"; supported apps: kazan`},
		{"update KAZAN", []string{"ulak", "settings", "update", "KAZAN"}, `unknown app "KAZAN"; supported apps: kazan`},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			api := newSettingsAPI(t)
			_, _, err := runCLI(t, `{"vulnerabilityKeyPrefix":"KSE"}`, tt.args...)
			if err == nil || err.Error() != tt.want {
				t.Fatalf("err = %v, want %q", err, tt.want)
			}
			if got := api.Calls(); len(got) != 0 {
				t.Errorf("calls = %v", got)
			}
		})
	}
}

func TestSettingsUpdateForbidden(t *testing.T) {
	api := newSettingsAPI(t)
	api.Respond("GET "+kazanPath, http.StatusOK, kazanKVEJSON)
	api.Respond("PUT "+kazanPath, http.StatusForbidden, `{"error":{"code":"ORG_SEC_003","message":"Insufficient organization role"}}`)
	_, _, err := runCLI(t, `{"vulnerabilityKeyPrefix":"KSE"}`, "ulak", "settings", "update", "kazan")
	if err == nil || !strings.Contains(err.Error(), "ORG_SEC_003") || client.ExitCode(err) == 0 {
		t.Fatalf("err = %v, exit = %d", err, client.ExitCode(err))
	}
}

func TestSettingsUpdateHelpListsLiveFields(t *testing.T) {
	newSettingsAPI(t)
	out, _, err := runCLI(t, "", "ulak", "settings", "update", "--help")
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(out, "Fields of kazan, from ") || !strings.Contains(out, `"vulnerabilityKeyPrefix": string`) {
		t.Errorf("out = %s", out)
	}
}
