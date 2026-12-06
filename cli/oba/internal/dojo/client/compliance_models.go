package client

import "encoding/json"

// ComplianceScore is the live compliance score of the organization (ComplianceScoreResponse).
// ScoreLevel is UNKNOWN, with ScorePercentage 0, until a control has a scorable outcome.
// BreakdownByCategory maps a control category to its own percentage. LastCalculatedAt is an RFC
// 3339 instant, nil before the first calculation.
type ComplianceScore struct {
	ScorePercentage      int            `json:"scorePercentage"`
	ScoreLevel           string         `json:"scoreLevel"`
	BreakdownByCategory  map[string]int `json:"breakdownByCategory"`
	ScorableControlCount int            `json:"scorableControlCount"`
	LastCalculatedAt     *string        `json:"lastCalculatedAt"`
}

// ComplianceScoreTrendPoint is the score of one day (ComplianceScoreTrendPointResponse); Date is
// a YYYY-MM-DD day.
type ComplianceScoreTrendPoint struct {
	Date            string `json:"date"`
	ScorePercentage int    `json:"scorePercentage"`
	ScoreLevel      string `json:"scoreLevel"`
}

// ComplianceControl is one control behind the score (ComplianceControlResponse). Key, such as
// KCTL-07, is handed out by the API on create and never changes. Description and Category are nil
// when the control has none. Raw keeps the control as the API sent it, for the
// --json result of a control picked from the list.
type ComplianceControl struct {
	ID          string          `json:"id"`
	Key         string          `json:"key"`
	Number      int             `json:"number"`
	Name        string          `json:"name"`
	Description *string         `json:"description"`
	Expected    string          `json:"expected"`
	Weight      int             `json:"weight"`
	Category    *string         `json:"category"`
	Outcome     string          `json:"outcome"`
	Status      string          `json:"status"`
	UpdatedAt   string          `json:"updatedAt"`
	Raw         json.RawMessage `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps the whole object in Raw.
func (ct *ComplianceControl) UnmarshalJSON(data []byte) error {
	type plain ComplianceControl
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	typed.Raw = append(json.RawMessage(nil), data...)
	*ct = ComplianceControl(typed)
	return nil
}

// ComplianceControlRequest is the body of POST /kazan/compliance/controls and of PUT
// /kazan/compliance/controls/{id}. The PUT replaces every field: a nil Description or Category
// clears it. A nil Outcome is TODO on create and keeps the stored outcome on change; a nil Status
// is derived from the outcome.
type ComplianceControlRequest struct {
	Name        string  `json:"name"`
	Description *string `json:"description,omitempty"`
	Expected    string  `json:"expected"`
	Weight      int     `json:"weight"`
	Category    *string `json:"category,omitempty"`
	Outcome     *string `json:"outcome,omitempty"`
	Status      *string `json:"status,omitempty"`
}

// ComplianceControlOutcomeRequest is the body of PUT /kazan/compliance/controls/{id}/outcome.
type ComplianceControlOutcomeRequest struct {
	Outcome string `json:"outcome"`
}

// ComplianceControlStatusRequest is the body of PUT /kazan/compliance/controls/{id}/status.
type ComplianceControlStatusRequest struct {
	Status string `json:"status"`
}

// ComplianceSettings is the compliance settings of the organization (ComplianceSettingResponse):
// the prefixes of new control, risk, asset and evidence keys.
type ComplianceSettings struct {
	ControlKeyPrefix  string `json:"controlKeyPrefix"`
	RiskKeyPrefix     string `json:"riskKeyPrefix"`
	AssetKeyPrefix    string `json:"assetKeyPrefix"`
	EvidenceKeyPrefix string `json:"evidenceKeyPrefix"`
}

// ComplianceSettingsUpdate is the body of PUT /kazan/compliance/settings
// (ComplianceSettingUpdateRequest). ControlKeyPrefix is required; a nil risk, asset or evidence
// prefix keeps the saved one.
type ComplianceSettingsUpdate struct {
	ControlKeyPrefix  string  `json:"controlKeyPrefix"`
	RiskKeyPrefix     *string `json:"riskKeyPrefix,omitempty"`
	AssetKeyPrefix    *string `json:"assetKeyPrefix,omitempty"`
	EvidenceKeyPrefix *string `json:"evidenceKeyPrefix,omitempty"`
}
