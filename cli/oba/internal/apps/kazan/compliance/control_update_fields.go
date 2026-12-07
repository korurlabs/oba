package compliance

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// controlUpdateSchema is the body of PUT /kazan/compliance/controls/{id}, which replaces every
// field and carries the version the change is based on.
const controlUpdateSchema = "ComplianceControlUpdateRequest"

// LoadControlUpdateFields reads the fields of the control update request from the API, through c;
// a failure is a FieldListError.
func LoadControlUpdateFields(c *client.Client) ([]apidocs.Field, error) {
	doc, err := apidocs.FetchDoc(c)
	if err != nil {
		return nil, err
	}
	fields, err := doc.Fields(controlUpdateSchema)
	if err != nil {
		return nil, apidocs.FieldListError(c.BaseURL, err)
	}
	return fields, nil
}

// ControlUpdateFieldSection is the help section that lists the fields of the control update
// request from the API, through c, as a template. Without the API it gives the reason instead, so
// that help still prints.
func ControlUpdateFieldSection(c *client.Client) string {
	fields, err := LoadControlUpdateFields(c)
	if err != nil {
		return fmt.Sprintf("Fields unavailable: %v.", err)
	}
	heading := fmt.Sprintf("Fields, from %s%s: give version and the ones to change.", strings.TrimRight(c.BaseURL, "/"), apidocs.Path)
	return heading + "\n\n" + apidocs.Template(fields, false)
}
