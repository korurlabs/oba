package client

import (
	"net/url"
	"strconv"
)

// compliancePath is the compliance score of the organization of the X-Organization-ID header; it
// belongs to no board.
const compliancePath = kazanPath + "/compliance"

const complianceControlsPath = compliancePath + "/controls"

const complianceSettingsPath = compliancePath + "/settings"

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

// CodeComplianceControlNotFound is the API's code for a control that is missing or of another
// organization.
const CodeComplianceControlNotFound = "KAZ_NOT_020"

// ComplianceControlQuery is the query of the control list (ComplianceControlQueryRequest); an empty
// field is not sent. Status is a status name; Search matches the key or the name, partial and case
// ignored; Key matches the key exactly, case ignored, so it finds at most one control.
type ComplianceControlQuery struct {
	Status string
	Search string
	Key    string
}

// ListComplianceControls reads the controls of the organization in the API's order (category,
// then number), only those that match every field of q that is not empty.
func (c *Client) ListComplianceControls(q ComplianceControlQuery) ([]ComplianceControl, error) {
	query := url.Values{}
	if q.Status != "" {
		query.Set("status", q.Status)
	}
	if q.Search != "" {
		query.Set("search", q.Search)
	}
	if q.Key != "" {
		query.Set("key", q.Key)
	}
	body, err := c.Get(withQuery(complianceControlsPath, query))
	if err != nil {
		return nil, err
	}
	return parseData[[]ComplianceControl](body, "the compliance controls")
}

// GetComplianceSettings reads the compliance settings of the organization: the prefixes of new
// control, risk, asset and evidence keys. Any member may read them.
func (c *Client) GetComplianceSettings() (ComplianceSettings, error) {
	body, err := c.Get(complianceSettingsPath)
	if err != nil {
		return ComplianceSettings{}, err
	}
	return parseData[ComplianceSettings](body, "the compliance settings")
}

// UpdateComplianceSettings sets the prefixes of new keys and returns the settings; existing keys
// keep theirs. It needs the ADMIN role.
func (c *Client) UpdateComplianceSettings(req ComplianceSettingsUpdate) (ComplianceSettings, error) {
	body, err := c.Put(complianceSettingsPath, req)
	if err != nil {
		return ComplianceSettings{}, err
	}
	return parseData[ComplianceSettings](body, "the compliance settings")
}

// CreateComplianceControl sends a ComplianceControlRequest body and returns the created control
// with the key the API gave it.
func (c *Client) CreateComplianceControl(req any) (ComplianceControl, error) {
	body, err := c.Post(complianceControlsPath, req)
	if err != nil {
		return ComplianceControl{}, err
	}
	return parseData[ComplianceControl](body, "the created control")
}

// UpdateComplianceControl replaces every field of control id with a ComplianceControlRequest body
// and returns it.
func (c *Client) UpdateComplianceControl(id string, req any) (ComplianceControl, error) {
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
