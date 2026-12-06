package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const settingsURL = "/kazan/compliance/settings"

func TestSettingsShowsThePrefix(t *testing.T) {
	api := newAPI(t)
	api.Respond("GET "+settingsURL, http.StatusOK, `{"data":{"controlKeyPrefix":"KCTL"}}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "settings")
	if err != nil || out != "Control key prefix: KCTL\nNew keys:           KCTL-01, KCTL-02, ...\n" {
		t.Errorf("out %q err %v", out, err)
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
	api.Respond("PUT "+settingsURL, http.StatusOK, `{"data":{"controlKeyPrefix":"ISO27"}}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "settings", "set", "--prefix", "ISO27")
	if err != nil || out != "Updated the compliance settings.\nControl key prefix: ISO27\nNew keys:           ISO27-01, ISO27-02, ...\n" {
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
	for _, prefix := range []string{"kctl", "K", "1KCTL", "KCTL-", "ABCDEFGHIJK", "KÇTL"} {
		_, _, err := runCLI(t, "", "kazan", "compliance", "settings", "set", "--prefix", prefix)
		if err == nil || !strings.Contains(err.Error(), "must be 2 to 10 upper-case letters and digits") {
			t.Errorf("%q: err = %v", prefix, err)
		}
	}
	if _, _, err := runCLI(t, "", "kazan", "compliance", "settings", "set"); err == nil ||
		err.Error() != "--prefix is required, such as KCTL" {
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
