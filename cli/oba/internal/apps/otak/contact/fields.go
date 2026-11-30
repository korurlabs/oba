package contact

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// FieldSource lists the fields a command accepts from the API document.
type FieldSource func(doc *apidocs.Doc) ([]apidocs.Field, error)

// CreateFields are the fields of the create schema, in the order of the backend record.
func CreateFields(doc *apidocs.Doc) ([]apidocs.Field, error) {
	return doc.Fields(createSchema)
}

// UpdateFields are the fields of the update schema, which has no sourceUrl: the API keeps the
// stored one.
func UpdateFields(doc *apidocs.Doc) ([]apidocs.Field, error) {
	return doc.Fields(updateSchema)
}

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

// FieldSection is the help section that lists the fields of the API, read through c, as a template.
// Without the API it gives the reason instead, so that help still prints.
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
