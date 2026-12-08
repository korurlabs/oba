package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const settingsURL = "/kazan/compliance/settings"

const allPrefixesJSON = `{"data":{"controlKeyPrefix":"KCTL","riskKeyPrefix":"KRSK","assetKeyPrefix":"KAST","evidenceKeyPrefix":"KEVD","policyKeyPrefix":"KPOL"}}`

const allPrefixesOut = "Control key prefix:  KCTL (KCTL-01, KCTL-02, ...)\n" +
	"Risk key prefix:     KRSK (KRSK-01, KRSK-02, ...)\n" +
	"Asset key prefix:    KAST (KAST-01, KAST-02, ...)\n" +
	"Evidence key prefix: KEVD (KEVD-01, KEVD-02, ...)\n" +
	"Policy key prefix:   KPOL (KPOL-01, KPOL-02, ...)\n"

func TestSettingsShowsThePrefixes(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+settingsURL, http.StatusOK, allPrefixesJSON)
	for _, args := range [][]string{{"settings"}, {"settings", "get"}} {
		out, _, err := runCLI(t, "", append([]string{"kazan", "compliance"}, args...)...)
		if err != nil || out != allPrefixesOut {
			t.Errorf("%v: out %q err %v", args, out, err)
		}
	}
}

func TestSettingsSetOnlyTheRiskPrefixKeepsTheControlPrefix(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+settingsURL, http.StatusOK, allPrefixesJSON)
	api.Respond("PUT "+settingsURL, http.StatusOK, allPrefixesJSON)
	if _, _, err := runCLI(t, "", "kazan", "compliance", "settings", "set", "--risk-key-prefix", "RISK"); err != nil {
		t.Fatal(err)
	}
	if body := api.Request("PUT " + settingsURL).Body; body != `{"controlKeyPrefix":"KCTL","riskKeyPrefix":"RISK"}` {
		t.Errorf("body = %s", body)
	}
}

func TestSettingsSetOnlyThePolicyPrefixKeepsTheControlPrefix(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+settingsURL, http.StatusOK, allPrefixesJSON)
	api.Respond("PUT "+settingsURL, http.StatusOK, allPrefixesJSON)
	out, _, err := runCLI(t, "", "kazan", "compliance", "settings", "set", "--policy-key-prefix", "POL")
	if err != nil || out != "Updated the compliance settings.\n"+allPrefixesOut {
		t.Fatalf("out %q err %v", out, err)
	}
	if body := api.Request("PUT " + settingsURL).Body; body != `{"controlKeyPrefix":"KCTL","policyKeyPrefix":"POL"}` {
		t.Errorf("body = %s", body)
	}
}

func TestSettingsJSONIsTheAPIData(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+settingsURL, http.StatusOK, `{"data":{"controlKeyPrefix":"KCTL"}}`)
	out, err := runJSON(t, "kazan", "compliance", "settings")
	if err != nil || !strings.Contains(out, `"controlKeyPrefix": "KCTL"`) {
		t.Errorf("out %s err %v", out, err)
	}
}

func TestSettingsSetSendsThePrefix(t *testing.T) {
	api := newAPI(t)
	api.Respond("PUT "+settingsURL, http.StatusOK, `{"data":{"controlKeyPrefix":"ISO27","riskKeyPrefix":"KRSK","assetKeyPrefix":"KAST","evidenceKeyPrefix":"KEVD"}}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "settings", "set", "--prefix", "ISO27")
	if err != nil || !strings.HasPrefix(out, "Updated the compliance settings.\nControl key prefix:  ISO27 (ISO27-01, ISO27-02, ...)\n") {
		t.Errorf("out %q err %v", out, err)
	}
	if body := api.Request("PUT " + settingsURL).Body; body != `{"controlKeyPrefix":"ISO27"}` {
		t.Errorf("body = %s", body)
	}
}

// The prefix is checked as the API checks it, before any call, and never upper-cased.
func TestSettingsSetRefusesABadPrefixBeforeAnyCall(t *testing.T) {
	api := newAPI(t)
	calls := len(api.Calls())
	for _, flag := range []string{"--prefix", "--risk-key-prefix", "--asset-key-prefix", "--evidence-key-prefix", "--policy-key-prefix"} {
		for _, prefix := range []string{"kctl", "K", "1KCTL", "KCTL-", "ABCDEFGHIJK", "KÇTL"} {
			_, _, err := runCLI(t, "", "kazan", "compliance", "settings", "set", flag, prefix)
			if err == nil || !strings.HasPrefix(err.Error(), flag+": ") ||
				!strings.Contains(err.Error(), "must be 2 to 10 upper-case letters and digits") {
				t.Errorf("%s %q: err = %v", flag, prefix, err)
			}
		}
		if _, _, err := runCLI(t, "", "kazan", "compliance", "settings", "set", flag, " "); err == nil ||
			!strings.Contains(err.Error(), flag+" cannot be empty") {
			t.Errorf("%s empty: err = %v", flag, err)
		}
	}
	if _, _, err := runCLI(t, "", "kazan", "compliance", "settings", "set"); err == nil ||
		!strings.HasPrefix(err.Error(), "name at least one of --prefix") {
		t.Errorf("err = %v", err)
	}
	if len(api.Calls()) != calls {
		t.Errorf("calls = %v", api.Calls())
	}
}

func TestSettingsSetForbiddenExitsThree(t *testing.T) {
	api := newAPI(t)
	api.Respond("PUT "+settingsURL, http.StatusForbidden, `{"error":{"code":"ORG_SEC_003","message":"Not an admin"}}`)
	_, _, err := runCLI(t, "", "kazan", "compliance", "settings", "set", "--prefix", "KCTL")
	if client.ExitCode(err) != 3 {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
}
