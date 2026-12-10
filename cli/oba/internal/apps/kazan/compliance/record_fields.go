package compliance

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// The request schemas of the compliance records: the body of each record's POST, and of its PUT,
// which replaces every field and link set and carries the version the change is based on. A risk
// review is a POST under the risk that also carries the risk's version.
const (
	controlCreateSchema  = "ComplianceControlCreateRequest"
	controlUpdateSchema  = "ComplianceControlUpdateRequest"
	assetCreateSchema    = "ComplianceAssetCreateRequest"
	assetUpdateSchema    = "ComplianceAssetUpdateRequest"
	riskCreateSchema     = "ComplianceRiskCreateRequest"
	riskUpdateSchema     = "ComplianceRiskUpdateRequest"
	riskReviewSchema     = "ComplianceRiskReviewCreateRequest"
	evidenceCreateSchema = "ComplianceEvidenceCreateRequest"
	evidenceUpdateSchema = "ComplianceEvidenceUpdateRequest"
	policyCreateSchema   = "CompliancePolicyCreateRequest"
	policyUpdateSchema   = "CompliancePolicyUpdateRequest"
)

// FieldSource lists the fields a create or update command accepts from the API document.
type FieldSource func(doc *apidocs.Doc) ([]apidocs.Field, error)

func schemaFields(schema string) FieldSource {
	return func(doc *apidocs.Doc) ([]apidocs.Field, error) {
		return doc.Fields(schema)
	}
}

// The fields of each record's create and update request, in the order of the backend record.
var (
	ControlCreateFields  = schemaFields(controlCreateSchema)
	ControlUpdateFields  = schemaFields(controlUpdateSchema)
	AssetCreateFields    = schemaFields(assetCreateSchema)
	AssetUpdateFields    = schemaFields(assetUpdateSchema)
	RiskCreateFields     = schemaFields(riskCreateSchema)
	RiskUpdateFields     = schemaFields(riskUpdateSchema)
	RiskReviewFields     = schemaFields(riskReviewSchema)
	EvidenceCreateFields = schemaFields(evidenceCreateSchema)
	EvidenceUpdateFields = schemaFields(evidenceUpdateSchema)
	PolicyCreateFields   = schemaFields(policyCreateSchema)
	PolicyUpdateFields   = schemaFields(policyUpdateSchema)
)

// LoadFields reads the fields of source from the API, through c; a failure is a FieldListError.
func LoadFields(c *client.Client, source FieldSource) ([]apidocs.Field, error) {
	doc, err := apidocs.FetchDoc(c)
	if err != nil {
		return nil, err
	}
	fields, err := source(doc)
	if err != nil {
		return nil, apidocs.FieldListError(c.BaseURL, err)
	}
	return fields, nil
}

// FieldSection is the help section that lists the fields of source from the API, through c, as a
// template. Without the API it gives the reason instead, so that help still prints.
func FieldSection(c *client.Client, source FieldSource, markRequired bool) string {
	fields, err := LoadFields(c, source)
	if err != nil {
		return fmt.Sprintf("Fields unavailable: %v.", err)
	}
	heading := fmt.Sprintf("Fields, from %s%s:", strings.TrimRight(c.BaseURL, "/"), apidocs.Path)
	if !markRequired {
		heading += " give version and the ones to change."
	}
	return heading + "\n\n" + apidocs.Template(fields, markRequired)
}
