package ticket

import (
	"encoding/json"
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// UpdateInput is a ticket update: the one JSON object read from stdin, whose keys are the API's
// and hold only the fields to change, and the link flags that fill some of its ids.
type UpdateInput struct {
	Object map[string]json.RawMessage
	Links  Links
}

// ErrUpdatePlacement refuses --sprint or --backlog on ticket update: the update cannot change a
// ticket's sprint or backlog.
var ErrUpdatePlacement = errors.New("ticket update cannot change the sprint or backlog: use 'oba kazan ticket move KEY --sprint NAME' or '--backlog'")

// keyStatus is the one field that changes alone through the status endpoint, which takes no
// version, so that a status change never fails on an unrelated edit saved meanwhile.
const keyStatus = "status"

// PreparedUpdate is an update whose object and flags were checked before any call.
type PreparedUpdate struct {
	in      UpdateInput
	fields  InputFields
	checked Checked
}

// PrepareUpdate checks the keys of the object against fields, the link flags, the types and enum
// values of the given keys and the playbook and runbook references, and refuses an update that
// gives nothing, all before any call.
func PrepareUpdate(fields InputFields, in UpdateInput) (PreparedUpdate, error) {
	if len(in.Object) == 0 && in.Links == (Links{}) {
		return PreparedUpdate{}, terminal.ErrNothingToUpdate
	}
	if err := fields.CheckKeys(in.Object); err != nil {
		return PreparedUpdate{}, err
	}
	if err := in.Links.Check(in.Object); err != nil {
		return PreparedUpdate{}, err
	}
	checked, err := DecodeChecked(in.Object)
	if err != nil {
		return PreparedUpdate{}, err
	}
	enums := []struct {
		key     string
		value   *string
		allowed []string
	}{
		{"title", checked.Title, nil}, {"type", checked.Type, Types}, {"priority", checked.Priority, Priorities},
		{keyStatus, checked.Status, Statuses}, {"missionRank", checked.MissionRank, MissionRanks},
	}
	for _, e := range enums {
		if _, given := in.Object[e.key]; given && e.value == nil {
			return PreparedUpdate{}, fmt.Errorf("%q cannot be cleared; give its new value", e.key)
		}
		if e.value == nil || e.allowed == nil {
			continue
		}
		if e.key == "type" && *e.value == typeTaskRetired {
			return PreparedUpdate{}, errRetiredType
		}
		if err := keyValue(e.key, *e.value, e.allowed); err != nil {
			return PreparedUpdate{}, err
		}
	}
	if in.Links.Playbook != nil {
		if err := checkPlaybookRef(*in.Links.Playbook); err != nil {
			return PreparedUpdate{}, err
		}
	}
	if in.Links.Runbook != nil && !userinput.IsID(strings.TrimSpace(*in.Links.Runbook)) {
		if _, err := client.ParseRunbookKey(*in.Links.Runbook); err != nil {
			return PreparedUpdate{}, fmt.Errorf("--runbook: %w", err)
		}
	}
	return PreparedUpdate{in: in, fields: fields, checked: checked}, nil
}

// statusOnly reports whether the update changes the status alone.
func (p PreparedUpdate) statusOnly() bool {
	_, ok := p.in.Object[keyStatus]
	return ok && len(p.in.Object) == 1 && p.in.Links == (Links{})
}
