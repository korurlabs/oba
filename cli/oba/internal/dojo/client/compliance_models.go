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

// ComplianceControlListItem is one row of the control register (ComplianceControlListResponse).
// Key, such as KCTL-07, is handed out by the API on create and never changes. Description and
// Category are nil when the control has none. A row carries neither the version nor the requirement
// links: a write reads the ComplianceControlDetail first. Raw keeps the row as the API sent it.
type ComplianceControlListItem struct {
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
func (ct *ComplianceControlListItem) UnmarshalJSON(data []byte) error {
	type plain ComplianceControlListItem
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	typed.Raw = append(json.RawMessage(nil), data...)
	*ct = ComplianceControlListItem(typed)
	return nil
}

// ComplianceControlDetail is one control with what a write needs (ComplianceControlDetailResponse):
// every field of the list row, the ids of every requirement it serves over every framework and of
// every asset it protects, each sorted and never nil, and its version. Version goes up by one on
// every change of the control, its links included; every write sends the version it was based on,
// and an update sends RequirementIDs and AssetIDs back unless the links change, since the update
// replaces them. Raw keeps the control as the API sent it.
type ComplianceControlDetail struct {
	ID             string          `json:"id"`
	Key            string          `json:"key"`
	Number         int             `json:"number"`
	Name           string          `json:"name"`
	Description    *string         `json:"description"`
	Expected       string          `json:"expected"`
	Weight         int             `json:"weight"`
	Category       *string         `json:"category"`
	Outcome        string          `json:"outcome"`
	Status         string          `json:"status"`
	RequirementIDs []string        `json:"requirementIds"`
	AssetIDs       []string        `json:"assetIds"`
	Version        int64           `json:"version"`
	UpdatedAt      string          `json:"updatedAt"`
	Raw            json.RawMessage `json:"-"`
}

// UnmarshalJSON reads the typed fields and keeps the whole object in Raw.
func (ct *ComplianceControlDetail) UnmarshalJSON(data []byte) error {
	type plain ComplianceControlDetail
	var typed plain
	if err := json.Unmarshal(data, &typed); err != nil {
		return err
	}
	typed.Raw = append(json.RawMessage(nil), data...)
	*ct = ComplianceControlDetail(typed)
	return nil
}

// ComplianceControlCreateRequest is the body of POST /kazan/compliance/controls. A nil Outcome is TODO;
// a nil Status is derived from the outcome. A new control has no version yet, so the body carries
// none; a change is a ComplianceControlUpdateRequest.
type ComplianceControlCreateRequest struct {
	Name        string  `json:"name"`
	Description *string `json:"description,omitempty"`
	Expected    string  `json:"expected"`
	Weight      int     `json:"weight"`
	Category    *string `json:"category,omitempty"`
	Outcome     *string `json:"outcome,omitempty"`
	Status      *string `json:"status,omitempty"`
}

// ComplianceControlUpdateRequest is the body of PUT /kazan/compliance/controls/{id}: every field
// of the control, its full sets of requirement links over every framework and of protected assets,
// and the version the change is based on. A nil Description or Category clears it; a nil Outcome
// keeps the stored one and a nil Status keeps it, or derives it from a changed outcome.
// RequirementIDs and AssetIDs are whole sets, not deltas, so ids missing from them are unlinked;
// they are always sent, as [] when empty, because the API refuses a missing or null list rather
// than read it as "unchanged".
type ComplianceControlUpdateRequest struct {
	Name           string   `json:"name"`
	Description    *string  `json:"description"`
	Expected       string   `json:"expected"`
	Weight         int      `json:"weight"`
	Category       *string  `json:"category"`
	Outcome        *string  `json:"outcome"`
	Status         *string  `json:"status"`
	RequirementIDs []string `json:"requirementIds"`
	AssetIDs       []string `json:"assetIds"`
	Version        int64    `json:"version"`
}

// MarshalJSON sends a nil RequirementIDs or AssetIDs as [], so a control without links is sent as
// "no links" instead of a null the API refuses.
func (r ComplianceControlUpdateRequest) MarshalJSON() ([]byte, error) {
	type plain ComplianceControlUpdateRequest
	body := plain(r)
	body.RequirementIDs = orEmpty(body.RequirementIDs)
	body.AssetIDs = orEmpty(body.AssetIDs)
	return json.Marshal(body)
}

// orEmpty is ids, or an empty list for nil: a link set of an update request is required, and [] is
// how every link is removed.
func orEmpty(ids []string) []string {
	if ids == nil {
		return []string{}
	}
	return ids
}

// ComplianceControlOutcomeUpdateRequest is the body of PUT /kazan/compliance/controls/{id}/outcome.
// Version is the control version the outcome was recorded against.
type ComplianceControlOutcomeUpdateRequest struct {
	Outcome string `json:"outcome"`
	Version int64  `json:"version"`
}

// ComplianceControlStatusUpdateRequest is the body of PUT /kazan/compliance/controls/{id}/status.
// Version is the control version the status was set against.
type ComplianceControlStatusUpdateRequest struct {
	Status  string `json:"status"`
	Version int64  `json:"version"`
}

// ComplianceSettings is the compliance settings of the organization (ComplianceSettingResponse):
// the prefixes of new control, risk, asset, evidence and policy keys.
type ComplianceSettings struct {
	ControlKeyPrefix  string `json:"controlKeyPrefix"`
	RiskKeyPrefix     string `json:"riskKeyPrefix"`
	AssetKeyPrefix    string `json:"assetKeyPrefix"`
	EvidenceKeyPrefix string `json:"evidenceKeyPrefix"`
	PolicyKeyPrefix   string `json:"policyKeyPrefix"`
}

// ComplianceSettingsUpdate is the body of PUT /kazan/compliance/settings
// (ComplianceSettingUpdateRequest). ControlKeyPrefix is required; a nil risk, asset, evidence or
// policy prefix keeps the saved one.
type ComplianceSettingsUpdate struct {
	ControlKeyPrefix  string  `json:"controlKeyPrefix"`
	RiskKeyPrefix     *string `json:"riskKeyPrefix,omitempty"`
	AssetKeyPrefix    *string `json:"assetKeyPrefix,omitempty"`
	EvidenceKeyPrefix *string `json:"evidenceKeyPrefix,omitempty"`
	PolicyKeyPrefix   *string `json:"policyKeyPrefix,omitempty"`
}
