package compliance

import (
	"errors"
	"fmt"
	"net/http"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// DefaultFrameworkKey is the framework a mapping file is imported into unless --framework names
// another.
const DefaultFrameworkKey = "ISO27001:2022"

// LoadMapping reads the organization's controls and the requirements of every framework once each,
// out of --json, and validates rows against them. Every framework is read, so that the existence of
// frameworkKey is checked on the same read. A framework with no requirements is refused as not found
// (exit 2).
func LoadMapping(c *client.Client, rows []MappingRow, frameworkKey string) (MappingPlan, error) {
	frameworkKey = strings.TrimSpace(frameworkKey)
	if frameworkKey == "" {
		return MappingPlan{}, errors.New("--framework cannot be empty")
	}
	lookup := c.Unrecorded()
	requirements, err := lookup.ListComplianceRequirements(client.ComplianceRequirementQuery{})
	if err != nil {
		return MappingPlan{}, err
	}
	if !hasFramework(requirements, frameworkKey) {
		return MappingPlan{}, &client.APIError{Status: http.StatusNotFound, Code: client.CodeComplianceFrameworkNotFound,
			Message: fmt.Sprintf("framework %s not found", frameworkKey)}
	}
	controls, err := lookup.ListComplianceControls(client.ComplianceControlQuery{})
	if err != nil {
		return MappingPlan{}, err
	}
	return ValidateMapping(rows, frameworkKey, controls, requirements)
}

// hasFramework reports whether any requirement belongs to frameworkKey, case ignored.
func hasFramework(requirements []client.ComplianceRequirementListItem, frameworkKey string) bool {
	for _, r := range requirements {
		if strings.EqualFold(r.FrameworkKey, frameworkKey) {
			return true
		}
	}
	return false
}
