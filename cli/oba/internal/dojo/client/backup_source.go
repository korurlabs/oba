package client

import (
	"encoding/json"
	"net/url"
)

// backupSourcesPath is the backup source list of the organization of the X-Organization-ID header.
const backupSourcesPath = kazanPath + "/backup-sources"

func backupSourcePath(id string) string {
	return backupSourcesPath + "/" + url.PathEscape(id)
}

// BackupSourceContainer is a blob container of a storage account source, and whether the vault
// copy holds it.
type BackupSourceContainer struct {
	ID          string `json:"id"`
	Name        string `json:"name"`
	InVaultCopy bool   `json:"inVaultCopy"`
}

// BackupSource is one backup source: the fields of BackupSourceListResponse, and the detail of
// GET by id (BackupSourceDetailResponse) on top of them; a field the list does not send stays at
// its zero value. Asset is the compliance asset the source follows, nil while discovery has not
// matched it; AssetMissing is true for a source that has no asset yet. Raw keeps the source as
// the API sent it.
type BackupSource struct {
	ID                      string                  `json:"id"`
	Name                    string                  `json:"name"`
	System                  string                  `json:"system"`
	ResourceName            string                  `json:"resourceName"`
	Status                  string                  `json:"status"`
	StatusReason            string                  `json:"statusReason"`
	LastError               *string                 `json:"lastError"`
	LastBackupAt            *string                 `json:"lastBackupAt"`
	LastSyncedAt            *string                 `json:"lastSyncedAt"`
	RetentionDays           *int                    `json:"retentionDays"`
	SchedulePeriod          *string                 `json:"schedulePeriod"`
	ContainerCount          *int                    `json:"containerCount"`
	VaultName               *string                 `json:"vaultName"`
	AssetID                 *string                 `json:"assetId"`
	Asset                   *ComplianceAssetSummary `json:"asset"`
	AssetMissing            bool                    `json:"assetMissing"`
	ConnectionID            *string                 `json:"connectionId"`
	ConnectionName          *string                 `json:"connectionName"`
	ResourceID              *string                 `json:"resourceId"`
	SubscriptionID          *string                 `json:"subscriptionId"`
	SubscriptionName        *string                 `json:"subscriptionName"`
	ResourceGroup           *string                 `json:"resourceGroup"`
	GeoRedundant            *bool                   `json:"geoRedundant"`
	EarliestRestoreAt       *string                 `json:"earliestRestoreAt"`
	VaultResourceGroup      *string                 `json:"vaultResourceGroup"`
	BackupInstanceID        *string                 `json:"backupInstanceId"`
	VaultCopyEnabled        *bool                   `json:"vaultCopyEnabled"`
	AutoProtectContainers   *bool                   `json:"autoProtectContainers"`
	PointInTimeRestoreDays  *int                    `json:"pointInTimeRestoreDays"`
	VersioningEnabled       *bool                   `json:"versioningEnabled"`
	BlobSoftDeleteDays      *int                    `json:"blobSoftDeleteDays"`
	ContainerSoftDeleteDays *int                    `json:"containerSoftDeleteDays"`
	ScheduleTime            *string                 `json:"scheduleTime"`
	Containers              []BackupSourceContainer `json:"containers"`
	CreatedByID             *string                 `json:"createdById"`
	CreatedAt               *string                 `json:"createdAt"`
	UpdatedAt               *string                 `json:"updatedAt"`
	VaultLastError          *string                 `json:"vaultLastError"`
	Raw                     json.RawMessage         `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps the whole object in Raw.
func (s *BackupSource) UnmarshalJSON(data []byte) error {
	type plain BackupSource
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	typed.Raw = append(json.RawMessage(nil), data...)
	*s = BackupSource(typed)
	return nil
}

// ListBackupSources reads the backup sources query selects (search, status, system, connectionId,
// assetId, assetMissing, sortBy, sortDirection), by name unless sorted otherwise. The API sends the
// whole list in one answer, without pages.
func (c *Client) ListBackupSources(query url.Values) ([]BackupSource, error) {
	body, err := c.Get(withQuery(backupSourcesPath, query))
	if err != nil {
		return nil, err
	}
	return parseData[[]BackupSource](body, "the backup sources")
}

// GetBackupSource reads backup source id with its protection settings and containers. A missing
// source, or one of another organization, is a 404 with the API's code KAZ_NOT_023.
func (c *Client) GetBackupSource(id string) (BackupSource, error) {
	body, err := c.Get(backupSourcePath(id))
	if err != nil {
		return BackupSource{}, err
	}
	return parseData[BackupSource](body, "backup source "+id)
}
