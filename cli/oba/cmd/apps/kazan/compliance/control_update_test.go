package compliance

import (
	"net/http"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

func TestControlUpdateSendsMergedBody(t *testing.T) {
	api := newAPI(t)
	api.Respond(controlRoute("PUT", idMFA, ""), http.StatusOK, `{"data":`+mfaJSON+`}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "control", "update", "MFA", "enforced", "--weight", "20",
		"--description", "")
	if err != nil || out != `Updated control KCTL-01 "MFA enforced" (`+idMFA+")\n" {
		t.Fatalf("out %q err %v", out, err)
	}
	want := `{"name":"MFA enforced","expected":"Every account signs in with MFA","weight":20,"sortOrder":1,` +
		`"category":"IDENTITY","outcome":"PASS"}`
	if body := api.Request(controlRoute("PUT", idMFA, "")).Body; body != want {
		t.Errorf("body = %s", body)
	}
}

func TestControlUpdateWithNothing(t *testing.T) {
	api := newAPI(t)
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "update", "MFA enforced")
	if err != terminal.ErrNothingToUpdate || len(api.Calls()) != 0 {
		t.Errorf("err %v calls %v", err, api.Calls())
	}
}

func TestControlUpdateUnlistedIDExitsTwo(t *testing.T) {
	api := newAPI(t)
	const other = "c0000000-0000-4000-8000-000000000099"
	_, _, err := runCLI(t, "", "kazan", "compliance", "control", "update", other, "--weight", "20")
	if client.ExitCode(err) != 2 {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
	for _, call := range api.Calls() {
		if call != "GET "+controlsURL {
			t.Errorf("unexpected call %s", call)
		}
	}
}
