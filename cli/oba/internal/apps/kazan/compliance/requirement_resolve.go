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

var errNoRequirement = errors.New("requirement is required: its code (A.8.13), key (ISO27001:2022/A.8.13) or id")

// CheckRequirementRef refuses an empty requirement reference before stdin is read or any call is made.
func CheckRequirementRef(ref string) error {
	if strings.TrimSpace(ref) == "" {
		return errNoRequirement
	}
	return nil
}

// ResolveRequirement finds the requirement arg names: its id, its key (ISO27001:2022/A.8.13) or its
// code (A.8.13). A key is looked up through the list's exact key filter. The list has no id or code
// filter, and its search matches in part, so for an id or a code the small unpaged list is read
// whole. Either read is narrowed to frameworkKey through the exact frameworkKey filter when one is
// given, and matched locally in that order: an id, else a key, else a code, each equal with case
// ignored and never in part, so A.8.1 never finds A.8.13. The read stays out of --json.
func ResolveRequirement(c *client.Client, arg, frameworkKey string) (client.ComplianceRequirementListItem, error) {
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return client.ComplianceRequirementListItem{}, errNoRequirement
	}
	q := client.ComplianceRequirementQuery{FrameworkKey: strings.TrimSpace(frameworkKey)}
	if isRequirementKey(arg) {
		q.Key = arg
	}
	requirements, err := c.Unrecorded().ListComplianceRequirements(q)
	if err != nil {
		return client.ComplianceRequirementListItem{}, err
	}
	return matchRequirement(requirements, arg)
}

// isRequirementKey reports whether arg names a requirement by its key: it is no id and holds the
// slash between the framework key and the code.
func isRequirementKey(arg string) bool {
	return !userinput.IsID(arg) && strings.Contains(arg, "/")
}

// matchRequirement picks the requirement arg names: an id, else a key (it has a slash), else a code.
// None exits 2 as the API's not found would. A code found in several frameworks is refused with the
// candidates' ids and keys, so that the id, the key or --framework picks one.
func matchRequirement(requirements []client.ComplianceRequirementListItem, arg string) (client.ComplianceRequirementListItem, error) {
	var matches []client.ComplianceRequirementListItem
	what := "code"
	switch {
	case userinput.IsID(arg):
		what = "id"
		for _, r := range requirements {
			if strings.EqualFold(r.ID, arg) {
				matches = append(matches, r)
			}
		}
	case isRequirementKey(arg):
		what = "key"
		for _, r := range requirements {
			if strings.EqualFold(r.Key, arg) {
				matches = append(matches, r)
			}
		}
	default:
		for _, r := range requirements {
			if strings.EqualFold(r.Code, arg) {
				matches = append(matches, r)
			}
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		return client.ComplianceRequirementListItem{}, &client.APIError{
			Status:  http.StatusNotFound,
			Code:    client.CodeComplianceRequirementNotFound,
			Message: fmt.Sprintf("requirement %s not found", guardrail.OneLine(arg)),
		}
	default:
		lines := make([]string, len(matches))
		for i, r := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", r.ID, guardrail.OneLine(r.Key))
		}
		return client.ComplianceRequirementListItem{}, fmt.Errorf("%d requirements have %s %s, so it is ambiguous; pass the id, "+
			"the key or --framework instead:\n%s", len(matches), what, guardrail.OneLine(arg), strings.Join(lines, "\n"))
	}
}
