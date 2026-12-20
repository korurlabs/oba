package ticket

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"slices"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
)

// The request schemas a ticket object is checked against: the body of the create and of the
// update, and the drill nested in either under keyDrill.
const (
	CreateSchema = "TicketCreateRequest"
	UpdateSchema = "TicketUpdateRequest"
	drillSchema  = "TicketDrillRequest"
	keyDrill     = "drill"
)

// ReadObject reads the one JSON object of a ticket create or update from in. A terminal on stdin
// means nothing was piped in, so it fails at once instead of waiting for typed input; command is
// the command path whose help shows the input forms.
func ReadObject(in io.Reader, isTerminal bool, command string) (map[string]json.RawMessage, error) {
	if isTerminal {
		return nil, fmt.Errorf("no JSON on stdin; pass one JSON object, as '%s --help' shows", command)
	}
	return terminal.ReadStdinObject(in)
}

// InputFields are the fields of a ticket request and of the drill inside it, read from the live
// API document, so that a key the API does not know is refused before anything is sent instead
// of being dropped by the API.
type InputFields struct {
	Body  []apidocs.Field
	Drill []apidocs.Field
}

// LoadInputFields reads the fields of schema and of the drill from the API through c; a failure
// is a FieldListError.
func LoadInputFields(c *client.Client, schema string) (InputFields, error) {
	doc, err := apidocs.FetchDoc(c)
	if err != nil {
		return InputFields{}, err
	}
	fields, err := inputFields(doc, schema)
	if err != nil {
		return InputFields{}, apidocs.FieldListError(c.BaseURL, err)
	}
	return fields, nil
}

func inputFields(doc *apidocs.Doc, schema string) (InputFields, error) {
	body, err := doc.Fields(schema)
	if err != nil {
		return InputFields{}, err
	}
	drill, err := doc.Fields(drillSchema)
	if err != nil {
		return InputFields{}, err
	}
	return InputFields{Body: body, Drill: drill}, nil
}

// CheckKeys refuses an unknown key of obj, and of the drill object in it, with the closest field
// name as a suggestion. A drill that is null or not an object is left to the typed decode and the
// API to judge.
func (f InputFields) CheckKeys(obj map[string]json.RawMessage) error {
	if err := apidocs.CheckKeys(obj, f.Body); err != nil {
		return err
	}
	drill, ok := nestedObject(obj, keyDrill)
	if !ok {
		return nil
	}
	if err := apidocs.CheckKeys(drill, f.Drill); err != nil {
		return fmt.Errorf("%s: %w", keyDrill, err)
	}
	return nil
}

// nestedObject is the members of the object under key, and false when key is absent, null or not
// an object.
func nestedObject(obj map[string]json.RawMessage, key string) (map[string]json.RawMessage, bool) {
	raw, ok := obj[key]
	if !ok {
		return nil, false
	}
	var members map[string]json.RawMessage
	if json.Unmarshal(raw, &members) != nil || members == nil {
		return nil, false
	}
	return members, true
}

// FieldSection is the help section that lists the fields of schema and of a drill from the API,
// through c, as templates. Without the API it gives the reason instead, so that help still
// prints.
func FieldSection(c *client.Client, schema string, markRequired bool) string {
	fields, err := LoadInputFields(c, schema)
	if err != nil {
		return fmt.Sprintf("Fields unavailable: %v.", err)
	}
	heading := fmt.Sprintf("Fields, from %s%s:", strings.TrimRight(c.BaseURL, "/"), apidocs.Path)
	if !markRequired {
		heading += " give only the ones to change; null clears an optional field."
	}
	return heading + "\n\n" + apidocs.Template(fields.Body, markRequired) +
		"\n\nThe drill of a DRILL ticket, under \"drill\":\n\n" + apidocs.Template(fields.Drill, markRequired)
}

// Links are the flags that name another record by key, name or e-mail, which the command
// resolves to the id the API takes. A nil field was not given. Each excludes the JSON key it
// fills, so that one run never says the same link twice.
type Links struct {
	Assignee      *string
	Reviewer      *string
	Milestone     *string
	Control       *string
	Vulnerability *string
	Playbook      *string
	Runbook       *string
	Parent        *string
	Sprint        *string
}

// linkTarget is one link flag and the JSON keys it fills: top-level keys, and keys of the drill.
type linkTarget struct {
	flag, what string
	value      *string
	keys       []string
	drillKeys  []string
}

func (l Links) targets() []linkTarget {
	return []linkTarget{
		{flag: "assignee", what: "assignees", value: l.Assignee, keys: []string{"assigneeIds"}},
		{flag: "reviewer", what: "reviewers", value: l.Reviewer, keys: []string{"reviewerIds"}},
		{flag: "milestone", what: "milestone", value: l.Milestone, keys: []string{"milestoneId"}},
		{flag: "control", what: "control", value: l.Control, keys: []string{"controlId"}},
		{flag: "vulnerability", what: "vulnerability", value: l.Vulnerability, keys: []string{"vulnerabilityId"}},
		// The ticket type decides whether the playbook is the incident's own or the drill's.
		{flag: "playbook", what: "playbook", value: l.Playbook, keys: []string{"playbookId"}, drillKeys: []string{"playbookId"}},
		{flag: "runbook", what: "runbook", value: l.Runbook, drillKeys: []string{"runbookId"}},
		{flag: "parent", what: "parent", value: l.Parent, keys: []string{"parentTicketId"}},
		{flag: "sprint", what: "sprint", value: l.Sprint, keys: []string{"sprintId"}},
	}
}

// Check refuses, before any call, a link flag given empty and a link flag whose JSON key obj
// gives too. An empty flag is refused rather than taken as a detach, so that an unset variable in
// a script cannot remove a link by accident: null under the key clears it.
func (l Links) Check(obj map[string]json.RawMessage) error {
	drill, _ := nestedObject(obj, keyDrill)
	for _, t := range l.targets() {
		if t.value == nil {
			continue
		}
		if strings.TrimSpace(*t.value) == "" {
			return emptyLink(t)
		}
		for _, key := range t.keys {
			if _, ok := obj[key]; ok {
				return fmt.Errorf("give the %s either as --%s or as %s, not both", t.what, t.flag, key)
			}
		}
		for _, key := range t.drillKeys {
			if _, ok := drill[key]; ok {
				return fmt.Errorf("give the %s either as --%s or as %s.%s, not both", t.what, t.flag, keyDrill, key)
			}
		}
	}
	return nil
}

func emptyLink(t linkTarget) error {
	var key string
	if len(t.keys) > 0 {
		key = t.keys[0]
	} else {
		key = keyDrill + "." + t.drillKeys[0]
	}
	return fmt.Errorf("--%s is empty; give a value, or clear the %s with \"%s\": null", t.flag, t.what, key)
}

// Checked is the part of a ticket object that the checks before any call read. Every value still
// goes to the API as given; this decode only lets the checks compare them.
type Checked struct {
	Title          *string                    `json:"title"`
	Type           *string                    `json:"type"`
	Priority       *string                    `json:"priority"`
	Status         *string                    `json:"status"`
	MissionRank    *string                    `json:"missionRank"`
	SprintID       *string                    `json:"sprintId"`
	ParentTicketID *string                    `json:"parentTicketId"`
	Drill          *client.TicketDrillRequest `json:"drill"`
}

// DecodeChecked decodes the checked keys of obj. A value of the wrong JSON type is refused with
// its key, before the API answers it with a generic 400.
func DecodeChecked(obj map[string]json.RawMessage) (Checked, error) {
	var checked Checked
	if err := decodeObject(obj, &checked); err != nil {
		return Checked{}, err
	}
	return checked, nil
}

// decodeObject decodes obj into target, refusing a value of the wrong JSON type with its key.
// Its keys must have been checked first, since encoding/json matches a key case-insensitively.
func decodeObject(obj map[string]json.RawMessage, target any) error {
	// A map of raw messages always encodes, so the error is not read.
	data, _ := json.Marshal(obj)
	if err := json.Unmarshal(data, target); err != nil {
		var typeErr *json.UnmarshalTypeError
		if errors.As(err, &typeErr) {
			return fmt.Errorf("%q holds a JSON %s; give a %s", typeErr.Field, typeErr.Value, typeErr.Type)
		}
		return err
	}
	return nil
}

// keyValue refuses a value of key that is not exactly one of allowed: the value goes to the API
// as read, so it must be in the API's spelling.
func keyValue(key, value string, allowed []string) error {
	if slices.Contains(allowed, value) {
		return nil
	}
	return fmt.Errorf("invalid %q value %q: allowed values are %s", key, value, strings.Join(allowed, ", "))
}

// updateBody builds the PUT body of a ticket update: every field of the live update schema with
// its value in the detail as read, and the given keys laid over it, null included. The keys of a
// given drill object are laid over the stored drill the same way, and a given null drill drops
// it. The API replaces every field on update, so a field the detail does not carry and that was
// not given is refused: sending it empty would clear it without the user asking. Building the
// body from the live schema, not from a fixed list, means a field the API adds later is kept or
// refused, never silently cleared.
func updateBody(d client.TicketDetail, given map[string]json.RawMessage, fields InputFields) (map[string]json.RawMessage, error) {
	stored := keptValues(d)
	body := make(map[string]json.RawMessage, len(fields.Body))
	for _, field := range fields.Body {
		if field.Name == keyDrill {
			drill, err := drillBody(stored[keyDrill], given, fields.Drill)
			if err != nil {
				return nil, err
			}
			body[keyDrill] = drill
			continue
		}
		if value, ok := given[field.Name]; ok {
			body[field.Name] = value
			continue
		}
		value, ok := stored[field.Name]
		if !ok {
			return nil, fmt.Errorf("cannot keep field %q: the ticket as read has no such field; give its value", field.Name)
		}
		body[field.Name] = value
	}
	return body, nil
}

// keptValues is the ticket as read under the names of the update request. Most fields carry the
// same name and shape in both; links, people and labels are read as summaries and go back as
// their ids.
func keptValues(d client.TicketDetail) map[string]json.RawMessage {
	values := make(map[string]json.RawMessage, len(d.Values)+7)
	for name, value := range d.Values {
		values[name] = value
	}
	var projectID, milestoneID, controlID, vulnerabilityID *string
	if d.Project != nil {
		projectID = &d.Project.ID
	}
	if d.Milestone != nil {
		milestoneID = &d.Milestone.ID
	}
	if d.Control != nil {
		controlID = &d.Control.ID
	}
	if d.Vulnerability != nil {
		vulnerabilityID = &d.Vulnerability.ID
	}
	values["projectId"] = rawJSON(projectID)
	values["milestoneId"] = rawJSON(milestoneID)
	values["controlId"] = rawJSON(controlID)
	values["vulnerabilityId"] = rawJSON(vulnerabilityID)
	values["assigneeIds"] = rawJSON(personIDs(d.Assignees))
	values["reviewerIds"] = rawJSON(personIDs(d.Reviewers))
	labelIDs := make([]string, 0, len(d.Labels))
	for _, label := range d.Labels {
		labelIDs = append(labelIDs, label.ID)
	}
	values["labelIds"] = rawJSON(labelIDs)
	return values
}

// drillBody is the drill of the update body. A given null or non-object drill goes as given, the
// latter for the API to refuse. Otherwise every drill field comes from the stored drill with the
// given drill keys laid over it; a ticket without a stored drill sends only the given keys, since
// a new drill has nothing to keep. A stored drill that lacks a drill field not given is refused,
// as on the top level.
func drillBody(stored json.RawMessage, given map[string]json.RawMessage, fields []apidocs.Field) (json.RawMessage, error) {
	givenDrill, isGiven := given[keyDrill]
	var givenKeys map[string]json.RawMessage
	if isGiven && json.Unmarshal(givenDrill, &givenKeys) != nil {
		return givenDrill, nil
	}
	if isGiven && givenKeys == nil {
		return givenDrill, nil
	}
	var storedKeys map[string]json.RawMessage
	if len(stored) > 0 {
		if err := json.Unmarshal(stored, &storedKeys); err != nil {
			return nil, fmt.Errorf("read the stored drill: %w", err)
		}
	}
	if storedKeys == nil && !isGiven {
		return json.RawMessage("null"), nil
	}
	drill := make(map[string]json.RawMessage, len(fields))
	for _, field := range fields {
		if value, ok := givenKeys[field.Name]; ok {
			drill[field.Name] = value
			continue
		}
		if storedKeys == nil {
			continue
		}
		value, ok := storedKeys[field.Name]
		if !ok {
			return nil, fmt.Errorf("cannot keep field %q: the ticket as read has no such field; give its value", keyDrill+"."+field.Name)
		}
		drill[field.Name] = value
	}
	return rawJSON(drill), nil
}

// rawJSON encodes a value built here from strings, lists and raw messages, which always encodes,
// so the error is not read.
func rawJSON(v any) json.RawMessage {
	data, _ := json.Marshal(v)
	return data
}

// personIDs is the user ids of people, never nil, since the API takes [] for none.
func personIDs(people []client.TicketPerson) []string {
	ids := make([]string, 0, len(people))
	for _, p := range people {
		ids = append(ids, p.UserID)
	}
	return ids
}
