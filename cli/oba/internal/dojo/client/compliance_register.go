package client

import (
	"encoding/json"
	"net/url"
)

// The asset inventory, the risk register and the evidence of the organization. None of them has a
// read of one item or a by-key read: one item is the list with the exact key filter.
const (
	complianceAssetsPath   = compliancePath + "/assets"
	complianceRisksPath    = compliancePath + "/risks"
	complianceEvidencePath = compliancePath + "/evidence"
)

func complianceAssetPath(id string) string {
	return complianceAssetsPath + "/" + url.PathEscape(id)
}

func complianceRiskPath(id string) string {
	return complianceRisksPath + "/" + url.PathEscape(id)
}

func complianceEvidenceItemPath(id string) string {
	return complianceEvidencePath + "/" + url.PathEscape(id)
}

// The API's codes for an asset, risk or evidence item that is missing or of another organization.
const (
	CodeComplianceRiskNotFound     = "KAZ_NOT_026"
	CodeComplianceAssetNotFound    = "KAZ_NOT_027"
	CodeComplianceEvidenceNotFound = "KAZ_NOT_028"
)

// ComplianceListQuery is the query of the asset, risk and evidence lists: the filters of the list
// as API parameter names with their values, and the sort (QuerySortRequest). An empty value is not
// sent.
type ComplianceListQuery struct {
	Filters       map[string]string
	SortBy        string
	SortDirection string
}

func (q ComplianceListQuery) values() url.Values {
	query := url.Values{}
	for name, value := range q.Filters {
		if value != "" {
			query.Set(name, value)
		}
	}
	if q.SortBy != "" {
		query.Set("sortBy", q.SortBy)
	}
	if q.SortDirection != "" {
		query.Set("sortDirection", q.SortDirection)
	}
	return query
}

// ComplianceAssetRisk is a risk on an asset, as the asset shows it.
type ComplianceAssetRisk struct {
	ID    string `json:"id"`
	Key   string `json:"key"`
	Title string `json:"title"`
	Level string `json:"level"`
}

// ComplianceAsset is one asset of the inventory (ComplianceAssetResponse). Key, such as KAST-03, is
// handed out by the API. Criticality is derived by the API as the median of confidentiality,
// integrity and availability. Raw keeps the asset as the API sent it.
type ComplianceAsset struct {
	ID               string                  `json:"id"`
	Key              string                  `json:"key"`
	Number           int                     `json:"number"`
	Name             string                  `json:"name"`
	Category         string                  `json:"category"`
	OwnerRole        string                  `json:"ownerRole"`
	Location         *string                 `json:"location"`
	Confidentiality  string                  `json:"confidentiality"`
	Integrity        string                  `json:"integrity"`
	Availability     string                  `json:"availability"`
	Criticality      string                  `json:"criticality"`
	Description      *string                 `json:"description"`
	Status           string                  `json:"status"`
	RetirementReason *string                 `json:"retirementReason"`
	Risks            []ComplianceAssetRisk   `json:"risks"`
	Controls         []ComplianceRiskControl `json:"controls"`
	UpdatedAt        string                  `json:"updatedAt"`
	Raw              json.RawMessage         `json:"-"`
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

// ComplianceAssetRequest is the body of POST /assets and PUT /assets/{id}; the PUT replaces every
// field, so a nil Location, Description or RetirementReason clears it.
type ComplianceAssetRequest struct {
	Name             string  `json:"name"`
	Category         string  `json:"category"`
	OwnerRole        string  `json:"ownerRole"`
	Location         *string `json:"location"`
	Confidentiality  string  `json:"confidentiality"`
	Integrity        string  `json:"integrity"`
	Availability     string  `json:"availability"`
	Description      *string `json:"description"`
	Status           string  `json:"status"`
	RetirementReason *string `json:"retirementReason"`
}

// ComplianceRiskAsset is an asset of a risk, as the risk shows it.
type ComplianceRiskAsset struct {
	ID          string `json:"id"`
	Key         string `json:"key"`
	Name        string `json:"name"`
	Criticality string `json:"criticality"`
}

// ComplianceRiskRequirement is a requirement linked to a risk.
type ComplianceRiskRequirement struct {
	ID    string `json:"id"`
	Key   string `json:"key"`
	Code  string `json:"code"`
	Title string `json:"title"`
}

// ComplianceRiskControl is a control derived for a risk through the requirement mapping.
type ComplianceRiskControl struct {
	ID      string `json:"id"`
	Key     string `json:"key"`
	Name    string `json:"name"`
	Outcome string `json:"outcome"`
}

// ComplianceRiskVulnerability is a vulnerability linked to a risk.
type ComplianceRiskVulnerability struct {
	ID       string `json:"id"`
	Key      string `json:"key"`
	Title    string `json:"title"`
	Severity string `json:"severity"`
	Status   string `json:"status"`
}

// ComplianceRisk is one risk of the register (ComplianceRiskResponse). Score is likelihood ×
// impact and Level its band, both derived by the API; Controls are derived through the mapping of
// the risk's requirements. Raw keeps the risk as the API sent it.
type ComplianceRisk struct {
	ID                      string                        `json:"id"`
	Key                     string                        `json:"key"`
	Number                  int                           `json:"number"`
	Title                   string                        `json:"title"`
	Category                *string                       `json:"category"`
	Description             *string                       `json:"description"`
	OwnerRole               string                        `json:"ownerRole"`
	Likelihood              int                           `json:"likelihood"`
	Impact                  int                           `json:"impact"`
	Score                   int                           `json:"score"`
	Level                   string                        `json:"level"`
	Treatment               string                        `json:"treatment"`
	TreatmentPlan           *string                       `json:"treatmentPlan"`
	ResidualLevel           *string                       `json:"residualLevel"`
	Status                  string                        `json:"status"`
	Approval                string                        `json:"approval"`
	ApprovedOn              *string                       `json:"approvedOn"`
	ApprovedBy              *string                       `json:"approvedBy"`
	AcceptanceJustification *string                       `json:"acceptanceJustification"`
	Assets                  []ComplianceRiskAsset         `json:"assets"`
	Requirements            []ComplianceRiskRequirement   `json:"requirements"`
	Controls                []ComplianceRiskControl       `json:"controls"`
	Vulnerabilities         []ComplianceRiskVulnerability `json:"vulnerabilities"`
	UpdatedAt               string                        `json:"updatedAt"`
	Raw                     json.RawMessage               `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps the whole object in Raw.
func (r *ComplianceRisk) UnmarshalJSON(data []byte) error {
	type plain ComplianceRisk
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	typed.Raw = append(json.RawMessage(nil), data...)
	*r = ComplianceRisk(typed)
	return nil
}

// ComplianceRiskRequest is the body of POST /risks and PUT /risks/{id}; the PUT replaces every
// field. AssetIDs needs at least one asset: every risk is a scenario on an asset.
type ComplianceRiskRequest struct {
	Title                   string   `json:"title"`
	Category                *string  `json:"category"`
	Description             *string  `json:"description"`
	OwnerRole               string   `json:"ownerRole"`
	Likelihood              int      `json:"likelihood"`
	Impact                  int      `json:"impact"`
	Treatment               string   `json:"treatment"`
	TreatmentPlan           *string  `json:"treatmentPlan"`
	ResidualLevel           *string  `json:"residualLevel"`
	Status                  string   `json:"status"`
	Approval                string   `json:"approval"`
	ApprovedOn              *string  `json:"approvedOn"`
	ApprovedBy              *string  `json:"approvedBy"`
	AcceptanceJustification *string  `json:"acceptanceJustification"`
	AssetIDs                []string `json:"assetIds"`
}

// ComplianceRiskAssetsRequest is the body of PUT /risks/{id}/assets: the risk's assets become
// exactly AssetIDs, at least one.
type ComplianceRiskAssetsRequest struct {
	AssetIDs []string `json:"assetIds"`
}

// ComplianceRiskVulnerabilitiesRequest is the body of PUT /risks/{id}/vulnerabilities.
type ComplianceRiskVulnerabilitiesRequest struct {
	VulnerabilityIDs []string `json:"vulnerabilityIds"`
}

// ComplianceRiskRequirementsRequest is the body of PUT /risks/{id}/requirements: the risk's links
// to requirements of FrameworkKey become exactly RequirementIDs.
type ComplianceRiskRequirementsRequest struct {
	FrameworkKey   string   `json:"frameworkKey"`
	RequirementIDs []string `json:"requirementIds"`
}

// ComplianceEvidenceControl is a control an evidence item is linked to.
type ComplianceEvidenceControl struct {
	ID      string `json:"id"`
	Key     string `json:"key"`
	Name    string `json:"name"`
	Outcome string `json:"outcome"`
}

// ComplianceEvidence is one evidence item (ComplianceEvidenceResponse). Exactly one of
// PullRequestID, TicketID and BackupRunID is set, the one its Type names, with the display fields
// of that source; the fields of the other sources are nil. A FILE item has attachments instead.
// BackupRunCompletedAt is an RFC 3339 instant. Raw keeps the item as the API sent it.
type ComplianceEvidence struct {
	ID                    string                      `json:"id"`
	Key                   string                      `json:"key"`
	Number                int                         `json:"number"`
	Title                 string                      `json:"title"`
	Description           *string                     `json:"description"`
	Type                  string                      `json:"type"`
	PullRequestID         *string                     `json:"pullRequestId"`
	PullRequestTitle      *string                     `json:"pullRequestTitle"`
	PullRequestNumber     *int                        `json:"pullRequestNumber"`
	PullRequestRepository *string                     `json:"pullRequestRepository"`
	TicketID              *string                     `json:"ticketId"`
	TicketKey             *string                     `json:"ticketKey"`
	TicketTitle           *string                     `json:"ticketTitle"`
	BackupRunID           *string                     `json:"backupRunId"`
	BackupRunName         *string                     `json:"backupRunName"`
	BackupRunCompletedAt  *string                     `json:"backupRunCompletedAt"`
	CollectedAt           *string                     `json:"collectedAt"`
	CollectedByID         *string                     `json:"collectedById"`
	CollectedByFirstName  *string                     `json:"collectedByFirstName"`
	CollectedByLastName   *string                     `json:"collectedByLastName"`
	ValidUntil            *string                     `json:"validUntil"`
	Controls              []ComplianceEvidenceControl `json:"controls"`
	UpdatedAt             string                      `json:"updatedAt"`
	Raw                   json.RawMessage             `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps the whole object in Raw.
func (e *ComplianceEvidence) UnmarshalJSON(data []byte) error {
	type plain ComplianceEvidence
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	typed.Raw = append(json.RawMessage(nil), data...)
	*e = ComplianceEvidence(typed)
	return nil
}

// ComplianceEvidenceRequest is the body of POST /evidence and PUT /evidence/{id}. The PUT replaces
// every field, so the source ids are always sent: only the one Type names is set, and a FILE item
// sends none. CollectedAt and ValidUntil are calendar days, YYYY-MM-DD.
type ComplianceEvidenceRequest struct {
	Title         string  `json:"title"`
	Description   *string `json:"description"`
	Type          string  `json:"type"`
	PullRequestID *string `json:"pullRequestId"`
	TicketID      *string `json:"ticketId"`
	BackupRunID   *string `json:"backupRunId"`
	CollectedAt   string  `json:"collectedAt"`
	ValidUntil    *string `json:"validUntil"`
}

// ComplianceEvidenceControlsRequest is the body of PUT /evidence/{id}/controls.
type ComplianceEvidenceControlsRequest struct {
	ControlIDs []string `json:"controlIds"`
}

// ListComplianceAssets reads the assets that match q, in the API's order. The list is not paged.
func (c *Client) ListComplianceAssets(q ComplianceListQuery) ([]ComplianceAsset, error) {
	body, err := c.Get(withQuery(complianceAssetsPath, q.values()))
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceAsset](body, "the compliance assets")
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

// UpdateComplianceAsset replaces every field of asset id with a ComplianceAssetRequest body and
// returns it.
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

// ListComplianceRisks reads the risks that match q, in the API's order. The list is not paged.
func (c *Client) ListComplianceRisks(q ComplianceListQuery) ([]ComplianceRisk, error) {
	body, err := c.Get(withQuery(complianceRisksPath, q.values()))
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceRisk](body, "the compliance risks")
}

// CreateComplianceRisk sends a ComplianceRiskRequest body and returns the created risk with the key
// the API gave it.
func (c *Client) CreateComplianceRisk(req any) (ComplianceRisk, error) {
	body, err := c.Post(complianceRisksPath, req)
	if err != nil {
		return ComplianceRisk{}, err
	}
	return parseData[ComplianceRisk](body, "the created risk")
}

// UpdateComplianceRisk replaces every field of risk id with a ComplianceRiskRequest body and
// returns it.
func (c *Client) UpdateComplianceRisk(id string, req any) (ComplianceRisk, error) {
	body, err := c.Put(complianceRiskPath(id), req)
	if err != nil {
		return ComplianceRisk{}, err
	}
	return parseData[ComplianceRisk](body, "the updated risk")
}

// DeleteComplianceRisk deletes risk id with its links.
func (c *Client) DeleteComplianceRisk(id string) error {
	_, err := c.Delete(complianceRiskPath(id))
	return err
}

// SetComplianceRiskAssets replaces the assets of risk id and returns the risk.
func (c *Client) SetComplianceRiskAssets(id string, req ComplianceRiskAssetsRequest) (ComplianceRisk, error) {
	body, err := c.Put(complianceRiskPath(id)+"/assets", req)
	if err != nil {
		return ComplianceRisk{}, err
	}
	return parseData[ComplianceRisk](body, "the assets of risk "+id)
}

// SetComplianceRiskRequirements replaces the links of risk id to the requirements of one framework
// and returns the risk.
func (c *Client) SetComplianceRiskRequirements(id string, req ComplianceRiskRequirementsRequest) (ComplianceRisk, error) {
	body, err := c.Put(complianceRiskPath(id)+"/requirements", req)
	if err != nil {
		return ComplianceRisk{}, err
	}
	return parseData[ComplianceRisk](body, "the requirements of risk "+id)
}

// SetComplianceRiskVulnerabilities replaces the vulnerabilities of risk id and returns the risk.
func (c *Client) SetComplianceRiskVulnerabilities(id string, req ComplianceRiskVulnerabilitiesRequest) (ComplianceRisk, error) {
	body, err := c.Put(complianceRiskPath(id)+"/vulnerabilities", req)
	if err != nil {
		return ComplianceRisk{}, err
	}
	return parseData[ComplianceRisk](body, "the vulnerabilities of risk "+id)
}

// ListComplianceEvidence reads the evidence items that match q, in the API's order.
func (c *Client) ListComplianceEvidence(q ComplianceListQuery) ([]ComplianceEvidence, error) {
	body, err := c.Get(withQuery(complianceEvidencePath, q.values()))
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceEvidence](body, "the compliance evidence")
}

// CreateComplianceEvidence sends a ComplianceEvidenceRequest body and returns the created item with
// the key the API gave it.
func (c *Client) CreateComplianceEvidence(req any) (ComplianceEvidence, error) {
	body, err := c.Post(complianceEvidencePath, req)
	if err != nil {
		return ComplianceEvidence{}, err
	}
	return parseData[ComplianceEvidence](body, "the created evidence")
}

// UpdateComplianceEvidence replaces every field of evidence item id with a
// ComplianceEvidenceRequest body and returns it.
func (c *Client) UpdateComplianceEvidence(id string, req any) (ComplianceEvidence, error) {
	body, err := c.Put(complianceEvidenceItemPath(id), req)
	if err != nil {
		return ComplianceEvidence{}, err
	}
	return parseData[ComplianceEvidence](body, "the updated evidence")
}

// DeleteComplianceEvidence deletes evidence item id.
func (c *Client) DeleteComplianceEvidence(id string) error {
	_, err := c.Delete(complianceEvidenceItemPath(id))
	return err
}

// SetComplianceEvidenceControls replaces the controls of evidence item id and returns it.
func (c *Client) SetComplianceEvidenceControls(id string, req ComplianceEvidenceControlsRequest) (ComplianceEvidence, error) {
	body, err := c.Put(complianceEvidenceItemPath(id)+"/controls", req)
	if err != nil {
		return ComplianceEvidence{}, err
	}
	return parseData[ComplianceEvidence](body, "the controls of evidence "+id)
}

// ComplianceControlAssetsRequest is the body of PUT /controls/{id}/assets: the assets the control
// protects become exactly AssetIDs; an empty list unlinks them all.
type ComplianceControlAssetsRequest struct {
	AssetIDs []string `json:"assetIds"`
}

// ComplianceAssetSummary is an asset as a linked control shows it (ComplianceAssetSummaryResponse).
type ComplianceAssetSummary struct {
	ID          string `json:"id"`
	Key         string `json:"key"`
	Name        string `json:"name"`
	Criticality string `json:"criticality"`
}

// SetComplianceControlAssets replaces the assets control id protects and returns them. The
// control's own response carries no assets; an asset lists its controls instead.
func (c *Client) SetComplianceControlAssets(id string, req ComplianceControlAssetsRequest) ([]ComplianceAssetSummary, error) {
	body, err := c.Put(complianceControlPath(id)+"/assets", req)
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceAssetSummary](body, "the assets of control "+id)
}
