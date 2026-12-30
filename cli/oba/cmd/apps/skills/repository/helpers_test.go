package repository

import (
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"os/exec"
	"sync"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/skills/skillstest"
	"github.com/korurlabs/oba-cli/internal/dojo/clitest"
)

// fakeRepositories answers POST /skills/repositories for one organization, signed in as the user of
// 'oba login'.
type fakeRepositories struct {
	mu     sync.Mutex
	bodies []map[string]any
	// answer is the status and body of the connect, given the body sent.
	answer func(body map[string]any) (int, map[string]any)
}

func (f *fakeRepositories) sent() []map[string]any {
	f.mu.Lock()
	defer f.mu.Unlock()
	return append([]map[string]any(nil), f.bodies...)
}

func (f *fakeRepositories) set(change func(f *fakeRepositories)) {
	f.mu.Lock()
	defer f.mu.Unlock()
	change(f)
}

func (f *fakeRepositories) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	if r.Header.Get("Authorization") != "Bearer access-token" || r.Header.Get("X-Organization-ID") != clitest.OrgIDAcme {
		w.WriteHeader(http.StatusUnauthorized)
		return
	}
	if r.Method != http.MethodPost || r.URL.Path != "/skills/repositories" {
		w.WriteHeader(http.StatusNotFound)
		return
	}
	var body map[string]any
	_ = json.NewDecoder(r.Body).Decode(&body)
	f.mu.Lock()
	f.bodies = append(f.bodies, body)
	answer := f.answer
	f.mu.Unlock()
	status, payload := answer(body)
	w.WriteHeader(status)
	_ = json.NewEncoder(w).Encode(payload)
}

// created is Skills' 201 answer: the remote as given is echoed as the repository's remote.
func created(body map[string]any) (int, map[string]any) {
	remote, _ := body["remoteUrl"].(string)
	name, _ := body["name"].(string)
	if name == "" {
		name = "kara"
	}
	return http.StatusCreated, map[string]any{"success": true, "data": map[string]any{
		"repository": map[string]any{"id": "r-1", "name": name, "remoteUrl": remote, "status": "ACTIVE"},
		"release":    map[string]any{"id": "rel-1", "repositoryId": "r-1", "number": 1, "fileCount": 12, "keyId": "k1"},
	}}
}

// refused is a Skills refusal in the CustomResponse envelope.
func refused(status int, code, message string, values map[string]any) (int, map[string]any) {
	errBody := map[string]any{"code": code, "message": message}
	if values != nil {
		errBody["errorValues"] = values
	}
	return status, map[string]any{"success": false, "error": errBody}
}

// setup signs in to a fakeRepositories that answers every connect with created.
func setup(t *testing.T) *fakeRepositories {
	t.Helper()
	clitest.SetupHome(t)
	fake := &fakeRepositories{answer: created}
	server := httptest.NewServer(fake)
	t.Cleanup(server.Close)
	clitest.LoginTo(t, server.URL, clitest.OrgIDAcme)
	return fake
}

// run runs oba skills repository.
func run(t *testing.T, args ...string) (string, error) {
	t.Helper()
	return skillstest.Run(t, []*cobra.Command{NewCmd()}, "", args...)
}

// gitRepo makes a git repository in a temporary directory, with an origin remote when origin is
// not empty, and makes it the working directory of the test.
func gitRepo(t *testing.T, origin string) string {
	t.Helper()
	dir := t.TempDir()
	steps := [][]string{{"init", "-q"}}
	if origin != "" {
		steps = append(steps, []string{"remote", "add", "origin", origin})
	}
	for _, args := range steps {
		if out, err := exec.Command("git", append([]string{"-C", dir}, args...)...).CombinedOutput(); err != nil {
			t.Fatalf("git %v: %v\n%s", args, err, out)
		}
	}
	t.Chdir(dir)
	return dir
}

// plainDir makes the test run in a directory that is no git checkout.
func plainDir(t *testing.T) {
	t.Helper()
	dir := t.TempDir()
	if err := os.MkdirAll(dir, 0o750); err != nil {
		t.Fatal(err)
	}
	t.Chdir(dir)
}
