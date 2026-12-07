package compliance

import (
	"encoding/json"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// The request schemas of the compliance records: the body of each record's POST, and for assets,
// risks and evidence also of its PUT, which replaces every field. A control update carries the
// version and the requirement links on top, so it has a schema of its own (controlUpdateSchema).
const (
	controlCreateSchema   = "ComplianceControlCreateRequest"
	assetRequestSchema    = "ComplianceAssetRequest"
	riskRequestSchema     = "ComplianceRiskRequest"
	evidenceRequestSchema = "ComplianceEvidenceRequest"
)

// FieldSource lists the fields a create or update command accepts from the API document.
type FieldSource func(doc *apidocs.Doc) ([]apidocs.Field, error)

func schemaFields(schema string) FieldSource {
	return func(doc *apidocs.Doc) ([]apidocs.Field, error) {
		return doc.Fields(schema)
	}
}

// The fields of each record, in the order of the backend record. Asset, risk and evidence create
// and update take the same body, so one source serves both.
var (
	ControlCreateFields = schemaFields(controlCreateSchema)
	AssetFields         = schemaFields(assetRequestSchema)
	RiskFields          = schemaFields(riskRequestSchema)
	EvidenceFields      = schemaFields(evidenceRequestSchema)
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
		heading += " give only the ones to change."
	}
	return heading + "\n\n" + apidocs.Template(fields, markRequired)
}

// checkedFields reads the fields of source from the API and refuses a given key it does not know,
// before the record is read.
func checkedFields(c *client.Client, source FieldSource, given map[string]json.RawMessage) ([]apidocs.Field, error) {
	fields, err := LoadFields(c, source)
	if err != nil {
		return nil, err
	}
	if err := apidocs.CheckKeys(given, fields); err != nil {
		return nil, err
	}
	return fields, nil
}
