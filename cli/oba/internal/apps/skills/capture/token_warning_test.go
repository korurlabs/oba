package capture

import (
	"fmt"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine/machinetest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

const warnedSession = "44444444-aaaa-4bbb-8ccc-0000000000aa"

// tokenWarningOf runs the token warning of a session start against a sender that left state.json
// with state ("" for none) and started a minute before, and returns what it warned.
func tokenWarningOf(t *testing.T, state string) (warning, stateDir string) {
	t.Helper()
	t.Setenv("XDG_STATE_HOME", t.TempDir())
	stateDir, err := delivery.RecorderStateDir()
	if err != nil {
		t.Fatal(err)
	}
	if err := os.MkdirAll(SessionDir(stateDir, warnedSession), 0o700); err != nil {
		t.Fatal(err)
	}
	if state != "" {
		if err := os.WriteFile(filepath.Join(stateDir, StateFile), []byte(state), 0o600); err != nil {
			t.Fatal(err)
		}
	}
	if err := os.WriteFile(filepath.Join(stateDir, SenderStartedFile), nil, 0o600); err != nil {
		t.Fatal(err)
	}
	var lines []string
	warn := func(format string, args ...any) { lines = append(lines, fmt.Sprintf(format, args...)) }
	if err := tokenWarning(warnedSession, time.Now().Add(time.Minute), warn); err != nil {
		t.Fatal(err)
	}
	return strings.Join(lines, "\n"), stateDir
}

func TestTokenWarning_aLaptopKeepsItsAdvice(t *testing.T) {
	t.Setenv(config.EnvAPIURL, "https://skills.example.com")
	const advice = ": this session is recorded on this machine only and sent once a valid token is set " +
		"(kagi secrets set --personal --path /skills/recorder --from-file /dev/stdin, then enter SKILLS_RECORDER_TOKEN=<token> and Ctrl-D)"
	for state, reason := range map[string]string{
		`{"token": "refused"}`: "Skills refused SKILLS_RECORDER_TOKEN",
		`{"token": "missing"}`: "no SKILLS_RECORDER_TOKEN",
		"":                     "the sender has not reported (see {{STATE}}/recorder.log)",
	} {
		got, stateDir := tokenWarningOf(t, state)
		if want := strings.ReplaceAll(reason, "{{STATE}}", stateDir) + advice; got != want {
			t.Errorf("state %q:\n got %q\nwant %q", state, got, want)
		}
	}
}

func TestTokenWarning_aCloudRunNamesTheNetworkSecretOfTheEnvironment(t *testing.T) {
	const advice = ": this session is recorded on this machine only and sent once Skills accepts the network secret " +
		"(set a valid machine token as the network secret for skills.example.com in the settings of this cloud environment)"
	for name, cloud := range map[string]func(t *testing.T){
		"by the marker":   func(t *testing.T) { machinetest.Cloud(t, "0.7.0\nskills_host=skills.example.com\n") },
		"by the variable": func(t *testing.T) { t.Setenv(machine.EnvRemote, "true") },
	} {
		t.Run(name, func(t *testing.T) {
			t.Setenv(config.EnvAPIURL, "https://skills.example.com")
			cloud(t)
			for state, reason := range map[string]string{
				`{"token": "refused", "refusedFingerprint": "proxy:skills.example.com"}`: "Skills refused the network secret of this environment for skills.example.com",
				`{"token": "missing"}`: "the sender has not reported (see {{STATE}}/recorder.log)",
				"":                     "the sender has not reported (see {{STATE}}/recorder.log)",
			} {
				got, stateDir := tokenWarningOf(t, state)
				if want := strings.ReplaceAll(reason, "{{STATE}}", stateDir) + advice; got != want {
					t.Errorf("state %q:\n got %q\nwant %q", state, got, want)
				}
				if strings.Contains(got, machine.EnvToken) || strings.Contains(got, "kagi") {
					t.Errorf("state %q: %q gives the advice of a laptop", state, got)
				}
			}
			if got, _ := tokenWarningOf(t, `{"token": "ok"}`); got != "" {
				t.Errorf("an accepted secret warned %q", got)
			}
		})
	}
}

func TestTokenWarning_aCloudRunWithoutASkillsHostPointsAtTheLog(t *testing.T) {
	machinetest.Cloud(t, "0.7.0\nskills_host=https://skills.example.com\n")
	got, stateDir := tokenWarningOf(t, "")
	want := "the sender has not reported (see " + filepath.Join(stateDir, LogFile) + "): this session is recorded on this machine only " +
		"and sent once the sender reaches Skills"
	if got != want {
		t.Fatalf("\n got %q\nwant %q", got, want)
	}
}
