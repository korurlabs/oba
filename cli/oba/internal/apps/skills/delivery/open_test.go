package delivery

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine/machinetest"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

// proxiedSkills stands for Skills behind the egress proxy of a cloud run: the proxy adds the network
// secret, so a request must arrive without an Authorization header of its own. secretValid says
// whether Skills accepts the secret the proxy adds. The returned counter holds the requests that
// carried a header.
func proxiedSkills(t *testing.T, secretValid bool, remotes ...string) (string, *atomic.Int32) {
	t.Helper()
	var signed atomic.Int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Header.Get("Authorization") != "" {
			signed.Add(1)
		}
		if !secretValid {
			w.WriteHeader(http.StatusUnauthorized)
			_ = json.NewEncoder(w).Encode(map[string]any{"success": false, "error": map[string]any{"code": "KAY_SEC_003", "message": "Invalid machine token"}})
			return
		}
		repositories := []map[string]string{}
		for _, remote := range remotes {
			repositories = append(repositories, map[string]string{"remoteUrl": remote})
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "data": map[string]any{"organizationId": testOrg, "repositories": repositories}})
	}))
	t.Cleanup(server.Close)
	return server.URL, &signed
}

// cloudModes are the two ways a run is a cloud run: CLAUDE_CODE_REMOTE, or the cloud marker the
// setup script of the environment writes, here without a Skills host, so OBA_API_URL chooses it.
var cloudModes = map[string]func(t *testing.T){
	"by the variable": func(t *testing.T) { t.Setenv(machine.EnvRemote, "true") },
	"by the marker":   func(t *testing.T) { machinetest.Cloud(t, "0.7.0\n") },
}

// cloudRun makes the test a cloud run by mode, against apiURL, with a laptop token in the
// environment and a kagi on PATH that leaves a file behind when it runs; it returns that file's
// path.
func cloudRun(t *testing.T, mode func(t *testing.T), apiURL string) string {
	t.Helper()
	mode(t)
	t.Setenv(config.EnvAPIURL, apiURL)
	t.Setenv(machine.EnvToken, "kyt_ok")
	dir := t.TempDir()
	if err := os.WriteFile(filepath.Join(dir, "kagi"), []byte("#!/bin/sh\n: > \"$0.ran\"\nprintf %s kyt_ok\n"), 0o700); err != nil { // #nosec G306 -- an executable test double
		t.Fatal(err)
	}
	t.Setenv("PATH", dir)
	return filepath.Join(dir, "kagi.ran")
}

func TestConnectMachine_aCloudRunSendsNoTokenAndNeverRunsKagi(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			isolateConfig(t)
			apiURL, signed := proxiedSkills(t, true, "github.com/example/app")
			kagiRan := cloudRun(t, mode, apiURL)
			m, err := ConnectMachine(context.Background())
			if err != nil || m.API == nil || m.Err != nil {
				t.Fatalf("ConnectMachine = %+v, %v; want a client", m, err)
			}
			list, err := m.RefreshRepositoryList(context.Background())
			if err != nil || !list.Has("github.com/example/app") {
				t.Fatalf("list = %+v, %v; want Skills' list", list, err)
			}
			if n := signed.Load(); n != 0 {
				t.Fatalf("%d requests carried an Authorization header, want none", n)
			}
			if _, err := os.Stat(kagiRan); !errors.Is(err, os.ErrNotExist) {
				t.Fatalf("kagi ran in a cloud run (%v)", err)
			}
		})
	}
}

func TestConnectMachine_aRefusedNetworkSecretKeepsTheCacheAndNamesTheSecret(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			isolateConfig(t)
			listRemotes(t, testOrg, "github.com/example/app")
			apiURL, signed := proxiedSkills(t, false)
			cloudRun(t, mode, apiURL)
			parsed, err := url.Parse(apiURL)
			if err != nil {
				t.Fatal(err)
			}
			m, err := ConnectMachine(context.Background())
			if err != nil {
				t.Fatal(err)
			}
			list, err := m.RefreshRepositoryList(context.Background())
			var apiErr *client.APIError
			if !errors.As(err, &apiErr) || apiErr.Status != http.StatusUnauthorized {
				t.Fatalf("err = %v, want the 401", err)
			}
			for _, want := range []string{client.RefusedNetworkSecret(parsed.Host), client.FixNetworkSecret(parsed.Host)} {
				if !strings.Contains(err.Error(), want) {
					t.Errorf("err = %q, want it to contain %q", err.Error(), want)
				}
			}
			if strings.Contains(err.Error(), machine.EnvToken) || strings.Contains(err.Error(), "Kagi") {
				t.Errorf("err = %q, want no laptop advice in a cloud run", err.Error())
			}
			if !list.Has("github.com/example/app") {
				t.Fatalf("list = %+v, want the cached one", list)
			}
			if n := signed.Load(); n != 0 {
				t.Fatalf("%d requests carried an Authorization header, want none", n)
			}
		})
	}
}

func TestConnectMachine_aLaptopStillSendsTheMachineToken(t *testing.T) {
	isolateConfig(t)
	t.Setenv(machine.EnvRemote, "")
	t.Setenv(config.EnvAPIURL, listServerURL(t, testOrg, "github.com/example/app"))
	t.Setenv(machine.EnvToken, "kyt_ok")
	m, err := ConnectMachine(context.Background())
	if err != nil || m.API == nil {
		t.Fatalf("ConnectMachine = %+v, %v", m, err)
	}
	if list, err := m.RefreshRepositoryList(context.Background()); err != nil || !list.Has("github.com/example/app") {
		t.Fatalf("list = %+v, %v; want the list for the token kyt_ok", list, err)
	}
}

func TestRefreshFailed_namesTheMachineTokenOnALaptopAndTheNetworkSecretInACloudRun(t *testing.T) {
	refused := client.APIError{Status: http.StatusUnauthorized, Code: "KAY_SEC_003", Message: "Invalid machine token"}
	laptop := refused
	if got, want := refreshFailed(&laptop).Error(), "the repository list was not refreshed: Skills refused the machine token; set a valid one in "+
		"SKILLS_RECORDER_TOKEN or your Kagi personal environment: Skills API answered 401 KAY_SEC_003: Invalid machine token"; got != want {
		t.Errorf("laptop: %q\nwant      %q", got, want)
	}
	cloud := refused
	cloud.ProxyHost = "skills.example.com"
	if got, want := refreshFailed(&cloud).Error(), "the repository list was not refreshed: set a valid machine token as the network secret for "+
		"skills.example.com in the settings of this cloud environment: Skills API answered 401 KAY_SEC_003: Invalid machine token; "+
		"Skills refused the network secret of this environment for skills.example.com"; got != want {
		t.Errorf("cloud run: %q\nwant         %q", got, want)
	}
}

// TestSessionStartContext_aColdCheckoutGetsTheLongBoundAndAWarmOneKeepsItsOwn checks that the
// session start of a checkout with no release to start on gives its API calls ColdTimeout, on top
// of the wait for the lock, and that a checkout with a release keeps OnlineTimeout and the bound
// of LockContext, so that its session starts no slower than before.
func TestSessionStartContext_aColdCheckoutGetsTheLongBoundAndAWarmOneKeepsItsOwn(t *testing.T) {
	f := newFixture(t)
	f.d.OnlineTimeout = OnlineTimeout

	ctx, cancel := f.d.SessionStartContext(context.Background())
	deadline, ok := ctx.Deadline()
	cancel()
	if f.d.OnlineTimeout != ColdTimeout || !ok || time.Until(deadline) <= ColdTimeout {
		t.Fatalf("cold: OnlineTimeout = %s, deadline in %s (set %v); want %s and more than %s",
			f.d.OnlineTimeout, time.Until(deadline), ok, ColdTimeout, ColdTimeout)
	}

	f.release(1, baseFiles("rules v1\n"))
	f.sync(Pin)
	f.d.OnlineTimeout = OnlineTimeout
	ctx, cancel = f.d.SessionStartContext(context.Background())
	deadline, ok = ctx.Deadline()
	cancel()
	if f.d.OnlineTimeout != OnlineTimeout || !ok || time.Until(deadline) > lockTimeout {
		t.Fatalf("warm: OnlineTimeout = %s, deadline in %s (set %v); want %s and at most %s",
			f.d.OnlineTimeout, time.Until(deadline), ok, OnlineTimeout, lockTimeout)
	}
}
