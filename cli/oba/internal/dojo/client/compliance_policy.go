package client

import (
	"encoding/json"
	"net/url"
)

// The policy register of the organization. One policy is read by id; a key is found through the
// exact key filter of the list.
const compliancePoliciesPath = compliancePath + "/policies"

func compliancePolicyPath(id string) string {
	return compliancePoliciesPath + "/" + url.PathEscape(id)
}

// CodeCompliancePolicyNotFound is the API's code for a policy that is missing, deleted or of
// another organization.
const CodeCompliancePolicyNotFound = "KAZ_NOT_030"

// CodeCompliancePolicyStale is the API's code for a policy write based on another version than the
// stored one; its errorValues carry the stored version, and nothing was written.
const CodeCompliancePolicyStale = "KAZ_STA_035"

// CompliancePolicy is one policy of the register. A policy has no status: one that exists is in
// force. As a list row (CompliancePolicyListResponse) it has no body, no controls and no version;
// the detail of GET by id and of every write (CompliancePolicyDetailResponse) adds Body, Controls,
// ControlIDs, the stored control set an update sends back, and Version. Raw keeps the policy as the
// API sent it.
type CompliancePolicy struct {
	ID                   string                  `json:"id"`
	Key                  string                  `json:"key"`
	Number               int                     `json:"number"`
	Title                string                  `json:"title"`
	OwnerRole            string                  `json:"ownerRole"`
	Body                 string                  `json:"body"`
	ReviewIntervalMonths int                     `json:"reviewIntervalMonths"`
	LastReviewedOn       string                  `json:"lastReviewedOn"`
	NextReviewOn         string                  `json:"nextReviewOn"`
	Controls             []ComplianceItemControl `json:"controls"`
	ControlIDs           []string                `json:"controlIds"`
	UpdatedByFirstName   *string                 `json:"updatedByFirstName"`
	UpdatedByLastName    *string                 `json:"updatedByLastName"`
	UpdatedAt            string                  `json:"updatedAt"`
	Version              int64                   `json:"version"`
	Raw                  json.RawMessage         `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps the whole object in Raw.
func (p *CompliancePolicy) UnmarshalJSON(data []byte) error {
	type plain CompliancePolicy
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	typed.Raw = append(json.RawMessage(nil), data...)
	*p = CompliancePolicy(typed)
	return nil
}

// CompliancePolicyReviewRequest is the body of POST /policies/{id}/review: the version of the text
// the reviewer read.
type CompliancePolicyReviewRequest struct {
	Version int64 `json:"version"`
}

// ListCompliancePolicies reads the policies that match q, in the API's order. The list is not
// paged and carries no bodies.
func (c *Client) ListCompliancePolicies(q ComplianceListQuery) ([]CompliancePolicy, error) {
	body, err := c.Get(withQuery(compliancePoliciesPath, q.values()))
	if err != nil {
		return nil, err
	}
	return parseData[[]CompliancePolicy](body, "the compliance policies")
}

// GetCompliancePolicy reads policy id with its body, controls and version. A missing policy, or one
// of another organization, is a 404 with CodeCompliancePolicyNotFound.
func (c *Client) GetCompliancePolicy(id string) (CompliancePolicy, error) {
	body, err := c.Get(compliancePolicyPath(id))
	if err != nil {
		return CompliancePolicy{}, err
	}
	return parseData[CompliancePolicy](body, "policy "+id)
}

// CreateCompliancePolicy sends a CompliancePolicyCreateRequest body and returns the created policy
// with the key and review dates the API gave it.
func (c *Client) CreateCompliancePolicy(req any) (CompliancePolicy, error) {
	body, err := c.Post(compliancePoliciesPath, req)
	if err != nil {
		return CompliancePolicy{}, err
	}
	return parseData[CompliancePolicy](body, "the created policy")
}

// UpdateCompliancePolicy replaces every field and the control set of policy id with a
// CompliancePolicyUpdateRequest body, which carries the version it is based on, and returns the
// policy with its new version.
func (c *Client) UpdateCompliancePolicy(id string, req any) (CompliancePolicy, error) {
	body, err := c.Put(compliancePolicyPath(id), req)
	if err != nil {
		return CompliancePolicy{}, err
	}
	return parseData[CompliancePolicy](body, "the updated policy")
}

// ReviewCompliancePolicy marks policy id reviewed today against version and returns the policy with
// its new review dates and version.
func (c *Client) ReviewCompliancePolicy(id string, version int64) (CompliancePolicy, error) {
	body, err := c.Post(compliancePolicyPath(id)+"/review", CompliancePolicyReviewRequest{Version: version})
	if err != nil {
		return CompliancePolicy{}, err
	}
	return parseData[CompliancePolicy](body, "the reviewed policy")
}

// DeleteCompliancePolicy deletes policy id; its number is never handed out again.
func (c *Client) DeleteCompliancePolicy(id string) error {
	_, err := c.Delete(compliancePolicyPath(id))
	return err
}
