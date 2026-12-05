package client

import (
	"encoding/json"
	"net/url"
	"strconv"
)

const complianceFrameworksPath = compliancePath + "/frameworks"

const complianceRequirementsPath = compliancePath + "/requirements"

func complianceRequirementApplicabilityPath(id string) string {
	return complianceRequirementsPath + "/" + url.PathEscape(id) + "/applicability"
}

func complianceControlRequirementsPath(id string) string {
	return complianceControlPath(id) + "/requirements"
}

// ComplianceReadiness is the readiness of the organization against a framework
// (ComplianceReadinessResponse), derived by the API on every read. ReadinessPercentage is 0 when
// ApplicableCount is 0; the CLI shows "-" for that case.
type ComplianceReadiness struct {
	RequirementCount          int `json:"requirementCount"`
	ApplicableCount           int `json:"applicableCount"`
	NotApplicableCount        int `json:"notApplicableCount"`
	ImplementedCount          int `json:"implementedCount"`
	PartiallyImplementedCount int `json:"partiallyImplementedCount"`
	NotImplementedCount       int `json:"notImplementedCount"`
	ReadinessPercentage       int `json:"readinessPercentage"`
}

// ComplianceFramework is one framework of the catalogue with the organization's readiness
// (ComplianceFrameworkResponse). Description is nil when the framework has none.
type ComplianceFramework struct {
	ID          string              `json:"id"`
	Key         string              `json:"key"`
	Name        string              `json:"name"`
	Version     string              `json:"version"`
	Publisher   string              `json:"publisher"`
	Description *string             `json:"description"`
	Readiness   ComplianceReadiness `json:"readiness"`
}

// ComplianceRequirementControl is a control linked to a requirement, as the SoA row shows it.
type ComplianceRequirementControl struct {
	ID      string `json:"id"`
	Key     string `json:"key"`
	Name    string `json:"name"`
	Outcome string `json:"outcome"`
}

// ComplianceRequirement is one row of the Statement of Applicability (ComplianceRequirementResponse):
// a requirement of a framework with the organization's applicability, the status derived from its
// linked controls, and those controls. Key is the framework key, a slash and the code, such as
// ISO27001:2022/A.8.13. Theme is ORGANIZATIONAL, PEOPLE, PHYSICAL or TECHNOLOGICAL, nil for a
// framework without themes. Status is one of the ISO SoA values IMPLEMENTED, PARTIALLY_IMPLEMENTED,
// NOT_IMPLEMENTED and NOT_APPLICABLE, never empty. Description (what the requirement asks) and
// Guidance (what it means in practice) are Korur's own words, never the standard's text; they,
// like Justification, are nil when there is none. Raw keeps the row as the API sent it, for the
// --json result of a requirement picked from the list.
type ComplianceRequirement struct {
	ID            string                         `json:"id"`
	Key           string                         `json:"key"`
	FrameworkKey  string                         `json:"frameworkKey"`
	Code          string                         `json:"code"`
	Title         string                         `json:"title"`
	Description   *string                        `json:"description"`
	Guidance      *string                        `json:"guidance"`
	Theme         *string                        `json:"theme"`
	SortOrder     int                            `json:"sortOrder"`
	Applicable    bool                           `json:"applicable"`
	Justification *string                        `json:"justification"`
	Status        string                         `json:"status"`
	Controls      []ComplianceRequirementControl `json:"controls"`
	Raw           json.RawMessage                `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps the whole object in Raw.
func (r *ComplianceRequirement) UnmarshalJSON(data []byte) error {
	type plain ComplianceRequirement
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	typed.Raw = append(json.RawMessage(nil), data...)
	*r = ComplianceRequirement(typed)
	return nil
}

// CodeComplianceRequirementNotFound is the API's code for a requirement that is not in the catalogue.
const CodeComplianceRequirementNotFound = "KAZ_NOT_024"

// CodeComplianceFrameworkNotFound is the API's code for a framework that is not in the catalogue.
const CodeComplianceFrameworkNotFound = "KAZ_NOT_025"

// ComplianceFrameworkQuery is the query of the framework list; an empty field is not sent. Key
// matches the key exactly, case ignored.
type ComplianceFrameworkQuery struct {
	Key string
}

// ComplianceRequirementQuery is the query of the requirement list; an empty field is not sent.
// FrameworkKey matches exactly, case ignored; Search matches the code or the title in part; a nil
// Applicable filters nothing.
type ComplianceRequirementQuery struct {
	FrameworkKey string
	Search       string
	Applicable   *bool
}

// ComplianceApplicabilityRequest is the body of PUT /kazan/compliance/requirements/{id}/applicability.
// Justification is required by the API when Applicable is false.
type ComplianceApplicabilityRequest struct {
	Applicable    bool    `json:"applicable"`
	Justification *string `json:"justification,omitempty"`
}

// ComplianceControlRequirementsRequest is the body of PUT /kazan/compliance/controls/{id}/requirements:
// the control's links to requirements of FrameworkKey become exactly RequirementIDs.
type ComplianceControlRequirementsRequest struct {
	FrameworkKey   string   `json:"frameworkKey"`
	RequirementIDs []string `json:"requirementIds"`
}

// ListComplianceFrameworks reads the frameworks that match q, each with the organization's readiness.
func (c *Client) ListComplianceFrameworks(q ComplianceFrameworkQuery) ([]ComplianceFramework, error) {
	query := url.Values{}
	if q.Key != "" {
		query.Set("key", q.Key)
	}
	body, err := c.Get(withQuery(complianceFrameworksPath, query))
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceFramework](body, "the compliance frameworks")
}

// ListComplianceRequirements reads the SoA rows that match q, in the API's order. The list is not
// paged.
func (c *Client) ListComplianceRequirements(q ComplianceRequirementQuery) ([]ComplianceRequirement, error) {
	query := url.Values{}
	if q.FrameworkKey != "" {
		query.Set("frameworkKey", q.FrameworkKey)
	}
	if q.Search != "" {
		query.Set("search", q.Search)
	}
	if q.Applicable != nil {
		query.Set("applicable", strconv.FormatBool(*q.Applicable))
	}
	body, err := c.Get(withQuery(complianceRequirementsPath, query))
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceRequirement](body, "the compliance requirements")
}

// SetComplianceRequirementApplicability sets whether requirement id applies to the organization and
// returns its recomputed SoA row. It needs the ADMIN role.
func (c *Client) SetComplianceRequirementApplicability(id string, req ComplianceApplicabilityRequest) (ComplianceRequirement, error) {
	body, err := c.Put(complianceRequirementApplicabilityPath(id), req)
	if err != nil {
		return ComplianceRequirement{}, err
	}
	return parseData[ComplianceRequirement](body, "requirement "+id)
}

// SetComplianceControlRequirements replaces the links of control id to the requirements of one
// framework and returns the answer as the API sent it. It needs the ADMIN role.
func (c *Client) SetComplianceControlRequirements(id string, req ComplianceControlRequirementsRequest) (json.RawMessage, error) {
	body, err := c.Put(complianceControlRequirementsPath(id), req)
	if err != nil {
		return nil, err
	}
	return parseData[json.RawMessage](body, "the requirements of control "+id)
}
