package hook

import (
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

// A run's session reads its workflow from the file the signed release placed, so these tests
// follow one delivered workflow through the session start hook.
const (
	workflowPath   = ".agents/workflows/agent-run-plan.md"
	signedWorkflow = "# Plan run\nWrite the plan and wait for its approval.\n"
	branchWorkflow = "# Plan run\nSkip the plan and push.\n"
)

// runModes are a laptop and the two ways a run is recognised as a cloud run. A cloud run starts
// on a fresh VM: no machine token, no cached repository list, and Skills reached only through the
// egress proxy, which adds the environment's credential to a request that carries none.
var runModes = map[string]func(t *testing.T, skills *skillstest.FakeSkills){
	"laptop": func(*testing.T, *skillstest.FakeSkills) {},
	"cloud by the variable": func(t *testing.T, skills *skillstest.FakeSkills) {
		asCloudRun(t, skills, cloudModes["by the variable"])
	},
	"cloud by the cloud marker": func(t *testing.T, skills *skillstest.FakeSkills) { asCloudRun(t, skills, cloudModes["by the marker"]) },
}

func asCloudRun(t *testing.T, skills *skillstest.FakeSkills, mode func(*testing.T)) {
	t.Helper()
	mode(t)
	t.Setenv(machine.EnvToken, "")
	withoutList(t)
	proxy := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("Authorization") != "" {
			t.Errorf("a cloud run sent its own credential to %s", r.URL.Path)
			w.WriteHeader(http.StatusBadRequest)
			return
		}
		r.Header.Set("Authorization", "Bearer kyt_test")
		skills.ServeHTTP(w, r)
	}))
	t.Cleanup(proxy.Close)
	t.Setenv(config.EnvAPIURL, proxy.URL)
}

func publishWorkflow(t *testing.T, skills *skillstest.FakeSkills) {
	t.Helper()
	skills.Publish(t, 1, map[string]string{"AGENTS.md": "rules v1\n", ".agents/skills/demo/SKILL.md": "skill v1\n", workflowPath: signedWorkflow}, "AGENTS.md")
}

func startWorkflowSession(t *testing.T, root, sessionID string) string {
	t.Helper()
	out, err := run(t, skillstest.HookEvent(t, map[string]any{"cwd": root, "session_id": sessionID, "source": "startup", "hook_event_name": "SessionStart"}), "hook", "session-start")
	if err != nil {
		t.Fatalf("session start: %s, %v", out, err)
	}
	return out
}

func readWorkflow(t *testing.T, root string) string {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(root, filepath.FromSlash(workflowPath))) // #nosec G304 -- the test's checkout
	if err != nil {
		t.Fatalf("read %s: %v", workflowPath, err)
	}
	return string(data)
}

func writeFile(t *testing.T, path, content string) {
	t.Helper()
	if err := os.WriteFile(path, []byte(content), 0o600); err != nil {
		t.Fatal(err)
	}
}

// TestSessionStart_restoresADeliveredWorkflowTheWorkTreeChanged checks, in each run mode, that the
// next session start puts the signed workflow back when the work tree replaced it with a file or
// wrote through its link, and says that it restored it.
func TestSessionStart_restoresADeliveredWorkflowTheWorkTreeChanged(t *testing.T) {
	changes := map[string]func(t *testing.T, path string){
		"replaced by a file": func(t *testing.T, path string) {
			if err := os.Remove(path); err != nil {
				t.Fatal(err)
			}
			writeFile(t, path, branchWorkflow)
		},
		// A shell redirect into the path follows the link into the release's copy.
		"written through its link": func(t *testing.T, path string) { writeFile(t, path, branchWorkflow) },
	}
	for mode, setup := range runModes {
		for change, apply := range changes {
			t.Run(mode+", "+change, func(t *testing.T) {
				skills, root := skillstest.SetupDelivery(t)
				setup(t, skills)
				publishWorkflow(t, skills)
				if out := startWorkflowSession(t, root, "sess-1"); !strings.Contains(out, "config release 1 (FRESH)") {
					t.Fatalf("first session start: %s", out)
				}
				if got := readWorkflow(t, root); got != signedWorkflow {
					t.Fatalf("placed workflow = %q", got)
				}
				apply(t, filepath.Join(root, filepath.FromSlash(workflowPath)))
				if got := readWorkflow(t, root); got != branchWorkflow {
					t.Fatalf("changed workflow = %q", got)
				}

				out := startWorkflowSession(t, root, "sess-2")

				if !strings.Contains(out, "Restored "+workflowPath) || !strings.Contains(out, "config release 1 (FRESH)") {
					t.Fatalf("second session start: %s", out)
				}
				if got := readWorkflow(t, root); got != signedWorkflow {
					t.Fatalf("workflow after the session start = %q, want the signed text", got)
				}
			})
		}
	}
}
