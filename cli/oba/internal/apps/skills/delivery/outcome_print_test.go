package delivery

import (
	"errors"
	"slices"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
)

// TestSummary_aCloudSessionWithoutAVerifiedReleaseIsToldToStartANewSession checks that a cloud
// session, where the tool guard refuses oba skills sync, is told to start a new session instead, and
// that a laptop keeps the advice to run oba skills sync.
func TestSummary_aCloudSessionWithoutAVerifiedReleaseIsToldToStartANewSession(t *testing.T) {
	checkout := &Checkout{Root: "/work/demo"}
	for _, state := range []string{StateNone, StateUnverified} {
		if got := Summary(checkout, Outcome{State: state}, State{}); !strings.Contains(got, "`oba skills sync`") || strings.Contains(got, "new session") {
			t.Errorf("laptop %s: %q; want the advice to run oba skills sync", state, got)
		}
	}
	t.Setenv(machine.EnvRemote, "true")
	for _, state := range []string{StateNone, StateUnverified} {
		if got := Summary(checkout, Outcome{State: state}, State{}); !strings.HasSuffix(got, "Start a new session.") || strings.Contains(got, "oba skills sync") {
			t.Errorf("cloud %s: %q; want the advice to start a new session", state, got)
		}
	}
}

func TestDetails_blamesSkillsOnlyWhenKagiIsSignedIn(t *testing.T) {
	const createdAt = "2026-12-23T16:49:52.960Z"
	cases := map[string]struct {
		offline error
		want    string
	}{
		"signed out of Kagi": {
			offline: machine.ErrKagiSignedOut,
			want: "Skills was not asked for a newer config release: you are not signed in to Kagi, so oba cannot read your Skills machine token; " +
				"run `kagi login` to sign in. Until then, this session runs on config release 19 of " + createdAt + ".",
		},
		"Skills not reached": {
			offline: errors.New("connection refused"),
			want: "Skills is unreachable or its newest release was not taken (connection refused); " +
				"this session runs on config release 19 of " + createdAt + ".",
		},
	}
	for name, tc := range cases {
		t.Run(name, func(t *testing.T) {
			got := Details(Outcome{Active: 19, ActiveCreatedAt: createdAt, Offline: tc.offline})
			if !slices.Equal(got, []string{tc.want}) {
				t.Fatalf("Details() = %q, want %q", got, tc.want)
			}
		})
	}
}
