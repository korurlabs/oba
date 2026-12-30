package delivery

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"net/http"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"time"

	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
)

// RepositoryList is the list of repositories Skills delivers to in the machine token's organization,
// as this machine last fetched it. A checkout is Skills' only when one of its remotes is on it, so
// no file in a repository has to name Skills.
type RepositoryList struct {
	OrganizationID string `json:"organizationId,omitempty"`
	// FetchedAt is when Skills last answered, in RFC 3339; empty before the first fetch.
	FetchedAt string `json:"fetchedAt,omitempty"`
	// Remotes are normalised as the server stores them (host/owner/name in lower case), sorted.
	Remotes []string `json:"remotes"`
}

// RepositorySource is the call of the Skills API that lists the organization's repositories.
type RepositorySource interface {
	DeliveryRepositories(ctx context.Context) (client.DeliveryRepositories, error)
}

// Has reports whether remote, normalised, is on the list.
func (l RepositoryList) Has(remote string) bool {
	if remote == "" {
		return false
	}
	_, found := slices.BinarySearch(l.Remotes, remote)
	return found
}

// RepositoryListPath is <user config dir>/oba/skills/repositories.json, outside every checkout.
func RepositoryListPath() (string, error) {
	base, err := os.UserConfigDir()
	if err != nil {
		return "", fmt.Errorf("find the user config directory: %w", err)
	}
	return filepath.Join(base, "oba", "skills", "repositories.json"), nil
}

// LoadRepositoryList reads the cached list; a missing file is an empty list, under which every
// checkout is NotSkills.
func LoadRepositoryList() (RepositoryList, error) {
	var list RepositoryList
	path, err := RepositoryListPath()
	if err != nil {
		return list, err
	}
	data, err := os.ReadFile(path) // #nosec G304 -- fixed path below the user config directory
	if errors.Is(err, fs.ErrNotExist) {
		return list, nil
	}
	if err != nil {
		return list, fmt.Errorf("read %s: %w", path, err)
	}
	if err := json.Unmarshal(data, &list); err != nil {
		return RepositoryList{}, fmt.Errorf("%s is damaged; oba skills sync fetches it again: %w", path, err)
	}
	list.Remotes = cleanRemotes(list.Remotes)
	return list, nil
}

// SaveRepositoryList writes the list by rename, its remotes sorted and without repeats.
func SaveRepositoryList(list RepositoryList) error {
	path, err := RepositoryListPath()
	if err != nil {
		return err
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return fmt.Errorf("create %s: %w", filepath.Dir(path), err)
	}
	list.Remotes = cleanRemotes(list.Remotes)
	data, err := json.MarshalIndent(list, "", "  ")
	if err != nil {
		return fmt.Errorf("encode the repository list: %w", err)
	}
	return writeFileAtomic(path, append(data, '\n'), 0o600)
}

// RefreshRepositoryList asks Skills for the organization's repositories and adds the new ones to the
// cached list. It never removes a remote: one wrong answer must not take delivery away from every
// checkout. A failure changes nothing; the list it returns is then the cached one.
func RefreshRepositoryList(ctx context.Context, src RepositorySource) (RepositoryList, error) {
	answer, err := src.DeliveryRepositories(ctx)
	if err != nil {
		cached, loadErr := LoadRepositoryList()
		return cached, errors.Join(refreshFailed(err), loadErr)
	}
	if answer.OrganizationID == "" {
		cached, loadErr := LoadRepositoryList()
		return cached, errors.Join(errors.New("the repository list was not refreshed: Skills' answer names no organization"), loadErr)
	}
	cached, loadErr := LoadRepositoryList()
	if loadErr != nil {
		// A damaged file holds nothing that can be merged; Skills' answer replaces it, and the
		// error still says so.
		cached = RepositoryList{}
	}
	if cached.OrganizationID != "" && !strings.EqualFold(cached.OrganizationID, answer.OrganizationID) {
		path, pathErr := RepositoryListPath()
		return cached, errors.Join(fmt.Errorf("the repository list was not refreshed: the machine token belongs to organization %s, "+
			"the cached list at %s to organization %s; remove that file to switch organizations", answer.OrganizationID, path, cached.OrganizationID), pathErr)
	}
	merged := RepositoryList{OrganizationID: answer.OrganizationID, FetchedAt: time.Now().UTC().Format(time.RFC3339), Remotes: cached.Remotes}
	for _, repository := range answer.Repositories {
		merged.Remotes = append(merged.Remotes, repository.RemoteURL)
	}
	if err := SaveRepositoryList(merged); err != nil {
		return cached, errors.Join(err, loadErr)
	}
	merged.Remotes = cleanRemotes(merged.Remotes)
	if loadErr != nil {
		return merged, fmt.Errorf("the cached repository list was replaced by Skills': %w", loadErr)
	}
	return merged, nil
}

// RefreshRepositories finds the machine token and refreshes the cached repository list with it,
// both within timeout. It is the refresh of commands that reach Skills for nothing else.
func RefreshRepositories(ctx context.Context, timeout time.Duration) (RepositoryList, error) {
	ctx, cancel := context.WithTimeout(ctx, timeout)
	defer cancel()
	m, err := ConnectMachine(ctx)
	if err != nil {
		cached, loadErr := LoadRepositoryList()
		return cached, errors.Join(refreshFailed(err), loadErr)
	}
	return m.RefreshRepositoryList(ctx)
}

const (
	// absentListRetry is how long a failed fetch of an absent repository list keeps the next hooks
	// from fetching it again, so that a Skills out of reach does not hold up every hook of a run.
	absentListRetry = 30 * time.Second
	// absentListFailedFile, beside the repository list, holds in its modification time when a
	// fetch of the absent list last failed.
	absentListFailedFile = "repositories.fetch-failed"
)

// FetchAbsentRepositoryList fetches the repository list, within timeout, in a cloud run
// that has none cached. A cloud VM starts without the list, and without it no checkout is
// recognised, so its hooks would neither record nor deliver anything. fetched is true when the
// list was fetched and saved. A cached list, even one with no remotes, is never fetched here, and
// a laptop never fetches here: its list comes from the launcher and oba skills sync. After a failed
// fetch the next ones wait absentListRetry, and until then the error says so.
func FetchAbsentRepositoryList(ctx context.Context, timeout time.Duration) (fetched bool, err error) {
	if !machine.Cloud() {
		return false, nil
	}
	path, err := RepositoryListPath()
	if err != nil {
		return false, err
	}
	if _, err := os.Lstat(path); err == nil {
		return false, nil
	} else if !errors.Is(err, fs.ErrNotExist) {
		return false, fmt.Errorf("inspect %s: %w", path, err)
	}
	failed := filepath.Join(filepath.Dir(path), absentListFailedFile)
	info, err := os.Stat(failed)
	switch {
	case err == nil:
		if age := time.Since(info.ModTime()); age >= 0 && age < absentListRetry {
			return false, fmt.Errorf("no repository list is cached yet: fetching it failed %s ago, and it is fetched again %s after a failure",
				age.Round(time.Second), absentListRetry)
		}
	case !errors.Is(err, fs.ErrNotExist):
		return false, fmt.Errorf("inspect %s: %w", failed, err)
	}
	if _, err := RefreshRepositories(ctx, timeout); err != nil {
		if markErr := markFetchFailed(failed); markErr != nil {
			return false, fmt.Errorf("%w; %w", err, markErr)
		}
		return false, err
	}
	return true, nil
}

// markFetchFailed stamps the time of a failed fetch on path, as the modification time of a new
// file. It writes by rename, as the list itself is written, so that a link planted at path is
// replaced and its target is never truncated.
func markFetchFailed(path string) error {
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return fmt.Errorf("create %s: %w", filepath.Dir(path), err)
	}
	return writeFileAtomic(path, nil, 0o600)
}

// refreshFailed names why Skills' list was not taken; a refused credential is named as such, since
// only a new one fixes it: the machine token on a laptop, the network secret of the environment in
// a cloud run.
func refreshFailed(err error) error {
	var apiErr *client.APIError
	switch {
	case errors.As(err, &apiErr) && apiErr.NetworkSecretRefused():
		return fmt.Errorf("the repository list was not refreshed: %s: %w", client.FixNetworkSecret(apiErr.ProxyHost), err)
	case errors.As(err, &apiErr) && apiErr.Status == http.StatusUnauthorized:
		return fmt.Errorf("the repository list was not refreshed: Skills refused the machine token; set a valid one in %s "+
			"or your Kagi personal environment: %w", machine.EnvToken, err)
	}
	return fmt.Errorf("the repository list was not refreshed: %w", err)
}

// cleanRemotes lower-cases, sorts and deduplicates remotes and drops empty ones.
func cleanRemotes(remotes []string) []string {
	cleaned := make([]string, 0, len(remotes))
	for _, remote := range remotes {
		if remote = strings.ToLower(strings.TrimSpace(remote)); remote != "" {
			cleaned = append(cleaned, remote)
		}
	}
	slices.Sort(cleaned)
	return slices.Compact(cleaned)
}
