// Package skillstest holds what the tests of the oba skills commands share: a fake Skills delivery API
// with a signing key, a scratch delivered checkout and a runner of the command tree.
package skillstest

import (
	"bytes"
	"context"
	"crypto/ed25519"
	"crypto/rand"
	"crypto/sha256"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"os"
	"os/exec"
	"path/filepath"
	"slices"
	"sort"
	"strings"
	"sync"
	"sync/atomic"
	"testing"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

// FakeSkills is the delivery API of one repository, in the CustomResponse envelope.
type FakeSkills struct {
	priv     ed25519.PrivateKey
	Requests atomic.Int64
	// paths holds the path of every request in order, so a test can name what a hook called.
	pathsMu  sync.Mutex
	paths    []string
	Current  map[string]any
	releases map[string]map[string]any
	blobs    map[string][]byte
	// proposals holds the bodies POST /delivery/proposals received; propose answers them.
	Proposals []map[string]any
	Propose   func(body map[string]any) (int, map[string]any)
	// Listed are the remotes GET /skills/delivery/repositories lists for the organization.
	Listed []string
	// Packs are the packs GET /skills/packs lists to the user of 'oba login' (clitest.LoginTo).
	Packs []map[string]any
}

// PathsSince returns the paths requested after the first n requests.
func (k *FakeSkills) PathsSince(n int64) []string {
	k.pathsMu.Lock()
	defer k.pathsMu.Unlock()
	return slices.Clone(k.paths[n:])
}

// ServeHTTP answers the delivery and proposal calls.
func (k *FakeSkills) ServeHTTP(w http.ResponseWriter, r *http.Request) {
	k.Requests.Add(1)
	k.pathsMu.Lock()
	k.paths = append(k.paths, r.URL.Path)
	k.pathsMu.Unlock()
	if r.Method == http.MethodGet && r.URL.Path == "/skills/packs" && r.Header.Get("Authorization") == "Bearer access-token" {
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "data": k.Packs})
		return
	}
	if r.Header.Get("Authorization") != "Bearer kyt_test" {
		w.WriteHeader(http.StatusUnauthorized)
		return
	}
	data := func(value any) {
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "data": value})
	}
	switch {
	case r.Method == http.MethodPost && r.URL.Path == "/skills/delivery/proposals" && k.Propose != nil:
		var body map[string]any
		_ = json.NewDecoder(r.Body).Decode(&body)
		k.Proposals = append(k.Proposals, body)
		status, payload := k.Propose(body)
		w.WriteHeader(status)
		_ = json.NewEncoder(w).Encode(payload)
	case r.URL.Path == "/skills/delivery/repositories":
		repositories := []map[string]string{}
		for _, remote := range k.Listed {
			repositories = append(repositories, map[string]string{"remoteUrl": remote})
		}
		data(map[string]any{"organizationId": Organization, "repositories": repositories})
	case r.URL.Path == "/skills/delivery/current":
		w.Header().Set("ETag", fmt.Sprintf("%q", k.Current["manifestSha256"]))
		data(k.Current)
	case strings.HasPrefix(r.URL.Path, "/skills/delivery/releases/"):
		data(k.releases[strings.TrimPrefix(r.URL.Path, "/skills/delivery/releases/")])
	case strings.HasPrefix(r.URL.Path, "/skills/delivery/blobs/"):
		_, _ = w.Write(k.blobs[strings.TrimPrefix(r.URL.Path, "/skills/delivery/blobs/")])
	default:
		w.WriteHeader(http.StatusNotFound)
	}
}

// HexSum is the hex SHA-256 of data, as manifests name blobs.
func HexSum(data []byte) string {
	sum := sha256.Sum256(data)
	return hex.EncodeToString(sum[:])
}

// Publish makes release number current, with the files AGENTS.md and the demo skill first and
// the paths in alwaysOn marked always-on.
func (k *FakeSkills) Publish(t *testing.T, number int, files map[string]string, alwaysOn ...string) {
	t.Helper()
	type entry struct {
		Path     string `json:"path"`
		SHA256   string `json:"sha256"`
		Mode     string `json:"mode"`
		AlwaysOn bool   `json:"alwaysOn"`
	}
	var entries []entry
	paths := []string{"AGENTS.md", ".agents/skills/demo/SKILL.md"}
	var extra []string
	for path := range files {
		if path != paths[0] && path != paths[1] {
			extra = append(extra, path)
		}
	}
	sort.Strings(extra)
	for _, path := range append(paths, extra...) {
		content := []byte(files[path])
		k.blobs[HexSum(content)] = content
		on := false
		for _, a := range alwaysOn {
			on = on || a == path
		}
		entries = append(entries, entry{Path: path, SHA256: HexSum(content), Mode: "FILE", AlwaysOn: on})
	}
	manifest, err := json.Marshal(map[string]any{
		"organization": Organization, "remoteUrl": Remote, "number": number,
		"createdAt": "2026-10-24T10:00:00.000Z", "files": entries,
	})
	if err != nil {
		t.Fatal(err)
	}
	id := fmt.Sprintf("rel-%d", number)
	k.releases[id] = map[string]any{
		"releaseId": id, "repositoryId": "repo-1", "number": number, "manifest": string(manifest),
		"manifestSha256": HexSum(manifest), "signature": base64.StdEncoding.EncodeToString(ed25519.Sign(k.priv, manifest)), "keyId": "dev",
	}
	k.Current = map[string]any{"repositoryId": "repo-1", "releaseId": id, "number": number, "manifestSha256": HexSum(manifest)}
}

const (
	// Organization is the organization of the fake's machine token and of its releases.
	Organization = "org-1"
	// Remote is the scratch checkout's repository, as the list and the manifests name it.
	Remote = "github.com/example/demo"
)

// SetupDelivery starts a FakeSkills, points the machine calls at it with the machine token kyt_test
// and its signing key trusted, isolates HOME, the XDG directories and git's global config, and
// changes into a scratch checkout delivered by Skills, whose root it returns. The checkout's origin
// is on the cached repository list and on the list the fake answers.
func SetupDelivery(t *testing.T) (*FakeSkills, string) {
	t.Helper()
	pub, priv, err := ed25519.GenerateKey(rand.Reader)
	if err != nil {
		t.Fatal(err)
	}
	skills := &FakeSkills{priv: priv, releases: map[string]map[string]any{}, blobs: map[string][]byte{}, Listed: []string{Remote}}
	server := httptest.NewServer(skills)
	t.Cleanup(server.Close)
	home := t.TempDir()
	for key, value := range map[string]string{
		"HOME": home, "XDG_CACHE_HOME": filepath.Join(home, "cache"), "XDG_STATE_HOME": filepath.Join(home, "state"),
		"XDG_CONFIG_HOME": filepath.Join(home, "config"), config.EnvAPIURL: server.URL, config.EnvToken: "", machine.EnvToken: "kyt_test",
		delivery.EnvDevTrustedKeys: "dev=" + base64.StdEncoding.EncodeToString(pub), "CLAUDE_CONFIG_DIR": filepath.Join(home, "claude"),
		delivery.EnvLaunched: "", delivery.EnvCheckout: "", delivery.EnvRelease: "", delivery.EnvReleaseState: "", delivery.EnvOffline: "", "CLAUDE_PROJECT_DIR": "",
		"GIT_CONFIG_GLOBAL": os.DevNull, "GIT_CONFIG_NOSYSTEM": "1",
	} {
		t.Setenv(key, value)
	}
	root := filepath.Join(t.TempDir(), "demo")
	Git(t, "", "init", "-q", root)
	Git(t, root, "remote", "add", "origin", "git@github.com:example/demo.git")
	ListRepositories(t, Organization, Remote)
	wd, err := os.Getwd()
	if err != nil {
		t.Fatal(err)
	}
	if err := os.Chdir(root); err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { _ = os.Chdir(wd) })
	return skills, root
}

// Git runs git in dir (the working directory when dir is empty) and fails the test on an error.
func Git(t *testing.T, dir string, args ...string) {
	t.Helper()
	if dir != "" {
		args = append([]string{"-C", dir}, args...)
	}
	if out, err := exec.Command("git", args...).CombinedOutput(); err != nil {
		t.Fatalf("git %s: %v\n%s", strings.Join(args, " "), err, out)
	}
}

// NotCutOver makes the checkout at root one that still syncs its agent config from elsewhere, as
// a listed repository does until it is cut over to Skills: it commits .agents/.managed.json, so
// that git status starts clean.
func NotCutOver(t *testing.T, root string) {
	t.Helper()
	if err := os.MkdirAll(filepath.Join(root, ".agents"), 0o750); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(root, ".agents", ".managed.json"), []byte("{}\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	Git(t, root, "add", "--", ".agents/.managed.json")
	Git(t, root, "-c", "user.name=Test", "-c", "user.email=test@example.com", "commit", "-q", "-m", "agent config")
}

// SecondCheckout is a new checkout of Remote beside the one SetupDelivery made, and its root.
func SecondCheckout(t *testing.T) string {
	t.Helper()
	root := filepath.Join(t.TempDir(), "demo")
	Git(t, "", "init", "-q", root)
	Git(t, root, "remote", "add", "origin", "git@github.com:example/demo.git")
	return root
}

// GitStatus is what git status reports in root, untracked and ignored files included: empty
// while nothing was written into the checkout's work tree.
func GitStatus(t *testing.T, root string) string {
	t.Helper()
	out, err := exec.Command("git", "-C", root, "status", "--porcelain", "--untracked-files=all", "--ignored").CombinedOutput()
	if err != nil {
		t.Fatalf("git status: %v\n%s", err, out)
	}
	return string(out)
}

// ListRepositories makes the cached repository list hold exactly remotes, for organization.
func ListRepositories(t *testing.T, organization string, remotes ...string) {
	t.Helper()
	if err := delivery.SaveRepositoryList(delivery.RepositoryList{OrganizationID: organization, Remotes: remotes}); err != nil {
		t.Fatal(err)
	}
}

// Run runs `oba skills <args>` on a fresh command tree of cmds and returns stdout and stderr
// together, as a terminal shows them. With --json among args it behaves as the root command
// does: the human text is dropped and the output is the JSON result only, also when the run
// failed but kept its result.
func Run(t *testing.T, cmds []*cobra.Command, stdin string, args ...string) (string, error) {
	t.Helper()
	group := &cobra.Command{Use: "skills"}
	group.AddCommand(cmds...)
	root := &cobra.Command{Use: "oba", SilenceUsage: true, SilenceErrors: true}
	root.AddCommand(group)
	jsonOn := false
	kept := make([]string, 0, len(args)+1)
	kept = append(kept, "skills")
	for _, arg := range args {
		if arg == "--json" {
			jsonOn = true
			continue
		}
		kept = append(kept, arg)
	}
	var out, human bytes.Buffer
	root.SetIn(strings.NewReader(stdin))
	root.SetArgs(kept)
	if jsonOn {
		jsonout.Start(&out)
		t.Cleanup(jsonout.Stop)
		root.SetOut(&human)
		root.SetErr(&human)
	} else {
		root.SetOut(&out)
		root.SetErr(&out)
	}
	_, err := root.ExecuteC()
	if jsonOn {
		if err == nil || jsonout.KeptOnFailure() {
			if flushErr := jsonout.Flush(); flushErr != nil {
				t.Fatal(flushErr)
			}
		}
		jsonout.Stop()
	}
	return out.String(), err
}

// HookEvent is the JSON of a Claude Code hook event with fields.
func HookEvent(t *testing.T, fields map[string]any) string {
	t.Helper()
	data, err := json.Marshal(fields)
	if err != nil {
		t.Fatal(err)
	}
	return string(data)
}

// Sync does what oba skills sync does in the working directory's checkout and returns the outcome
// as it prints it, with an error when the checkout has no verified release.
func Sync(t *testing.T) (string, error) {
	t.Helper()
	ctx := context.Background()
	checkout, err := delivery.CurrentCheckout()
	if err != nil {
		return "", err
	}
	d, err := delivery.Open(ctx, checkout, true)
	if err != nil {
		return "", err
	}
	lockCtx, cancel := delivery.LockContext(ctx)
	defer cancel()
	out, err := d.Sync(lockCtx, delivery.Pin)
	if err != nil {
		return "", err
	}
	state, err := checkout.LoadState()
	if err != nil {
		return "", err
	}
	var text bytes.Buffer
	delivery.PrintOutcome(&text, "", checkout, out, state)
	if out.State == delivery.StateNone || out.State == delivery.StateUnverified {
		return text.String(), fmt.Errorf("no verified release: %s", out.State)
	}
	return text.String(), nil
}
