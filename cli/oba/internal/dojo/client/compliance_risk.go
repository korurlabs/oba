package client

import "encoding/json"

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

// ComplianceRiskVulnerability is a vulnerability linked to a risk.
type ComplianceRiskVulnerability struct {
	ID       string `json:"id"`
	Key      string `json:"key"`
	Title    string `json:"title"`
	Severity string `json:"severity"`
	Status   string `json:"status"`
}

// ComplianceRisk is one risk of the register. As a list row (ComplianceRiskListResponse) it has no
// version and no id lists; the detail of GET by id, POST and PUT (ComplianceRiskDetailResponse)
// adds AssetIDs, RequirementIDs and VulnerabilityIDs, the stored link sets an update sends back,
// and Version. Score is likelihood × impact and Level its band, both derived by the API; Controls
// are derived through the requirements. Raw keeps the risk as the API sent it.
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
	Controls                []ComplianceItemControl       `json:"controls"`
	Vulnerabilities         []ComplianceRiskVulnerability `json:"vulnerabilities"`
	AssetIDs                []string                      `json:"assetIds"`
	RequirementIDs          []string                      `json:"requirementIds"`
	VulnerabilityIDs        []string                      `json:"vulnerabilityIds"`
	Version                 int64                         `json:"version"`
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

// ComplianceRiskRequest is the body of POST /risks (ComplianceRiskCreateRequest), and the fields of
// ComplianceRiskUpdateRequest; the PUT replaces every field. AssetIDs needs at least one asset:
// every risk is a scenario on an asset.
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

// ComplianceRiskUpdateRequest is the body of PUT /risks/{id}: every field, the full sets of
// requirement links over every framework and of vulnerabilities, and the version the change is
// based on. The sets replace the stored ones.
type ComplianceRiskUpdateRequest struct {
	ComplianceRiskRequest
	RequirementIDs   []string `json:"requirementIds"`
	VulnerabilityIDs []string `json:"vulnerabilityIds"`
	Version          int64    `json:"version"`
}

// MarshalJSON sends a nil link set as [], since the API refuses a missing or null one rather than
// read it as "unchanged".
func (r ComplianceRiskUpdateRequest) MarshalJSON() ([]byte, error) {
	type plain ComplianceRiskUpdateRequest
	body := plain(r)
	body.AssetIDs = orEmpty(body.AssetIDs)
	body.RequirementIDs = orEmpty(body.RequirementIDs)
	body.VulnerabilityIDs = orEmpty(body.VulnerabilityIDs)
	return json.Marshal(body)
}

// ListComplianceRisks reads the risks that match q, in the API's order. The list is not paged.
func (c *Client) ListComplianceRisks(q ComplianceListQuery) ([]ComplianceRisk, error) {
	body, err := c.Get(withQuery(complianceRisksPath, q.values()))
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceRisk](body, "the compliance risks")
}

// GetComplianceRisk reads risk id with its link ids and version. A missing risk, or one of another
// organization, is a 404 with CodeComplianceRiskNotFound.
func (c *Client) GetComplianceRisk(id string) (ComplianceRisk, error) {
	body, err := c.Get(complianceRiskPath(id))
	if err != nil {
		return ComplianceRisk{}, err
	}
	return parseData[ComplianceRisk](body, "risk "+id)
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

// UpdateComplianceRisk replaces every field and link of risk id with a ComplianceRiskUpdateRequest
// body, which carries the version it is based on, and returns the risk with its new version.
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
