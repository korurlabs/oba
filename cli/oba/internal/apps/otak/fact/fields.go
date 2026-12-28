package fact

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// LoadFields reads the fields of a proposal from the API, through c; a failure is a FieldListError.
func LoadFields(c *client.Client) ([]apidocs.Field, error) {
	doc, err := apidocs.FetchDoc(c)
	if err != nil {
		return nil, err
	}
	fields, err := doc.Fields("FactCreateRequest")
	if err != nil {
		return nil, apidocs.FieldListError(c.BaseURL, err)
	}
	return fields, nil
}

// FieldSection is the help section that lists the fields of a proposal from the API, through c.
// Without the API it gives the reason instead, so that help still prints.
func FieldSection(c *client.Client) string {
	fields, err := LoadFields(c)
	if err != nil {
		return fmt.Sprintf("Fields unavailable: %v.", err)
	}
	return fmt.Sprintf("Fields, from %s%s:\n\n%s", strings.TrimRight(c.BaseURL, "/"), apidocs.Path, apidocs.Template(fields, true))
}
