// Package backup reads the backup sources of the organization: the PostgreSQL servers and storage
// accounts Kazan checks for recent backups, each with the compliance asset it follows. A source
// belongs to the organization, not to a board, and is named by its id.
package backup

import (
	"errors"
	"fmt"
	"net/http"
	"net/url"
	"slices"
	"strconv"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// SourceStatuses are the states of a backup source in the API's declaration order.
var SourceStatuses = []string{"PENDING", "HEALTHY", "NEEDS_ATTENTION", "NO_BACKUPS", "FAILING"}

// Systems are the kinds of backed-up resource the API knows.
var Systems = []string{"AZURE_POSTGRESQL_FLEXIBLE", "AZURE_STORAGE_BLOB"}

// maxSearchLength is the longest search the list endpoint accepts.
const maxSearchLength = 255

// The query parameters of the list endpoint.
const (
	paramSearch       = "search"
	paramStatus       = "status"
	paramSystem       = "system"
	paramAssetMissing = "assetMissing"
)

// SourceQuery narrows the source list. An empty field keeps every source; NoAsset keeps only the
// sources that follow no compliance asset yet.
type SourceQuery struct {
	Search  string
	Status  string
	System  string
	NoAsset bool
}

// values parses the filters into the API's parameters and refuses an unknown value or a search
// that is too long, before any call.
func (q SourceQuery) values() (url.Values, error) {
	values := url.Values{}
	if search := strings.TrimSpace(q.Search); search != "" {
		if len(search) > maxSearchLength {
			return nil, fmt.Errorf("--search is longer than %d characters", maxSearchLength)
		}
		values.Set(paramSearch, search)
	}
	if strings.TrimSpace(q.Status) != "" {
		status, err := parseEnum("status", q.Status, SourceStatuses)
		if err != nil {
			return nil, err
		}
		values.Set(paramStatus, status)
	}
	if strings.TrimSpace(q.System) != "" {
		system, err := parseEnum("system", q.System, Systems)
		if err != nil {
			return nil, err
		}
		values.Set(paramSystem, system)
	}
	if q.NoAsset {
		values.Set(paramAssetMissing, strconv.FormatBool(true))
	}
	return values, nil
}

// Check refuses an unknown filter value or a search that is too long, without a call.
func (q SourceQuery) Check() error {
	_, err := q.values()
	return err
}

// parseEnum reads a value with case ignored and "-" or a space read as "_", so that
// "needs-attention" names NEEDS_ATTENTION.
func parseEnum(what, raw string, values []string) (string, error) {
	s := strings.ToUpper(strings.TrimSpace(raw))
	s = strings.NewReplacer("-", "_", " ", "_").Replace(s)
	if slices.Contains(values, s) {
		return s, nil
	}
	return "", fmt.Errorf("invalid %s %q: use one of %s", what, raw, strings.Join(values, ", "))
}

// SourceRow is a backup source with the compliance asset it follows. The source carries only a
// summary of the asset (key, name, criticality), so Asset is the asset read in full, for its
// resource type, status and discovery status. Asset is nil when the source has no asset, and also
// when AssetNotFound reports that the asset the source names could not be found.
type SourceRow struct {
	Source        client.BackupSource
	Asset         *client.ComplianceAsset
	AssetNotFound bool
}

// ListSources reads the sources q selects, by name, each with its asset. The source list is the
// result for --json; the asset reads stay out of it.
func ListSources(c *client.Client, q SourceQuery) ([]SourceRow, error) {
	query, err := q.values()
	if err != nil {
		return nil, err
	}
	sources, err := c.ListBackupSources(query)
	if err != nil {
		return nil, err
	}
	assets := map[string]assetRead{}
	rows := make([]SourceRow, 0, len(sources))
	for _, s := range sources {
		row, err := withAsset(c, s, assets)
		if err != nil {
			return nil, err
		}
		rows = append(rows, row)
	}
	return rows, nil
}

// GetSource reads source id, which must be a record id, with its asset. The detail is the result
// for --json; the asset read stays out of it. An unknown id exits 2 with the API's
// not-found error.
func GetSource(c *client.Client, id string) (SourceRow, error) {
	if err := CheckSourceID(id); err != nil {
		return SourceRow{}, err
	}
	id = strings.TrimSpace(id)
	s, err := c.GetBackupSource(id)
	if err != nil {
		return SourceRow{}, err
	}
	return withAsset(c, s, map[string]assetRead{})
}

// CheckSourceID refuses an argument that is not a record id, before any call: a source has no
// key, and its name is not matched.
func CheckSourceID(id string) error {
	if !userinput.IsID(id) {
		return fmt.Errorf("invalid backup source id %q: pass the id 'oba kazan backup source list' prints", strings.TrimSpace(id))
	}
	return nil
}

// assetRead is the outcome of reading one asset: the asset, or notFound for an asset id the
// organization no longer has.
type assetRead struct {
	asset    *client.ComplianceAsset
	notFound bool
}

// withAsset reads the asset source s follows, once per asset id across a list. An asset the API
// does not find is kept as AssetNotFound so that the row shows it; any other failure stops the
// command.
func withAsset(c *client.Client, s client.BackupSource, seen map[string]assetRead) (SourceRow, error) {
	id := assetID(s)
	if id == "" {
		return SourceRow{Source: s}, nil
	}
	read, ok := seen[id]
	if !ok {
		a, err := c.Unrecorded().GetComplianceAsset(id)
		switch {
		case err == nil:
			read = assetRead{asset: &a}
		case isNotFound(err):
			read = assetRead{notFound: true}
		default:
			return SourceRow{}, fmt.Errorf("failed to read asset %s of backup source %s: %w", id, s.ID, err)
		}
		seen[id] = read
	}
	return SourceRow{Source: s, Asset: read.asset, AssetNotFound: read.notFound}, nil
}

// assetID is the id of the asset s follows, from assetId or else from the asset summary, or "".
func assetID(s client.BackupSource) string {
	if s.AssetID != nil && strings.TrimSpace(*s.AssetID) != "" {
		return strings.TrimSpace(*s.AssetID)
	}
	if s.Asset != nil {
		return strings.TrimSpace(s.Asset.ID)
	}
	return ""
}

func isNotFound(err error) bool {
	var apiErr *client.APIError
	return errors.As(err, &apiErr) && apiErr.Status == http.StatusNotFound
}
