package sender

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/capture"
	machinetoken "github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine/machinetest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

// cloudSkills is a fake Skills behind the egress proxy of a cloud run. It records the Authorization
// header and the body of every batch, and answers each with status: a 200 acknowledges every seq.
type cloudSkills struct {
	*httptest.Server
	mu      sync.Mutex
	status  int
	headers []string
	bodies  []string
}

func newCloudSkills(t *testing.T, status int) *cloudSkills {
	t.Helper()
	k := &cloudSkills{status: status}
	k.Server = httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		body, err := io.ReadAll(r.Body)
		if err != nil {
			http.Error(w, err.Error(), http.StatusBadRequest)
			return
		}
		k.mu.Lock()
		k.headers = append(k.headers, r.Header.Get("Authorization"))
		k.bodies = append(k.bodies, string(body))
		k.mu.Unlock()
		if k.status != http.StatusOK {
			w.WriteHeader(k.status)
			_, _ = w.Write([]byte(`{"success":false,"data":null,"error":{"code":"KAY_SEC_001","message":"Invalid token"}}`))
			return
		}
		var batch struct {
			Events []struct {
				Seq int64 `json:"seq"`
			} `json:"events"`
		}
		_ = json.Unmarshal(body, &batch)
		var highest int64
		for _, e := range batch.Events {
			highest = max(highest, e.Seq)
		}
		_, _ = fmt.Fprintf(w, `{"success":true,"data":{"acknowledgedSeq":%d}}`, highest)
	}))
	t.Cleanup(k.Close)
	return k
}

func (k *cloudSkills) host(t *testing.T) string {
	t.Helper()
	parsed, err := url.Parse(k.URL)
	if err != nil {
		t.Fatal(err)
	}
	return parsed.Host
}

func (k *cloudSkills) seen() (headers, bodies []string) {
	k.mu.Lock()
	defer k.mu.Unlock()
	return append([]string(nil), k.headers...), append([]string(nil), k.bodies...)
}

// byVariable and byMarker are the two ways a run is a cloud run: CLAUDE_CODE_REMOTE, or the cloud
// marker the setup script of the environment writes, here without a Skills host, so OBA_API_URL
// chooses it.
var (
	byVariable = func(t *testing.T) { t.Setenv(machinetoken.EnvRemote, "true") }
	byMarker   = func(t *testing.T) { machinetest.Cloud(t, "0.7.0\n") }
	cloudModes = map[string]func(t *testing.T){"by the variable": byVariable, "by the marker": byMarker}
)

// cloudConfig is a sender of a run that mode makes a cloud run, against skills, with the real ingest
// client and the credential that machine.Token gives in a cloud run.
func cloudConfig(t *testing.T, mode func(t *testing.T), skills *cloudSkills) Config {
	t.Helper()
	mode(t)
	t.Setenv(config.EnvAPIURL, skills.URL)
	return Config{
		APIURL:   skills.URL,
		Token:    machinetoken.Token,
		Once:     true,
		Version:  flowVersion,
		Resolver: flowResolver(),
		Now:      func() time.Time { return time.Unix(1_800_000_000, 0) },
		Hostname: func() (string, error) { return "flow-host", nil },
	}
}

func readSenderState(t *testing.T, state string) map[string]any {
	t.Helper()
	data, err := os.ReadFile(filepath.Join(state, capture.StateFile)) // #nosec G304 -- the test's state directory
	if err != nil {
		t.Fatal(err)
	}
	var got map[string]any
	if err := json.Unmarshal(data, &got); err != nil {
		t.Fatal(err)
	}
	return got
}

// queueFiles reads every file of a queued session, to show that a run left it as it was. The
// session's lock file holds nothing queued: the hook creates it with its first event, and the
// sender creates it when it reads a queue written by hand.
func queueFiles(t *testing.T, dir string) map[string][]byte {
	t.Helper()
	files := map[string][]byte{}
	entries, err := os.ReadDir(dir)
	if err != nil {
		t.Fatal(err)
	}
	for _, entry := range entries {
		if entry.Name() == ".lock" {
			continue
		}
		data, err := os.ReadFile(filepath.Join(dir, entry.Name())) // #nosec G304 -- a queue file in the test's directory
		if err != nil {
			t.Fatal(err)
		}
		files[entry.Name()] = data
	}
	return files
}

func TestACloudRunSendsTheQueueWithoutAToken(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			state := flowEnv(t)
			queueSession(t, state, flowSession, 2, false)
			skills := newCloudSkills(t, http.StatusOK)
			if err := Run(context.Background(), cloudConfig(t, mode, skills)); err != nil {
				t.Fatal(err)
			}
			headers, _ := skills.seen()
			if len(headers) != 1 || headers[0] != "" {
				t.Fatalf("Skills saw Authorization %q, want one batch without it", headers)
			}
			if got := readSenderState(t, state)["token"]; got != tokenOK {
				t.Fatalf("state token = %v, want %q after an accepted batch; log:\n%s", got, tokenOK, logText(t, state))
			}
		})
	}
}

func TestACloudRunNeverSendsTheTokenOfTheEnvironment(t *testing.T) {
	state := flowEnv(t)
	queueSession(t, state, flowSession, 1, false)
	skills := newCloudSkills(t, http.StatusOK)
	cfg := cloudConfig(t, byVariable, skills)
	t.Setenv(machinetoken.EnvToken, tokenA)
	if err := Run(context.Background(), cfg); err != nil {
		t.Fatal(err)
	}
	headers, bodies := skills.seen()
	if len(headers) != 1 || headers[0] != "" {
		t.Fatalf("Skills saw Authorization %q, want one batch without it", headers)
	}
	if strings.Contains(bodies[0], tokenA) || strings.Contains(logText(t, state), tokenA) {
		t.Fatal("the token of the environment reached Skills or the log")
	}
}

func TestACloudRunKeepsTheQueueAndNamesTheNetworkSecretOnA401(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			state := flowEnv(t)
			dir := queueSession(t, state, flowSession, 2, false)
			before := queueFiles(t, dir)
			skills := newCloudSkills(t, http.StatusUnauthorized)
			cfg := cloudConfig(t, mode, skills)

			if err := Run(context.Background(), cfg); err != nil {
				t.Fatal(err)
			}
			want := "Skills refused the network secret of this environment for " + skills.host(t) + " (KAY_SEC_001)"
			if log := logText(t, state); !strings.Contains(log, want) || strings.Contains(log, tokenEnv) {
				t.Fatalf("log = %q, want %q and no word of %s", log, want, tokenEnv)
			}
			if after := queueFiles(t, dir); !mapsEqual(before, after) {
				t.Fatalf("the queued session changed: before %v, after %v", keys(before), keys(after))
			}
			got := readSenderState(t, state)
			if got["token"] != tokenRefused || got["refusedFingerprint"] != "proxy:"+skills.host(t) {
				t.Fatalf("state = %v, want the refusal of proxy:%s", got, skills.host(t))
			}

			// The refusal holds for this host: the next sender sends nothing and says why.
			if err := Run(context.Background(), cfg); err != nil {
				t.Fatal(err)
			}
			if headers, _ := skills.seen(); len(headers) != 1 {
				t.Fatalf("Skills saw %d batches, want no second one after the refusal", len(headers))
			}
			if log := logText(t, state); !strings.Contains(log, "network secret of this environment for "+skills.host(t)+" before; the queue is kept") {
				t.Fatalf("log = %q, want the earlier refusal named", log)
			}

			// Another Skills host is another secret, so the queue goes out there.
			other := newCloudSkills(t, http.StatusOK)
			if err := Run(context.Background(), cloudConfig(t, mode, other)); err != nil {
				t.Fatal(err)
			}
			if headers, _ := other.seen(); len(headers) != 1 || headers[0] != "" {
				t.Fatalf("the other host saw Authorization %q, want one batch without it", headers)
			}
		})
	}
}

func TestALaptopStillSendsItsMachineToken(t *testing.T) {
	state := flowEnv(t)
	queueSession(t, state, flowSession, 1, false)
	skills := newCloudSkills(t, http.StatusOK)
	cfg := cloudConfig(t, byVariable, skills)
	t.Setenv(machinetoken.EnvRemote, "")
	t.Setenv(machinetoken.EnvToken, tokenA)
	if err := Run(context.Background(), cfg); err != nil {
		t.Fatal(err)
	}
	if headers, _ := skills.seen(); len(headers) != 1 || headers[0] != "Bearer "+tokenA {
		t.Fatalf("Skills saw Authorization %q, want the machine token", headers)
	}
}

func mapsEqual(a, b map[string][]byte) bool {
	if len(a) != len(b) {
		return false
	}
	for name, data := range a {
		if !bytes.Equal(data, b[name]) {
			return false
		}
	}
	return true
}

func keys(files map[string][]byte) []string {
	names := make([]string, 0, len(files))
	for name := range files {
		names = append(names, name)
	}
	return names
}
