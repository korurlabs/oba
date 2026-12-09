package client

import "encoding/json"

// backupVaultsPath is where an organization admin follows an Azure Backup vault.
const backupVaultsPath = kazanPath + "/backup-vaults"

// BackupVaultFollowRequest is the body of POST /kazan/backup-vaults (BackupVaultCreateRequest): the
// CONNECTED Azure connection to read the vault through and the vault's Azure resource id.
type BackupVaultFollowRequest struct {
	ConnectionID string `json:"connectionId"`
	ResourceID   string `json:"resourceId"`
}

// BackupVaultSource is a source a follow added (BackupSourceSummaryResponse).
type BackupVaultSource struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}

// BackupVault is the answer of a follow (BackupVaultDetailResponse): the vault, the sources this
// request added, one per storage account not followed yet, and the resource ids of the storage
// accounts that got no source because the asset inventory holds no ACTIVE asset with that id. Raw
// keeps the vault as the API sent it.
type BackupVault struct {
	ID                      string              `json:"id"`
	Name                    string              `json:"name"`
	ResourceID              string              `json:"resourceId"`
	Sources                 []BackupVaultSource `json:"sources"`
	ResourcesNotInInventory []string            `json:"resourcesNotInInventory"`
	Raw                     json.RawMessage     `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps the whole object in Raw.
func (v *BackupVault) UnmarshalJSON(data []byte) error {
	type plain BackupVault
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	typed.Raw = append(json.RawMessage(nil), data...)
	*v = BackupVault(typed)
	return nil
}

// FollowBackupVault follows the vault of req and returns it with the sources this request added.
// A vault already followed is checked again and answers with the sources added now, possibly none.
// The API refuses a connection it does not find in the organization (404 AZR_NOT_001), one that
// is not CONNECTED (409 AZR_STA_001) or did not list the vault's subscription at its last check
// (409 AZR_STA_006), a vault the connection cannot see (404 AZR_NOT_004), a malformed resource id
// (422 AZR_VAL_002) and one that is not a backup vault (422 AZR_VAL_004).
func (c *Client) FollowBackupVault(req BackupVaultFollowRequest) (BackupVault, error) {
	body, err := c.Post(backupVaultsPath, req)
	if err != nil {
		return BackupVault{}, err
	}
	return parseData[BackupVault](body, "the followed backup vault")
}
