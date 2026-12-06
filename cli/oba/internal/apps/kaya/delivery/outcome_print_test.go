package delivery

import (
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine"
)

// TestSummary_aCloudSessionWithoutAVerifiedReleaseIsToldToStartANewSession checks that a cloud
// session, where the tool guard refuses oba kaya sync, is told to start a new session instead, and
// that a laptop keeps the advice to run oba kaya sync.
func TestSummary_aCloudSessionWithoutAVerifiedReleaseIsToldToStartANewSession(t *testing.T) {
	checkout := &Checkout{Root: "/work/demo"}
	for _, state := range []string{StateNone, StateUnverified} {
		if got := Summary(checkout, Outcome{State: state}, State{}); !strings.Contains(got, "`oba kaya sync`") || strings.Contains(got, "new session") {
			t.Errorf("laptop %s: %q; want the advice to run oba kaya sync", state, got)
		}
	}
	t.Setenv(machine.EnvRemote, "true")
	for _, state := range []string{StateNone, StateUnverified} {
		if got := Summary(checkout, Outcome{State: state}, State{}); !strings.HasSuffix(got, "Start a new session.") || strings.Contains(got, "oba kaya sync") {
			t.Errorf("cloud %s: %q; want the advice to start a new session", state, got)
		}
	}
}
