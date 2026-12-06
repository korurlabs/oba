package compliance

import (
	"net/http"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

func TestControlDeleteAsksAndCancels(t *testing.T) {
	api := newAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	out, _, err := runCLI(t, "n\n", "kazan", "compliance", "control", "delete", "MFA enforced")
	if err != nil || !strings.Contains(out, `Delete control KCTL-01 "MFA enforced" (`+idMFA+")?") || !strings.HasSuffix(out, "Cancelled.\n") {
		t.Errorf("out %q err %v", out, err)
	}
	for _, call := range api.Calls() {
		if strings.HasPrefix(call, "DELETE") {
			t.Errorf("deleted: %v", call)
		}
	}
}

func TestControlDeleteYesSkipsTheQuestion(t *testing.T) {
	api := newAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	api.Respond(controlRoute("DELETE", idMFA, ""), http.StatusOK, `{"data":null}`)
	out, _, err := runCLI(t, "", "kazan", "compliance", "control", "delete", "MFA enforced", "--yes")
	if err != nil || out != `Deleted control KCTL-01 "MFA enforced" (`+idMFA+")\n" {
		t.Errorf("out %q err %v", out, err)
	}
}

func TestControlDeleteJSONDoesNotAsk(t *testing.T) {
	api := newAPI(t)
	clitest.FakeTerminal(t, &stdinIsTerminal, true)
	api.Respond(controlRoute("DELETE", idMFA, ""), http.StatusOK, `{"data":null}`)
	out, err := runJSON(t, "kazan", "compliance", "control", "delete", idMFA)
	if err != nil || strings.TrimSpace(out) != "null" {
		t.Errorf("out %q err %v", out, err)
	}
	api.Request(controlRoute("DELETE", idMFA, ""))
}
