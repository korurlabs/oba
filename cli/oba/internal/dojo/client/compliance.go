package client

import (
	"net/url"
	"strconv"
)

// compliancePath is the compliance score of the organization of the X-Organization-ID header; it
// belongs to no board.
const compliancePath = kazanPath + "/compliance"

const complianceControlsPath = compliancePath + "/controls"

func complianceControlPath(id string) string {
	return complianceControlsPath + "/" + url.PathEscape(id)
}

// GetComplianceScore reads the live compliance score of the organization.
func (c *Client) GetComplianceScore() (ComplianceScore, error) {
	body, err := c.Get(compliancePath)
	if err != nil {
		return ComplianceScore{}, err
	}
	return parseData[ComplianceScore](body, "the compliance score")
}

// GetComplianceScoreTrend reads one score per day for the last days days, oldest first; 0 sends
// no days and takes the API's default window.
func (c *Client) GetComplianceScoreTrend(days int) ([]ComplianceScoreTrendPoint, error) {
	query := url.Values{}
	if days != 0 {
		query.Set("days", strconv.Itoa(days))
	}
	body, err := c.Get(withQuery(compliancePath+"/trend", query))
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceScoreTrendPoint](body, "the compliance score trend")
}

// ListComplianceControls reads the controls of the organization in the API's order, only those
// of status when it is not empty.
func (c *Client) ListComplianceControls(status string) ([]ComplianceControl, error) {
	query := url.Values{}
	if status != "" {
		query.Set("status", status)
	}
	body, err := c.Get(withQuery(complianceControlsPath, query))
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceControl](body, "the compliance controls")
}

// CreateComplianceControl creates a control and returns it.
func (c *Client) CreateComplianceControl(req ComplianceControlRequest) (ComplianceControl, error) {
	body, err := c.Post(complianceControlsPath, req)
	if err != nil {
		return ComplianceControl{}, err
	}
	return parseData[ComplianceControl](body, "the created control")
}

// UpdateComplianceControl replaces every field of control id with req and returns it.
func (c *Client) UpdateComplianceControl(id string, req ComplianceControlRequest) (ComplianceControl, error) {
	body, err := c.Put(complianceControlPath(id), req)
	if err != nil {
		return ComplianceControl{}, err
	}
	return parseData[ComplianceControl](body, "the updated control")
}

// SetComplianceControlOutcome records the outcome of control id and returns it with the status
// the API derived from that outcome.
func (c *Client) SetComplianceControlOutcome(id, outcome string) (ComplianceControl, error) {
	body, err := c.Put(complianceControlPath(id)+"/outcome", ComplianceControlOutcomeRequest{Outcome: outcome})
	if err != nil {
		return ComplianceControl{}, err
	}
	return parseData[ComplianceControl](body, "control "+id)
}

// SetComplianceControlStatus sets the status of control id, and nothing else, and returns it.
func (c *Client) SetComplianceControlStatus(id, status string) (ComplianceControl, error) {
	body, err := c.Put(complianceControlPath(id)+"/status", ComplianceControlStatusRequest{Status: status})
	if err != nil {
		return ComplianceControl{}, err
	}
	return parseData[ComplianceControl](body, "control "+id)
}

// DeleteComplianceControl deletes control id.
func (c *Client) DeleteComplianceControl(id string) error {
	_, err := c.Delete(complianceControlPath(id))
	return err
}
