package client

// The discovery of the organization's cloud assets: the bulk review of found assets and the sync
// state of each source.
const (
	complianceAssetReviewPath      = complianceAssetsPath + "/review"
	complianceDiscoverySourcesPath = compliancePath + "/discovery/sources"
	complianceDiscoverySyncPath    = compliancePath + "/discovery/sync"
)

// CodeComplianceDiscoveryRunning is the API's refusal of a manual discovery sync while every source
// is running already.
const CodeComplianceDiscoveryRunning = "KAZ_STA_029"

// ComplianceAssetReviewItem is one asset of a discovery review with the version the reviewer read
// (ComplianceAssetReviewEmbeddedUpdateRequest).
type ComplianceAssetReviewItem struct {
	AssetID string `json:"assetId"`
	Version int64  `json:"version"`
}

// ComplianceAssetReviewRequest is the body of PUT /assets/review
// (ComplianceAssetReviewUpdateRequest): the assets, 1 to 200, move to DiscoveryStatus together.
// IN_SCOPE takes OwnerID, the user id of the owner, and the C/I/A levels (a nil one keeps the
// asset's own), LINKED takes PartOfAssetID, IGNORED takes ReviewNote as its reason. A stale version
// of any asset refuses the whole review.
type ComplianceAssetReviewRequest struct {
	Assets          []ComplianceAssetReviewItem `json:"assets"`
	DiscoveryStatus string                      `json:"discoveryStatus"`
	OwnerID         *string                     `json:"ownerId"`
	Confidentiality *string                     `json:"confidentiality"`
	Integrity       *string                     `json:"integrity"`
	Availability    *string                     `json:"availability"`
	PartOfAssetID   *string                     `json:"partOfAssetId"`
	ReviewNote      *string                     `json:"reviewNote"`
}

// ComplianceDiscoverySource is the sync state of one discovery source
// (ComplianceDiscoverySourceResponse). The instants are RFC 3339, nil before the first run.
type ComplianceDiscoverySource struct {
	Source          string  `json:"source"`
	LastRunAt       *string `json:"lastRunAt"`
	LastSucceededAt *string `json:"lastSucceededAt"`
	LastError       *string `json:"lastError"`
	Running         bool    `json:"running"`
	NewCount        int     `json:"newCount"`
	MissingCount    int     `json:"missingCount"`
}

// ReviewComplianceAssets moves the assets of req to its discovery status, all or nothing, and
// returns them as list rows with their new versions.
func (c *Client) ReviewComplianceAssets(req ComplianceAssetReviewRequest) ([]ComplianceAsset, error) {
	body, err := c.Put(complianceAssetReviewPath, req)
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceAsset](body, "the reviewed assets")
}

// ListComplianceDiscoverySources reads the sync state of every source available to the
// organization.
func (c *Client) ListComplianceDiscoverySources() ([]ComplianceDiscoverySource, error) {
	body, err := c.Get(complianceDiscoverySourcesPath)
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceDiscoverySource](body, "the discovery sources")
}

// SyncComplianceDiscovery syncs every available source now and returns their states. The API
// refuses it with 409 CodeComplianceDiscoveryRunning while every source runs, and with a 429 while
// every source ran less than five minutes ago, whose Retry-After header alone gives the wait; call
// it on a client from WithoutRateWait so that the 429 comes back with its RetryAfter at once.
func (c *Client) SyncComplianceDiscovery() ([]ComplianceDiscoverySource, error) {
	body, err := c.Post(complianceDiscoverySyncPath, nil)
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceDiscoverySource](body, "the discovery sync")
}
