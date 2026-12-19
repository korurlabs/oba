package client

import "encoding/json"

// ComplianceRiskRequirement is a requirement met by one of a risk's controls.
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

// ComplianceRiskReviewer is a person who took part in a risk review.
type ComplianceRiskReviewer struct {
	ID        string `json:"id"`
	FirstName string `json:"firstName"`
	LastName  string `json:"lastName"`
}

// ComplianceOwner is the user who owns a risk, an asset or a policy, a member of the organization.
type ComplianceOwner struct {
	ID        string `json:"id"`
	FirstName string `json:"firstName"`
	LastName  string `json:"lastName"`
}

// ComplianceRiskReview is one dated review of a risk (ComplianceRiskReviewResponse): who reviewed
// it, the outcome, the note and the date of the next review. Reviews are never changed; a
// correction is a new review.
type ComplianceRiskReview struct {
	ID           string                   `json:"id"`
	ReviewedOn   string                   `json:"reviewedOn"`
	Outcome      string                   `json:"outcome"`
	Note         string                   `json:"note"`
	NextReviewOn string                   `json:"nextReviewOn"`
	Reviewers    []ComplianceRiskReviewer `json:"reviewers"`
	CreatedByID  string                   `json:"createdById"`
	CreatedAt    string                   `json:"createdAt"`
}

// ComplianceRisk is one risk of the register. As a list row (ComplianceRiskListResponse) it has no
// version and no id lists; the detail of GET by id, POST and PUT (ComplianceRiskDetailResponse)
// adds AssetIDs, ControlIDs and VulnerabilityIDs, the stored link sets an update sends back,
// Version and the review history, newest first. LastReviewedOn and NextReviewOn are dates set by
// the latest review, null before the first one. ReviewOverdue says whether the next review day has
// passed or was never set, decided by the API on the business calendar. Owner is the user who owns
// the risk and OwnerPositions that user's positions in the organization, such as CISO, empty when
// none is set. Approval is DRAFT, IN_REVIEW or APPROVED; only the risk's owner approves it, so
// ApprovedBy is the owner who gave the last approval, with null names once that user is gone, and
// ApprovedOn its day. Both stay while a changed risk is back IN_REVIEW, and both are null when the
// risk was never approved. Score is likelihood × impact and Level its band, both derived by the API. Controls are
// the organization's controls chosen to treat the risk; Requirements are the distinct requirements
// those controls meet, derived by the API and never sent. Raw keeps the risk as the API sent it.
type ComplianceRisk struct {
	ID                      string                        `json:"id"`
	Key                     string                        `json:"key"`
	Number                  int                           `json:"number"`
	Title                   string                        `json:"title"`
	Category                *string                       `json:"category"`
	Description             *string                       `json:"description"`
	Owner                   ComplianceOwner               `json:"owner"`
	OwnerPositions          []string                      `json:"ownerPositions"`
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
	ApprovedBy              *ComplianceOwner              `json:"approvedBy"`
	AcceptanceJustification *string                       `json:"acceptanceJustification"`
	Assets                  []ComplianceAssetSummary      `json:"assets"`
	Requirements            []ComplianceRiskRequirement   `json:"requirements"`
	Controls                []ComplianceItemControl       `json:"controls"`
	Vulnerabilities         []ComplianceRiskVulnerability `json:"vulnerabilities"`
	AssetIDs                []string                      `json:"assetIds"`
	ControlIDs              []string                      `json:"controlIds"`
	VulnerabilityIDs        []string                      `json:"vulnerabilityIds"`
	LastReviewedOn          *string                       `json:"lastReviewedOn"`
	NextReviewOn            *string                       `json:"nextReviewOn"`
	ReviewOverdue           bool                          `json:"reviewOverdue"`
	Reviews                 []ComplianceRiskReview        `json:"reviews"`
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
// ComplianceRiskUpdateRequest; the PUT replaces every field. OwnerID is the id of the user who owns
// the risk, a member of the organization. AssetIDs needs at least one asset: every risk is a
// scenario on an asset. The approval is not part of it: a new risk is a DRAFT, and only its owner
// approves it, with ComplianceRiskApprovalRequest.
type ComplianceRiskRequest struct {
	Title                   string   `json:"title"`
	Category                *string  `json:"category"`
	Description             *string  `json:"description"`
	OwnerID                 string   `json:"ownerId"`
	Likelihood              int      `json:"likelihood"`
	Impact                  int      `json:"impact"`
	Treatment               string   `json:"treatment"`
	TreatmentPlan           *string  `json:"treatmentPlan"`
	ResidualLevel           *string  `json:"residualLevel"`
	Status                  string   `json:"status"`
	AcceptanceJustification *string  `json:"acceptanceJustification"`
	AssetIDs                []string `json:"assetIds"`
}

// ComplianceRiskUpdateRequest is the body of PUT /risks/{id}: every field, the full sets of the
// controls that treat the risk and of its vulnerabilities, and the version the change is based on.
// The sets replace the stored ones; the risk's requirements follow from its controls.
type ComplianceRiskUpdateRequest struct {
	ComplianceRiskRequest
	ControlIDs       []string `json:"controlIds"`
	VulnerabilityIDs []string `json:"vulnerabilityIds"`
	Version          int64    `json:"version"`
}

// MarshalJSON sends a nil link set as [], since the API refuses a missing or null one rather than
// read it as "unchanged".
func (r ComplianceRiskUpdateRequest) MarshalJSON() ([]byte, error) {
	type plain ComplianceRiskUpdateRequest
	body := plain(r)
	body.AssetIDs = orEmpty(body.AssetIDs)
	body.ControlIDs = orEmpty(body.ControlIDs)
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

// ReviewComplianceRisk records a review of risk id with a ComplianceRiskReviewCreateRequest body,
// which carries the risk version it is based on, and returns the risk detail with the new review
// and next review date. A review is CHANGED or NO_CHANGE and keeps the approval as it is.
func (c *Client) ReviewComplianceRisk(id string, req any) (ComplianceRisk, error) {
	body, err := c.Post(complianceRiskPath(id)+"/reviews", req)
	if err != nil {
		return ComplianceRisk{}, err
	}
	return parseData[ComplianceRisk](body, "the reviewed risk")
}

// ComplianceRiskApprovalRequest is the body of POST /risks/{id}/approval: the risk owner approves
// the treatment plan and accepts the residual risk, as ISO/IEC 27001 6.1.3 f) asks of the owner.
// The API sets the day and the approver itself. NextReviewOn plans the next review, after today and
// at most 24 months later; Note is optional; Version is the risk version the owner read.
type ComplianceRiskApprovalRequest struct {
	NextReviewOn string  `json:"nextReviewOn"`
	Note         *string `json:"note,omitempty"`
	Version      int64   `json:"version"`
}

// ApproveComplianceRisk records the owner's approval of risk id and returns the risk detail, now
// APPROVED, with the approval in its review history. A caller who does not own the risk is a 403
// with CodeComplianceRiskNotOwner; a risk changed since the version sent is a 409 with
// CodeComplianceRiskStale.
func (c *Client) ApproveComplianceRisk(id string, req ComplianceRiskApprovalRequest) (ComplianceRisk, error) {
	body, err := c.Post(complianceRiskPath(id)+"/approval", req)
	if err != nil {
		return ComplianceRisk{}, err
	}
	return parseData[ComplianceRisk](body, "the approved risk")
}

// DeleteComplianceRisk deletes risk id with its links.
func (c *Client) DeleteComplianceRisk(id string) error {
	_, err := c.Delete(complianceRiskPath(id))
	return err
}
