package client

import (
	"encoding/json"
	"strconv"
)

// ComplianceAssetPageSize is the most assets one page of the asset list holds; the API refuses more.
const ComplianceAssetPageSize = 50

// ComplianceAssetRisk is a risk on an asset, as the asset shows it.
type ComplianceAssetRisk struct {
	ID    string `json:"id"`
	Key   string `json:"key"`
	Title string `json:"title"`
	Level string `json:"level"`
}

// ComplianceAssetSummary is an asset as another record shows it: an asset of a risk, or the keyed
// asset a linked find is part of.
type ComplianceAssetSummary struct {
	ID          string `json:"id"`
	Key         string `json:"key"`
	Name        string `json:"name"`
	Criticality string `json:"criticality"`
}

// ComplianceAsset is one asset (ComplianceAssetListResponse; the detail of GET by id, POST and PUT
// has the same fields). Key, such as KAST-03, is handed out by the API. A discovered asset that is
// not in scope yet has no key, owner or C/I/A levels, and so no criticality: those read as "", and
// the owner as an empty ComplianceOwner. OwnerPositions are the owner's positions in the
// organization, such as CISO, empty when none is set. Supplier is the Otak supplier that provides
// the asset, or nil when it names none (the API leaves the field out then). Criticality is the median of the three levels, derived by the API. PartOf is the keyed asset a
// LINKED find is part of, or nil. Missing reports a find the last complete sync of its source no
// longer returned; PartCount and MissingPartCount count the LINKED finds that are part of this
// asset and how many of them are missing. Every row carries Version,
// which an update and a discovery review send back. Raw keeps the asset as the API sent it.
type ComplianceAsset struct {
	ID               string                   `json:"id"`
	Key              string                   `json:"key"`
	Number           int                      `json:"number"`
	Name             string                   `json:"name"`
	Category         string                   `json:"category"`
	Owner            ComplianceOwner          `json:"owner"`
	OwnerPositions   []string                 `json:"ownerPositions"`
	Supplier         *ComplianceAssetSupplier `json:"supplier"`
	Location         *string                  `json:"location"`
	Confidentiality  string                   `json:"confidentiality"`
	Integrity        string                   `json:"integrity"`
	Availability     string                   `json:"availability"`
	Criticality      string                   `json:"criticality"`
	Description      *string                  `json:"description"`
	Status           string                   `json:"status"`
	RetirementReason *string                  `json:"retirementReason"`
	Risks            []ComplianceAssetRisk    `json:"risks"`
	Controls         []ComplianceItemControl  `json:"controls"`
	Source           string                   `json:"source"`
	DiscoveryStatus  *string                  `json:"discoveryStatus"`
	ResourceType     *string                  `json:"resourceType"`
	ExternalID       *string                  `json:"externalId"`
	ResourceName     *string                  `json:"resourceName"`
	ResourceGroup    *string                  `json:"resourceGroup"`
	Region           *string                  `json:"region"`
	LastSeenAt       *string                  `json:"lastSeenAt"`
	PartOf           *ComplianceAssetSummary  `json:"partOf"`
	Missing          bool                     `json:"missing"`
	PartCount        int                      `json:"partCount"`
	MissingPartCount int                      `json:"missingPartCount"`
	ReviewNote       *string                  `json:"reviewNote"`
	Version          int64                    `json:"version"`
	UpdatedAt        string                   `json:"updatedAt"`
	Raw              json.RawMessage          `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps the whole object in Raw.
func (a *ComplianceAsset) UnmarshalJSON(data []byte) error {
	type plain ComplianceAsset
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	typed.Raw = append(json.RawMessage(nil), data...)
	*a = ComplianceAsset(typed)
	return nil
}

// ComplianceAssetSupplier is the Otak supplier of an asset, with its name as Otak holds it now.
type ComplianceAssetSupplier struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}

// ComplianceAssetRequest is the body of POST /assets (ComplianceAssetCreateRequest), and the fields
// of ComplianceAssetUpdateRequest; the PUT replaces every field, so a nil Location, Description or
// RetirementReason clears it. OwnerID is the id of the user who owns the asset, a member of the
// organization. SupplierID is the relation id of the Otak supplier that provides the asset; nil
// names none, and on an update clears the stored one.
type ComplianceAssetRequest struct {
	Name             string  `json:"name"`
	Category         string  `json:"category"`
	OwnerID          string  `json:"ownerId"`
	Location         *string `json:"location"`
	Confidentiality  string  `json:"confidentiality"`
	Integrity        string  `json:"integrity"`
	Availability     string  `json:"availability"`
	Description      *string `json:"description"`
	Status           string  `json:"status"`
	RetirementReason *string `json:"retirementReason"`
	SupplierID       *string `json:"supplierId"`
}

// ComplianceAssetUpdateRequest is the body of PUT /assets/{id}: every field and the version the
// change is based on.
type ComplianceAssetUpdateRequest struct {
	ComplianceAssetRequest
	Version int64 `json:"version"`
}

// ComplianceAssetPage is one page of the asset list with the API's totals.
type ComplianceAssetPage struct {
	Assets     []ComplianceAsset
	Pagination Pagination
}

// ListComplianceAssets reads one page of the assets that match q, in the API's order; q.Page and
// q.Amount choose the page, and 0 takes the API's default for either.
func (c *Client) ListComplianceAssets(q ComplianceListQuery) (ComplianceAssetPage, error) {
	query := q.values()
	if q.Page > 0 {
		query.Set("page", strconv.Itoa(q.Page))
	}
	if q.Amount > 0 {
		query.Set("amount", strconv.Itoa(q.Amount))
	}
	body, err := c.Get(withQuery(complianceAssetsPath, query))
	if err != nil {
		return ComplianceAssetPage{}, err
	}
	assets, totals, err := parsePage[ComplianceAsset](body, "the compliance assets")
	if err != nil {
		return ComplianceAssetPage{}, err
	}
	return ComplianceAssetPage{Assets: assets, Pagination: totals}, nil
}

// ListAllComplianceAssets reads every page of the assets that match q, in the API's order, for a
// command that must see the whole inventory, such as an import. q.Page and q.Amount are ignored.
func (c *Client) ListAllComplianceAssets(q ComplianceListQuery) ([]ComplianceAsset, error) {
	return ListPages[ComplianceAsset](c, complianceAssetsPath, q.values())
}

// ListComplianceAssetSupplierCandidates reads every supplier of the organization an asset can
// name, ordered by name with case ignored. The list is unpaged: an organization holds tens of
// suppliers.
func (c *Client) ListComplianceAssetSupplierCandidates() ([]ComplianceAssetSupplier, error) {
	body, err := c.Get(complianceAssetsPath + "/supplier-candidates")
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceAssetSupplier](body, "the asset supplier candidates")
}

// GetComplianceAsset reads asset id. A missing asset, or one of another organization, is a 404
// with CodeComplianceAssetNotFound.
func (c *Client) GetComplianceAsset(id string) (ComplianceAsset, error) {
	body, err := c.Get(complianceAssetPath(id))
	if err != nil {
		return ComplianceAsset{}, err
	}
	return parseData[ComplianceAsset](body, "asset "+id)
}

// CreateComplianceAsset sends a ComplianceAssetRequest body and returns the created asset with the
// key the API gave it.
func (c *Client) CreateComplianceAsset(req any) (ComplianceAsset, error) {
	body, err := c.Post(complianceAssetsPath, req)
	if err != nil {
		return ComplianceAsset{}, err
	}
	return parseData[ComplianceAsset](body, "the created asset")
}

// UpdateComplianceAsset replaces every field of asset id with a ComplianceAssetUpdateRequest body,
// which carries the version it is based on, and returns the asset with its new version.
func (c *Client) UpdateComplianceAsset(id string, req any) (ComplianceAsset, error) {
	body, err := c.Put(complianceAssetPath(id), req)
	if err != nil {
		return ComplianceAsset{}, err
	}
	return parseData[ComplianceAsset](body, "the updated asset")
}

// DeleteComplianceAsset deletes asset id.
func (c *Client) DeleteComplianceAsset(id string) error {
	_, err := c.Delete(complianceAssetPath(id))
	return err
}
