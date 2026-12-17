package client

import "net/url"

// The asset inventory, the risk register and the evidence of the organization. One item is read by
// id; a key is found through the exact key filter of its list.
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

// The API's codes for a write based on another version than the stored one; their errorValues
// carry the item id and the stored version, and nothing was written.
const (
	CodeComplianceAssetStale    = "KAZ_STA_032"
	CodeComplianceRiskStale     = "KAZ_STA_033"
	CodeComplianceEvidenceStale = "KAZ_STA_034"
)

// CodeComplianceRiskNotOwner is the API's refusal of a risk approval by anyone but the risk's
// owner: ISO/IEC 27001 6.1.3 f) gives the approval to the owner alone, so an admin is refused too.
// Its errorValues carry riskId, and nothing was written.
const CodeComplianceRiskNotOwner = "KAZ_SEC_015"

// CodeComplianceEvidenceDrillTicketInvalid is the API's refusal of DRILL evidence whose ticketId is
// not a DRILL ticket of the organization on a board the user can read. Missing, foreign, hidden and
// other ticket types get this one answer, so that a hidden ticket is not given away; its
// errorValues carry type and sourceId, and nothing was written.
const CodeComplianceEvidenceDrillTicketInvalid = "KAZ_VAL_087"

// ComplianceListQuery is the query of the asset, risk and evidence lists: the filters of the list
// as API parameter names with their values, and the sort (QuerySortRequest). An empty value is not
// sent. Page and Amount page the asset list, the only paged one; 0 sends neither.
type ComplianceListQuery struct {
	Filters       map[string]string
	SortBy        string
	SortDirection string
	Page          int
	Amount        int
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

// ComplianceItemControl is a control as an asset, an evidence item or a ticket lists it
// (ComplianceRequirementControlResponse).
type ComplianceItemControl struct {
	ID      string `json:"id"`
	Key     string `json:"key"`
	Name    string `json:"name"`
	Outcome string `json:"outcome"`
}
