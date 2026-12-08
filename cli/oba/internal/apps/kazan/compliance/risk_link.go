package compliance

import (
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

var errNothingToLink = errors.New("name at least one --asset, --control or --vulnerability")

// RiskLinks is what risk link adds or risk unlink removes: asset keys, control keys or ids and
// vulnerability keys. A risk links to the organization's controls that treat it; its requirements
// follow from those controls and are never linked directly.
type RiskLinks struct {
	Assets          []string
	Controls        []string
	Vulnerabilities []string
}

// Check refuses links that name nothing, before any call.
func (l RiskLinks) Check() error {
	if len(l.Assets) == 0 && len(l.Controls) == 0 && len(l.Vulnerabilities) == 0 {
		return errNothingToLink
	}
	return nil
}

// LinkResult is what risk link or unlink changed: the keys or codes per kind and the risk after the
// write (the stored risk when nothing changed).
type LinkResult struct {
	Assets          []string
	Controls        []string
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

// LinkRisk adds (add true) or removes the links l names to the risk arg names. Every key is
// resolved exactly before any write: assets, controls and vulnerabilities through the exact key
// filter, a control also by its id. The new sets go in one update with the risk's fields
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

	var controlIDs []string
	controlsChanged := false
	if len(l.Controls) > 0 {
		var ids []string
		for _, arg := range l.Controls {
			ct, err := resolveControlRef(c, arg)
			if err != nil {
				return LinkResult{}, err
			}
			ids = append(ids, ct.ID)
			res.Controls = append(res.Controls, ct.Key)
		}
		controlIDs, controlsChanged = newLinks(risk.ControlIDs, ids, add)
		if !controlsChanged {
			res.Controls = nil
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

	if !assetsChanged && !controlsChanged && !vulnerabilitiesChanged {
		res.Risk = risk
		return res, nil
	}
	req := client.ComplianceRiskUpdateRequest{
		ComplianceRiskRequest: riskRequest(risk),
		ControlIDs:            risk.ControlIDs,
		VulnerabilityIDs:      risk.VulnerabilityIDs,
		Version:               risk.Version,
	}
	if assetsChanged {
		req.AssetIDs = assetIDs
	}
	if controlsChanged {
		req.ControlIDs = controlIDs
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

// Summary describes what a link result changed, such as "assets KAST-03; controls KCTL-01".
func (r LinkResult) Summary() string {
	var parts []string
	for _, p := range []struct {
		label string
		keys  []string
	}{{"assets", r.Assets}, {"controls", r.Controls}, {"vulnerabilities", r.Vulnerabilities}} {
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

// resolveControlRef finds the control a --control value names for a write: an id among the
// organization's controls, or a key through the exact key filter. A name is refused, since a link
// must not depend on a name someone may change or reuse.
func resolveControlRef(c *client.Client, arg string) (client.ComplianceControlListItem, error) {
	arg = strings.TrimSpace(arg)
	if _, ok := controlKey(arg); !ok && !userinput.IsID(arg) {
		return client.ComplianceControlListItem{}, fmt.Errorf("--control %q is not a control key, such as KCTL-01, or a control id",
			guardrail.OneLine(arg))
	}
	return ResolveControl(c, arg)
}
