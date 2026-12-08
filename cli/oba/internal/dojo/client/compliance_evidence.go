package client

import "encoding/json"

// ComplianceEvidence is one evidence item. Exactly one of PullRequestID, TicketID and BackupRunID is
// set, the one its Type names, with the display fields of that source; the fields of the other
// sources are nil. TicketKey and TicketTitle are nil too for a reader who is not on the ticket's
// board. A FILE item has attachments instead. BackupRunCompletedAt is an RFC 3339 instant. As a
// list row (ComplianceEvidenceListResponse) it has no version and no id list; the detail of GET by
// id, POST and PUT (ComplianceEvidenceDetailResponse) adds ControlIDs and Version. Raw keeps the
// item as the API sent it.
type ComplianceEvidence struct {
	ID                    string                  `json:"id"`
	Key                   string                  `json:"key"`
	Number                int                     `json:"number"`
	Title                 string                  `json:"title"`
	Description           *string                 `json:"description"`
	Type                  string                  `json:"type"`
	PullRequestID         *string                 `json:"pullRequestId"`
	PullRequestTitle      *string                 `json:"pullRequestTitle"`
	PullRequestNumber     *int                    `json:"pullRequestNumber"`
	PullRequestRepository *string                 `json:"pullRequestRepository"`
	TicketID              *string                 `json:"ticketId"`
	TicketKey             *string                 `json:"ticketKey"`
	TicketTitle           *string                 `json:"ticketTitle"`
	BackupRunID           *string                 `json:"backupRunId"`
	BackupRunName         *string                 `json:"backupRunName"`
	BackupRunCompletedAt  *string                 `json:"backupRunCompletedAt"`
	CollectedAt           *string                 `json:"collectedAt"`
	CollectedByID         *string                 `json:"collectedById"`
	CollectedByFirstName  *string                 `json:"collectedByFirstName"`
	CollectedByLastName   *string                 `json:"collectedByLastName"`
	ValidUntil            *string                 `json:"validUntil"`
	Controls              []ComplianceItemControl `json:"controls"`
	ControlIDs            []string                `json:"controlIds"`
	Version               int64                   `json:"version"`
	UpdatedAt             string                  `json:"updatedAt"`
	Raw                   json.RawMessage         `json:"-"`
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

// ComplianceEvidenceRequest is the body of POST /evidence (ComplianceEvidenceCreateRequest), and the
// fields of ComplianceEvidenceUpdateRequest. The PUT replaces every field, so the source ids are
// always sent: only the one Type names is set, and a FILE item sends none. CollectedAt and
// ValidUntil are calendar days, YYYY-MM-DD.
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

// ComplianceEvidenceUpdateRequest is the body of PUT /evidence/{id}: every field, the full set of
// controls the item proves, which replaces the stored one, and the version the change is based on.
type ComplianceEvidenceUpdateRequest struct {
	ComplianceEvidenceRequest
	ControlIDs []string `json:"controlIds"`
	Version    int64    `json:"version"`
}

// MarshalJSON sends a nil ControlIDs as [], since the API refuses a missing or null set rather than
// read it as "unchanged".
func (r ComplianceEvidenceUpdateRequest) MarshalJSON() ([]byte, error) {
	type plain ComplianceEvidenceUpdateRequest
	body := plain(r)
	body.ControlIDs = orEmpty(body.ControlIDs)
	return json.Marshal(body)
}

// ListComplianceEvidence reads the evidence items that match q, in the API's order. The list is not
// paged.
func (c *Client) ListComplianceEvidence(q ComplianceListQuery) ([]ComplianceEvidence, error) {
	body, err := c.Get(withQuery(complianceEvidencePath, q.values()))
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceEvidence](body, "the compliance evidence")
}

// GetComplianceEvidence reads evidence item id with its control ids and version. A missing item, or
// one of another organization, is a 404 with CodeComplianceEvidenceNotFound.
func (c *Client) GetComplianceEvidence(id string) (ComplianceEvidence, error) {
	body, err := c.Get(complianceEvidenceItemPath(id))
	if err != nil {
		return ComplianceEvidence{}, err
	}
	return parseData[ComplianceEvidence](body, "evidence "+id)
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

// UpdateComplianceEvidence replaces every field and the controls of evidence item id with a
// ComplianceEvidenceUpdateRequest body, which carries the version it is based on, and returns the
// item with its new version.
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
