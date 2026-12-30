package delivery

import (
	"context"
	"encoding/json"
	"errors"
	"io/fs"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/dojo/config"
)

// countingSkills answers the repository list with status, listing remotes on a 200, and counts the
// requests it gets.
func countingSkills(t *testing.T, status int, remotes ...string) *atomic.Int32 {
	t.Helper()
	var requests atomic.Int32
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		requests.Add(1)
		if status != http.StatusOK {
			w.WriteHeader(status)
			_ = json.NewEncoder(w).Encode(map[string]any{"success": false, "error": map[string]any{"code": "KAY_SYS_001", "message": "failed"}})
			return
		}
		repositories := []map[string]string{}
		for _, remote := range remotes {
			repositories = append(repositories, map[string]string{"remoteUrl": remote})
		}
		_ = json.NewEncoder(w).Encode(map[string]any{"success": true, "data": map[string]any{"organizationId": testOrg, "repositories": repositories}})
	}))
	t.Cleanup(server.Close)
	t.Setenv(config.EnvAPIURL, server.URL)
	return &requests
}

func listCached(t *testing.T) bool {
	t.Helper()
	path, err := RepositoryListPath()
	if err != nil {
		t.Fatal(err)
	}
	_, err = os.Stat(path)
	if err != nil && !errors.Is(err, fs.ErrNotExist) {
		t.Fatal(err)
	}
	return err == nil
}

func TestFetchAbsentRepositoryList_aCloudRunFetchesAnAbsentListOnce(t *testing.T) {
	for name, mode := range cloudModes {
		t.Run(name, func(t *testing.T) {
			isolateConfig(t)
			mode(t)
			requests := countingSkills(t, http.StatusOK, "github.com/example/app")

			fetched, err := FetchAbsentRepositoryList(context.Background(), OnlineTimeout)
			if err != nil || !fetched {
				t.Fatalf("first fetch = %v, %v; want the list fetched", fetched, err)
			}
			list, err := LoadRepositoryList()
			if err != nil || !list.Has("github.com/example/app") {
				t.Fatalf("cached list = %+v, %v; want Skills' list", list, err)
			}

			// The list is cached now, so no later hook fetches it again.
			for range 3 {
				fetched, err = FetchAbsentRepositoryList(context.Background(), OnlineTimeout)
				if err != nil || fetched {
					t.Fatalf("a later fetch = %v, %v; want nothing fetched", fetched, err)
				}
			}
			if n := requests.Load(); n != 1 {
				t.Fatalf("Skills was asked %d times, want once", n)
			}
		})
	}
}

func TestFetchAbsentRepositoryList_aCachedListIsNeverFetchedEvenWithoutRemotes(t *testing.T) {
	isolateConfig(t)
	t.Setenv(machine.EnvRemote, "true")
	listRemotes(t, testOrg)
	requests := countingSkills(t, http.StatusOK, "github.com/example/app")
	fetched, err := FetchAbsentRepositoryList(context.Background(), OnlineTimeout)
	if err != nil || fetched || requests.Load() != 0 {
		t.Fatalf("fetch = %v, %v after %d requests; want nothing fetched", fetched, err, requests.Load())
	}
}

func TestFetchAbsentRepositoryList_aFailedFetchIsTriedAgainOnlyAfterTheWait(t *testing.T) {
	isolateConfig(t)
	t.Setenv(machine.EnvRemote, "true")
	requests := countingSkills(t, http.StatusServiceUnavailable)

	fetched, err := FetchAbsentRepositoryList(context.Background(), OnlineTimeout)
	if err == nil || fetched || !strings.Contains(err.Error(), "the repository list was not refreshed") {
		t.Fatalf("fetch = %v, %v; want the failure of the fetch", fetched, err)
	}
	if listCached(t) {
		t.Fatal("a list was cached after a failed fetch")
	}

	// The hooks right after it do not wait for Skills again, and say why nothing is recognised.
	fetched, err = FetchAbsentRepositoryList(context.Background(), OnlineTimeout)
	if err == nil || fetched || !strings.Contains(err.Error(), "no repository list is cached yet: fetching it failed") {
		t.Fatalf("fetch right after the failure = %v, %v; want the earlier failure named", fetched, err)
	}
	if n := requests.Load(); n != 1 {
		t.Fatalf("Skills was asked %d times, want once", n)
	}

	// Once the wait is over, the next hook tries again.
	path, err := RepositoryListPath()
	if err != nil {
		t.Fatal(err)
	}
	old := time.Now().Add(-absentListRetry - time.Second)
	if err := os.Chtimes(filepath.Join(filepath.Dir(path), absentListFailedFile), old, old); err != nil {
		t.Fatal(err)
	}
	if _, err := FetchAbsentRepositoryList(context.Background(), OnlineTimeout); err == nil {
		t.Fatal("the fetch after the wait succeeded against a failing Skills")
	}
	if n := requests.Load(); n != 2 {
		t.Fatalf("Skills was asked %d times, want a second time after the wait", n)
	}
}

func TestFetchAbsentRepositoryList_aLaptopNeverFetches(t *testing.T) {
	isolateConfig(t)
	// A token is at hand, so only the laptop itself keeps the list from being fetched.
	t.Setenv(machine.EnvToken, "kyt_ok")
	requests := countingSkills(t, http.StatusOK, "github.com/example/app")
	fetched, err := FetchAbsentRepositoryList(context.Background(), OnlineTimeout)
	if err != nil || fetched {
		t.Fatalf("fetch = %v, %v; want nothing fetched on a laptop", fetched, err)
	}
	if n := requests.Load(); n != 0 || listCached(t) {
		t.Fatalf("a laptop asked Skills %d times or cached a list, want neither", n)
	}
}

func TestFetchAbsentRepositoryList_aLinkAtTheMarkerIsReplacedAndItsTargetKept(t *testing.T) {
	isolateConfig(t)
	t.Setenv(machine.EnvRemote, "true")
	countingSkills(t, http.StatusServiceUnavailable)
	path, err := RepositoryListPath()
	if err != nil {
		t.Fatal(err)
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		t.Fatal(err)
	}
	target := filepath.Join(t.TempDir(), "precious")
	if err := os.WriteFile(target, []byte("keep me\n"), 0o600); err != nil {
		t.Fatal(err)
	}
	// The target is old, so the link does not hold the fetch back.
	old := time.Now().Add(-absentListRetry - time.Second)
	if err := os.Chtimes(target, old, old); err != nil {
		t.Fatal(err)
	}
	marker := filepath.Join(filepath.Dir(path), absentListFailedFile)
	if err := os.Symlink(target, marker); err != nil {
		t.Fatal(err)
	}

	if _, err := FetchAbsentRepositoryList(context.Background(), OnlineTimeout); err == nil || !strings.Contains(err.Error(), "the repository list was not refreshed") {
		t.Fatalf("fetch = %v; want the failure of the fetch", err)
	}
	data, err := os.ReadFile(target)
	if err != nil || string(data) != "keep me\n" {
		t.Fatalf("the link's target holds %q, %v after a failed fetch; want it untouched", data, err)
	}
	info, err := os.Lstat(marker)
	if err != nil || !info.Mode().IsRegular() {
		t.Fatalf("the marker = %v, %v; want a regular file in place of the link", info, err)
	}
	if _, err := FetchAbsentRepositoryList(context.Background(), OnlineTimeout); err == nil || !strings.Contains(err.Error(), "fetching it failed") {
		t.Fatalf("fetch right after the failure = %v; want the new marker to hold it back", err)
	}
}
