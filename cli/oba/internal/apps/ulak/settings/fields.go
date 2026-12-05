package settings

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// LoadFields reads the fields of the update schema of app from the API, through c; a failure is
// a FieldListError.
func LoadFields(c *client.Client, app App) ([]apidocs.Field, error) {
	doc, err := apidocs.FetchDoc(c)
	if err != nil {
		return nil, err
	}
	fields, err := doc.Fields(app.UpdateSchema)
	if err != nil {
		return nil, apidocs.FieldListError(c.BaseURL, err)
	}
	return fields, nil
}

// FieldSection is the help section that lists, for each supported app, the fields of its update
// schema from the API, through c, as a template. Without the API it gives the reason instead, so
// that help still prints.
func FieldSection(c *client.Client) string {
	sections := make([]string, 0, len(supportedApps))
	for _, app := range supportedApps {
		fields, err := LoadFields(c, app)
		if err != nil {
			sections = append(sections, fmt.Sprintf("Fields of %s unavailable: %v.", app.Name, err))
			continue
		}
		heading := fmt.Sprintf("Fields of %s, from %s%s: give only the ones to change.", app.Name, strings.TrimRight(c.BaseURL, "/"), apidocs.Path)
		sections = append(sections, heading+"\n\n"+apidocs.Template(fields, false))
	}
	return strings.Join(sections, "\n\n")
}
