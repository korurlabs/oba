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
var errNoControl = errors.New("control name or id is required")

// ResolveControl finds the control arg names among the controls of the organization. The list read is
// a lookup and stays out of --json.
func ResolveControl(c *client.Client, arg string) (client.ComplianceControl, error) {
	if strings.TrimSpace(arg) == "" {
		return client.ComplianceControl{}, errNoControl
	}
	controls, err := c.Unrecorded().ListComplianceControls("")
	if err != nil {
		return client.ComplianceControl{}, err
	}
	return matchControl(controls, arg)
}

// matchControl picks the control arg names: an id; else the control with exactly that name; else the
// one whose name matches with case ignored. An id that is not listed belongs to no control of this
// organization and exits 2, as the API's 404 would. Several case-ignored matches are refused with
// their ids, since only the id tells them apart.
func matchControl(controls []client.ComplianceControl, arg string) (client.ComplianceControl, error) {
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return client.ComplianceControl{}, errNoControl
	}
	if userinput.IsID(arg) {
		for _, ch := range controls {
			if strings.EqualFold(ch.ID, arg) {
				return ch, nil
			}
		}
		return client.ComplianceControl{}, &client.APIError{
			Status:  http.StatusNotFound,
			Message: fmt.Sprintf("control %s not found in this organization", arg),
		}
	}
	for _, ch := range controls {
		if ch.Name == arg {
			return ch, nil
		}
	}
	var matches []client.ComplianceControl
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
			return client.ComplianceControl{}, fmt.Errorf("control %q not found: the organization has no controls", arg)
		}
		names := make([]string, len(controls))
		for i, ch := range controls {
			names[i] = guardrail.OneLine(ch.Name)
		}
		return client.ComplianceControl{}, fmt.Errorf("control %q not found. Available controls: %s", arg, strings.Join(names, ", "))
	default:
		lines := make([]string, len(matches))
		for i, ch := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", ch.ID, guardrail.OneLine(ch.Name))
		}
		return client.ComplianceControl{}, fmt.Errorf("%d controls are named %q; pass the control id instead:\n%s",
			len(matches), arg, strings.Join(lines, "\n"))
	}
}
