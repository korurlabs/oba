package compliance

import (
	"errors"
	"fmt"
	"net/http"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// errNoControl refuses a command that names no control. A picker is not offered: the command must
// run the same way in a script and on a terminal.
var errNoControl = errors.New("control key, name or id is required")

// ResolveControl finds the list row of the control arg names: a key, such as KCTL-07, through the
// exact key filter of the control list; an id or a name among all the controls of the organization.
// The row has no version and no requirement links, so a write starts from ResolveControlDetail
// instead. The read stays out of --json.
func ResolveControl(c *client.Client, arg string) (client.ComplianceControlListItem, error) {
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return client.ComplianceControlListItem{}, errNoControl
	}
	if isDigits(arg) {
		return client.ComplianceControlListItem{}, numberNotKey(arg)
	}
	lookup := c.Unrecorded()
	if key, ok := controlKey(arg); ok {
		controls, err := lookup.ListComplianceControls(client.ComplianceControlQuery{Key: key})
		if err != nil {
			return client.ComplianceControlListItem{}, err
		}
		return matchKey(controls, key)
	}
	controls, err := lookup.ListComplianceControls(client.ComplianceControlQuery{})
	if err != nil {
		return client.ComplianceControlListItem{}, err
	}
	return matchControl(controls, arg)
}

// ResolveControlByKeyOrID finds the control arg names by its key, through the exact key filter, or
// by its id, never by its name: a write that links a control must not land on a near match. The
// read stays out of --json.
func ResolveControlByKeyOrID(c *client.Client, arg string) (client.ComplianceControlListItem, error) {
	arg = strings.TrimSpace(arg)
	if _, ok := controlKey(arg); !ok && !userinput.IsID(arg) && arg != "" && !isDigits(arg) {
		return client.ComplianceControlListItem{}, fmt.Errorf("%q is not a control key, such as KCTL-07, nor an id", guardrail.OneLine(arg))
	}
	return ResolveControl(c, arg)
}

// ResolveControlDetail reads the control arg names with its version and requirement ids, which every
// write of the control sends back. An id is read directly; a key or a name is first resolved to the
// id through the control list, as ResolveControl does. The reads stay out of --json.
func ResolveControlDetail(c *client.Client, arg string) (client.ComplianceControlDetail, error) {
	arg = strings.TrimSpace(arg)
	id := arg
	if !userinput.IsID(arg) {
		row, err := ResolveControl(c, arg)
		if err != nil {
			return client.ComplianceControlDetail{}, err
		}
		id = row.ID
	}
	return c.Unrecorded().GetComplianceControl(id)
}

// matchKey picks the control with key from the answer of the key filter. Only a control whose key
// equals key, case ignored, counts. None exits 2 with the API's not-found code, as a missing
// control does elsewhere; more than one is refused as ambiguous with their ids, since the API
// guarantees one at most and a guess could change the wrong control.
func matchKey(controls []client.ComplianceControlListItem, key string) (client.ComplianceControlListItem, error) {
	var matches []client.ComplianceControlListItem
	for _, ch := range controls {
		if strings.EqualFold(ch.Key, key) {
			matches = append(matches, ch)
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		msg := fmt.Sprintf("control %s not found in this organization", key)
		if unpadded(key) {
			i := strings.LastIndexByte(key, '-') + 1
			msg += fmt.Sprintf("; keys have at least two digits, such as %s0%s", key[:i], key[i:])
		}
		return client.ComplianceControlListItem{}, &client.APIError{
			Status:  http.StatusNotFound,
			Code:    client.CodeComplianceControlNotFound,
			Message: msg,
		}
	default:
		lines := make([]string, len(matches))
		for i, ch := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", ch.ID, guardrail.OneLine(ch.Name))
		}
		return client.ComplianceControlListItem{}, fmt.Errorf("%d controls have key %s, so it is ambiguous; pass the control id instead:\n%s",
			len(matches), key, strings.Join(lines, "\n"))
	}
}

// matchControl picks the control arg names: an id; else the control with exactly that name; else the
// one whose name matches with case ignored. An id that is not listed belongs to no control of this
// organization and exits 2, as the API's 404 would. Several case-ignored matches are refused with
// their ids, since only the id tells them apart.
func matchControl(controls []client.ComplianceControlListItem, arg string) (client.ComplianceControlListItem, error) {
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return client.ComplianceControlListItem{}, errNoControl
	}
	if userinput.IsID(arg) {
		for _, ch := range controls {
			if strings.EqualFold(ch.ID, arg) {
				return ch, nil
			}
		}
		return client.ComplianceControlListItem{}, &client.APIError{
			Status:  http.StatusNotFound,
			Message: fmt.Sprintf("control %s not found in this organization", arg),
		}
	}
	for _, ch := range controls {
		if ch.Name == arg {
			return ch, nil
		}
	}
	var matches []client.ComplianceControlListItem
	for _, ch := range controls {
		if strings.EqualFold(ch.Name, arg) {
			matches = append(matches, ch)
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		if len(controls) == 0 {
			return client.ComplianceControlListItem{}, fmt.Errorf("control %q not found: the organization has no controls", arg)
		}
		names := make([]string, len(controls))
		for i, ch := range controls {
			names[i] = guardrail.OneLine(ch.Name)
		}
		return client.ComplianceControlListItem{}, fmt.Errorf("control %q not found. Available controls: %s", arg, strings.Join(names, ", "))
	default:
		lines := make([]string, len(matches))
		for i, ch := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", ch.ID, guardrail.OneLine(ch.Name))
		}
		return client.ComplianceControlListItem{}, fmt.Errorf("%d controls are named %q; pass the control id instead:\n%s",
			len(matches), arg, strings.Join(lines, "\n"))
	}
}
