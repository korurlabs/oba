package playbook

import (
	"encoding/json"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// The request schemas of POST and PUT /kazan/playbooks, and of one step inside them.
const (
	createSchema = "PlaybookCreateRequest"
	updateSchema = "PlaybookUpdateRequest"
	stepSchema   = "PlaybookStepRequest"
	fieldSteps   = "steps"
	// fieldStepID is the id of a stored step, which the detail carries and the requests do not take:
	// an update replaces the steps as a whole. It is accepted in a step and left out of the body, so
	// that the steps of 'get --json' can be edited and piped back.
	fieldStepID = "id"
)

// requestFields are the fields of schema and of one step, read from the live API document.
type requestFields struct {
	body []apidocs.Field
	step []apidocs.Field
}

// loadFields reads the fields of schema and of a step from the API through c; a failure is a
// FieldListError.
func loadFields(c *client.Client, schema string) (requestFields, error) {
	doc, err := apidocs.FetchDoc(c)
	if err != nil {
		return requestFields{}, err
	}
	body, err := doc.Fields(schema)
	if err != nil {
		return requestFields{}, apidocs.FieldListError(c.BaseURL, err)
	}
	step, err := doc.Fields(stepSchema)
	if err != nil {
		return requestFields{}, apidocs.FieldListError(c.BaseURL, err)
	}
	return requestFields{body: body, step: step}, nil
}

// checkKeys refuses an unknown key of obj and an unknown key of any step object in it, so that a
// typo such as "expectedOutput" fails before anything is sent instead of being dropped by the
// API. A step's id, as the detail carries it, is accepted. A steps value that is not an array of objects is left to the API to judge.
func (f requestFields) checkKeys(obj map[string]json.RawMessage) error {
	if err := apidocs.CheckKeys(obj, f.body); err != nil {
		return err
	}
	raw, ok := obj[fieldSteps]
	if !ok {
		return nil
	}
	var steps []json.RawMessage
	if json.Unmarshal(raw, &steps) != nil {
		return nil
	}
	for i, step := range steps {
		var members map[string]json.RawMessage
		if json.Unmarshal(step, &members) != nil {
			continue
		}
		delete(members, fieldStepID)
		if err := apidocs.CheckKeys(members, f.step); err != nil {
			return fmt.Errorf("step %d: %w", i+1, err)
		}
	}
	return nil
}

// fieldSection is the help section that lists the fields of schema and of a step from the API,
// through c, as templates. Without the API it gives the reason instead, so that help still
// prints.
func fieldSection(c *client.Client, schema string, markRequired bool) string {
	fields, err := loadFields(c, schema)
	if err != nil {
		return fmt.Sprintf("Fields unavailable: %v.", err)
	}
	heading := fmt.Sprintf("Fields, from %s%s:", strings.TrimRight(c.BaseURL, "/"), apidocs.Path)
	if !markRequired {
		heading += " give only the ones to change; steps, when given, is the whole new list."
	}
	return heading + "\n\n" + apidocs.Template(fields.body, markRequired) +
		"\n\nEach step:\n\n" + apidocs.Template(fields.step, true)
}

// withoutStepIDs is a steps value without the id of each step, so that the steps of the detail
// compare equal to the same steps given without ids and go back in the shape the request takes. A
// value that is not an array of objects is returned as it is, for the API to judge.
func withoutStepIDs(raw json.RawMessage) json.RawMessage {
	var steps []map[string]json.RawMessage
	if json.Unmarshal(raw, &steps) != nil {
		return raw
	}
	found := false
	for _, step := range steps {
		if _, ok := step[fieldStepID]; ok {
			delete(step, fieldStepID)
			found = true
		}
	}
	if !found {
		return raw
	}
	stripped, err := json.Marshal(steps)
	if err != nil {
		return raw
	}
	return stripped
}
