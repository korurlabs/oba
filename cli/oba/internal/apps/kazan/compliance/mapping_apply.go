package compliance

import (
	"fmt"
	"reflect"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// updateRequest is the control update that gives control ct its planned links: its fields and
// version as its detail has them, a nil outcome and status so the API keeps both, and the full set of
// ids over every framework. The update replaces the whole set while the file maps one framework, so
// every id of ct that is not a requirement of that framework (frameworkIDs) is sent back as it is,
// followed by the framework's ids the file gives.
func (p ControlPlan) updateRequest(ct client.ComplianceControlDetail, frameworkIDs map[string]bool) client.ComplianceControlUpdateRequest {
	ids := []string{}
	for _, id := range ct.RequirementIDs {
		if !frameworkIDs[strings.ToLower(id)] {
			ids = append(ids, id)
		}
	}
	ids = append(ids, p.WantedIDs...)
	return client.ComplianceControlUpdateRequest{Name: ct.Name, Description: ct.Description, Expected: ct.Expected,
		Weight: ct.Weight, Category: ct.Category, RequirementIDs: ids, AssetIDs: ct.AssetIDs, Version: ct.Version}
}

// ApplyMapping sends one control update per changed control and returns how many were written; an
// unchanged control is not sent, so a second run of the same file writes nothing. Before each update
// it reads the control's detail, out of --json, and sends its fields, its version and its links of
// other frameworks back with the framework's links the file gives, so the import changes nothing else.
// A control whose links already equal the new set is not sent. A control changed between that read
// and the update is refused with the stale-version message and the run stops there.
func ApplyMapping(c *client.Client, plan MappingPlan) (int, error) {
	lookup := c.Unrecorded()
	applied := 0
	for _, p := range plan.Controls {
		if !p.Changed() {
			continue
		}
		detail, err := lookup.GetComplianceControl(p.ControlID)
		if err != nil {
			return applied, fmt.Errorf("control %s: %w", guardrail.OneLine(p.ControlKey), err)
		}
		req := p.updateRequest(detail, plan.frameworkIDs)
		if reflect.DeepEqual(idSet(req.RequirementIDs), idSet(detail.RequirementIDs)) {
			continue
		}
		if _, err := c.UpdateComplianceControl(p.ControlID, req); err != nil {
			if err = explainStale(err, p.ControlKey); isStale(err) {
				return applied, err
			}
			return applied, fmt.Errorf("control %s: %w", guardrail.OneLine(p.ControlKey), err)
		}
		applied++
	}
	return applied, nil
}
