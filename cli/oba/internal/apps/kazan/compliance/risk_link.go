package compliance

import (
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

var errNothingToLink = errors.New("name at least one --asset, --requirement or --vulnerability")

// RiskLinks is what risk link adds or risk unlink removes: asset keys, requirement codes of
// Framework and vulnerability keys.
type RiskLinks struct {
	Assets          []string
	Requirements    []string
	Vulnerabilities []string
	Framework       string
}

// Check refuses links that name nothing, before any call.
func (l RiskLinks) Check() error {
	if len(l.Assets) == 0 && len(l.Requirements) == 0 && len(l.Vulnerabilities) == 0 {
		return errNothingToLink
	}
	if len(l.Requirements) > 0 && strings.TrimSpace(l.Framework) == "" {
		return errors.New("--framework cannot be empty")
	}
	return nil
}

// LinkResult is what risk link or unlink changed: the keys or codes per kind and the risk after the
// write (the stored risk when nothing changed).
type LinkResult struct {
	Assets          []string
	Requirements    []string
	Vulnerabilities []string
	Risk            client.ComplianceRisk
	Changed         bool
}

// newLinks is the link set after adding or removing ids: current in its order, then the added ones.
func newLinks(current, ids []string, add bool) ([]string, bool) {
	have := setOf(current)
	changed := false
	if add {
		out := append([]string{}, current...)
		for _, id := range ids {
			if !have[id] {
				out = append(out, id)
				have[id] = true
				changed = true
			}
		}
		return out, changed
	}
	drop := setOf(ids)
	out := []string{}
	for _, id := range current {
		if drop[id] {
			changed = true
			continue
		}
		out = append(out, id)
	}
	return out, changed
}

// LinkRisk adds (add true) or removes the links l names to the risk arg names. Every key and code
// is resolved exactly before any write: assets and vulnerabilities through the exact key filter,
// requirements by code within the framework. The new sets go in one update with the risk's fields
// as stored and the version of the detail read first, so a change made since by someone else is
// refused, not undone; a link already there, or absent on unlink, changes nothing, and when no set
// changes nothing is written. Removing the last asset is refused, since every risk is a scenario on
// an asset.
func LinkRisk(c *client.Client, arg string, l RiskLinks, add bool) (LinkResult, error) {
	if err := l.Check(); err != nil {
		return LinkResult{}, err
	}
	risk, err := ResolveRisk(c, arg)
	if err != nil {
		return LinkResult{}, err
	}
	var res LinkResult

	var assetIDs []string
	assetsChanged := false
	if len(l.Assets) > 0 {
		list, err := assets(c).resolveAll(l.Assets)
		if err != nil {
			return LinkResult{}, err
		}
		ids := make([]string, len(list))
		for i, a := range list {
			ids[i] = a.ID
		}
		assetIDs, assetsChanged = newLinks(risk.AssetIDs, ids, add)
		if len(assetIDs) == 0 {
			return LinkResult{}, fmt.Errorf("risk %s needs at least one asset: link another asset before you unlink %s",
				guardrail.OneLine(risk.Key), strings.Join(upper(l.Assets), ", "))
		}
		if assetsChanged {
			for _, a := range list {
				res.Assets = append(res.Assets, a.Key)
			}
		}
	}

	var requirementIDs []string
	requirementsChanged := false
	framework := strings.TrimSpace(l.Framework)
	if len(l.Requirements) > 0 {
		catalogue, err := frameworkRequirements(c, framework)
		if err != nil {
			return LinkResult{}, err
		}
		inFramework := map[string]bool{}
		for _, r := range catalogue {
			inFramework[r.ID] = true
		}
		var current, others []string
		for _, id := range risk.RequirementIDs {
			if inFramework[id] {
				current = append(current, id)
			} else {
				others = append(others, id)
			}
		}
		var ids []string
		for _, code := range l.Requirements {
			r, err := matchRequirement(catalogue, strings.TrimSpace(code))
			if err != nil {
				return LinkResult{}, err
			}
			ids = append(ids, r.ID)
			res.Requirements = append(res.Requirements, r.Code)
		}
		requirementIDs, requirementsChanged = newLinks(current, ids, add)
		requirementIDs = append(others, requirementIDs...)
		if !requirementsChanged {
			res.Requirements = nil
		}
	}

	var vulnerabilityIDs []string
	vulnerabilitiesChanged := false
	if len(l.Vulnerabilities) > 0 {
		var ids []string
		for _, key := range l.Vulnerabilities {
			v, err := ResolveVulnerability(c, key)
			if err != nil {
				return LinkResult{}, err
			}
			ids = append(ids, v.ID)
			res.Vulnerabilities = append(res.Vulnerabilities, v.Key)
		}
		vulnerabilityIDs, vulnerabilitiesChanged = newLinks(risk.VulnerabilityIDs, ids, add)
		if !vulnerabilitiesChanged {
			res.Vulnerabilities = nil
		}
	}

	if !assetsChanged && !requirementsChanged && !vulnerabilitiesChanged {
		res.Risk = risk
		return res, nil
	}
	req := client.ComplianceRiskUpdateRequest{
		ComplianceRiskRequest: riskRequest(risk),
		RequirementIDs:        risk.RequirementIDs,
		VulnerabilityIDs:      risk.VulnerabilityIDs,
		Version:               risk.Version,
	}
	if assetsChanged {
		req.AssetIDs = assetIDs
	}
	if requirementsChanged {
		req.RequirementIDs = requirementIDs
	}
	if vulnerabilitiesChanged {
		req.VulnerabilityIDs = vulnerabilityIDs
	}
	updated, err := c.UpdateComplianceRisk(risk.ID, req)
	if err != nil {
		return LinkResult{}, explainStale(err, risk.Key)
	}
	res.Risk = updated
	res.Changed = true
	return res, nil
}

// Summary describes what a link result changed, such as "assets KAST-03; requirements A.8.13".
func (r LinkResult) Summary() string {
	var parts []string
	for _, p := range []struct {
		label string
		keys  []string
	}{{"assets", r.Assets}, {"requirements", r.Requirements}, {"vulnerabilities", r.Vulnerabilities}} {
		if len(p.keys) > 0 {
			parts = append(parts, p.label+" "+strings.Join(p.keys, ", "))
		}
	}
	return guardrail.OneLine(strings.Join(parts, "; "))
}

func upper(values []string) []string {
	out := make([]string, len(values))
	for i, v := range values {
		out[i] = strings.ToUpper(strings.TrimSpace(v))
	}
	return out
}
