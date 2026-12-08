package compliance

import (
	"encoding/json"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// applicabilitySchema is the body of PUT /kazan/compliance/requirements/{id}/applicability.
const applicabilitySchema = "ComplianceApplicabilityUpdateRequest"

// ApplicabilityFields are the fields of the applicability request, in the order of the backend record.
func ApplicabilityFields(doc *apidocs.Doc) ([]apidocs.Field, error) {
	return doc.Fields(applicabilitySchema)
}

// LoadApplicabilityFields reads the fields of the applicability request from the API, through c; a
// failure is a FieldListError.
func LoadApplicabilityFields(c *client.Client) ([]apidocs.Field, error) {
	doc, err := apidocs.FetchDoc(c)
	if err != nil {
		return nil, err
	}
	fields, err := ApplicabilityFields(doc)
	if err != nil {
		return nil, apidocs.FieldListError(c.BaseURL, err)
	}
	return fields, nil
}

// ApplicabilityFieldSection is the help section that lists the applicability fields from the API,
// through c, as a template. Without the API it gives the reason instead, so that help still prints.
func ApplicabilityFieldSection(c *client.Client) string {
	fields, err := LoadApplicabilityFields(c)
	if err != nil {
		return fmt.Sprintf("Fields unavailable: %v.", err)
	}
	heading := fmt.Sprintf("Fields, from %s%s:", strings.TrimRight(c.BaseURL, "/"), apidocs.Path)
	return heading + "\n\n" + apidocs.Template(fields, true)
}

// SetApplicability checks the keys of obj against fields, resolves the requirement ref names
// (narrowed to frameworkKey when set) and sends body, the text obj was parsed from, as it is. The API
// alone judges the values, so a justification reaches it whether the requirement applies or not, and
// an exclusion without one gets the API's own refusal. It returns the recomputed requirement.
func SetApplicability(c *client.Client, fields []apidocs.Field, ref, frameworkKey string, body json.RawMessage,
	obj map[string]json.RawMessage) (client.ComplianceRequirementDetail, error) {
	if err := CheckRequirementRef(ref); err != nil {
		return client.ComplianceRequirementDetail{}, err
	}
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.ComplianceRequirementDetail{}, err
	}
	r, err := ResolveRequirement(c, ref, frameworkKey)
	if err != nil {
		return client.ComplianceRequirementDetail{}, err
	}
	return c.SetComplianceRequirementApplicability(r.ID, body)
}
