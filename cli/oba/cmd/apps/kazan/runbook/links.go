package runbook

import (
	"encoding/json"
	"errors"
	"fmt"
	"sort"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// The request fields of the controls a runbook implements and the inventory assets it acts on.
// Every write sends both sets whole, so an empty list stands for none.
const (
	fieldControlIDs = "controlIds"
	fieldAssetIDs   = "assetIds"
	// maxLinks is the most controls, and the most assets, one runbook may name, as the API checks it.
	maxLinks = 50
)

const linksHelp = `Each --control names one control the runbook implements: a control key, such as KCTL-07, or its
id. Each --asset names one inventory asset it acts on: an asset key, such as KAST-03, or its id.
Repeat them, once per control or asset; a runbook has at most 50 of each. A key resolves to exactly
one row of the organization through the exact key filter, or exits 2 before anything is written;
a name is not accepted. The flags and the controlIds or assetIds keys of the JSON object exclude
each other.`

// linkFlags holds --control and --asset of create and update, and --clear-controls and
// --clear-assets of update.
type linkFlags struct {
	controls      []string
	assets        []string
	clearControls bool
	clearAssets   bool
}

// add adds --control and --asset to cmd, and the two clear flags when withClear is set.
func (l *linkFlags) add(cmd *cobra.Command, withClear bool) {
	f := cmd.Flags()
	f.StringArrayVar(&l.controls, "control", nil, "control the runbook implements: its key, such as KCTL-07, or id; repeat it, once per control")
	f.StringArrayVar(&l.assets, "asset", nil, "inventory asset the runbook acts on: its key, such as KAST-03, or id; repeat it, once per asset")
	if withClear {
		f.BoolVar(&l.clearControls, "clear-controls", false, "unlink every control of the runbook")
		f.BoolVar(&l.clearAssets, "clear-assets", false, "unlink every asset of the runbook")
	}
}

// setsControls and setsAssets report whether the flags give the whole new set of controls or of
// assets.
func (l linkFlags) setsControls() bool { return len(l.controls) > 0 || l.clearControls }
func (l linkFlags) setsAssets() bool   { return len(l.assets) > 0 || l.clearAssets }

// check refuses, before any call, a set together with its clear flag, a set too large, a blank
// value, and a set the JSON object gives too.
func (l linkFlags) check(given map[string]json.RawMessage) error {
	if l.clearControls && len(l.controls) > 0 {
		return errors.New("--control and --clear-controls exclude each other")
	}
	if l.clearAssets && len(l.assets) > 0 {
		return errors.New("--asset and --clear-assets exclude each other")
	}
	if err := checkRefs("control", l.controls); err != nil {
		return err
	}
	if err := checkRefs("asset", l.assets); err != nil {
		return err
	}
	if _, ok := given[fieldControlIDs]; ok && l.setsControls() {
		return fmt.Errorf("give the controls either as --control or as %s, not both", fieldControlIDs)
	}
	if _, ok := given[fieldAssetIDs]; ok && l.setsAssets() {
		return fmt.Errorf("give the assets either as --asset or as %s, not both", fieldAssetIDs)
	}
	return nil
}

func checkRefs(flag string, refs []string) error {
	if len(refs) > maxLinks {
		return fmt.Errorf("a runbook has at most %d %ss, got %d", maxLinks, flag, len(refs))
	}
	for i, ref := range refs {
		if strings.TrimSpace(ref) == "" {
			return fmt.Errorf("--%s %d is blank; give a key or an id", flag, i+1)
		}
	}
	return nil
}

// resolve lays the sets the flags give over body as controlIds and assetIds, each key or id
// resolved to exactly one row through c. The lookups stay out of --json.
func (l linkFlags) resolve(c *client.Client, body map[string]json.RawMessage) error {
	if l.setsControls() {
		ids := make([]string, 0, len(l.controls))
		for i, ref := range l.controls {
			row, err := compliance.ResolveControlByKeyOrID(c, ref)
			if err != nil {
				return fmt.Errorf("--control %d: %w", i+1, err)
			}
			ids = append(ids, row.ID)
		}
		body[fieldControlIDs] = idList(ids)
	}
	if l.setsAssets() {
		ids := make([]string, 0, len(l.assets))
		for i, ref := range l.assets {
			asset, err := compliance.ResolveAsset(c, ref)
			if err != nil {
				return fmt.Errorf("--asset %d: %w", i+1, err)
			}
			ids = append(ids, asset.ID)
		}
		body[fieldAssetIDs] = idList(ids)
	}
	return nil
}

// withEmptyLinks gives body an empty set for controlIds and assetIds when it has none, since the
// API needs both on every write.
func withEmptyLinks(body map[string]json.RawMessage) {
	for _, field := range []string{fieldControlIDs, fieldAssetIDs} {
		if _, ok := body[field]; !ok {
			body[field] = json.RawMessage("[]")
		}
	}
}

// keepLinks adds the controlIds and assetIds of the runbook as read to its values, so that an
// update that names no links sends the stored ones back instead of clearing them.
func keepLinks(current *client.Runbook) {
	if current.Values == nil {
		current.Values = map[string]json.RawMessage{}
	}
	controls := make([]string, len(current.Controls))
	for i, ct := range current.Controls {
		controls[i] = ct.ID
	}
	assets := make([]string, len(current.Assets))
	for i, a := range current.Assets {
		assets[i] = a.ID
	}
	current.Values[fieldControlIDs] = idList(controls)
	current.Values[fieldAssetIDs] = idList(assets)
}

// idList is ids as a JSON array, sorted and each once, so that the same set compares equal
// whatever order it was given or read in.
func idList(ids []string) json.RawMessage {
	seen := make(map[string]bool, len(ids))
	unique := make([]string, 0, len(ids))
	for _, id := range ids {
		lower := strings.ToLower(id)
		if !seen[lower] {
			seen[lower] = true
			unique = append(unique, lower)
		}
	}
	sort.Strings(unique)
	// A slice of strings always encodes, so the error is not read.
	data, _ := json.Marshal(unique)
	return data
}

// explainLinkRefusal names the controls or assets the API refused to link, so that the user sees
// which values to fix. Any other error is returned as it is.
func explainLinkRefusal(err error) error {
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) {
		return err
	}
	switch apiErr.Code {
	case client.CodeRunbookControlNotFound:
		return fmt.Errorf("not saved: no control of this organization has the id %s; find the controls with "+
			"'oba kazan compliance control list': %w", refusedIDs(apiErr, fieldControlIDs), err)
	case client.CodeRunbookAssetNotLinkable:
		return fmt.Errorf("not saved: no active inventory asset of this organization has the id %s; find the assets with "+
			"'oba kazan compliance asset list': %w", refusedIDs(apiErr, fieldAssetIDs), err)
	}
	return err
}

// refusedIDs is the ids the error value field of apiErr names, joined by commas, or "unknown"
// when the API named none.
func refusedIDs(apiErr *client.APIError, field string) string {
	raw := apiErr.Fields[field]
	var ids []string
	if json.Unmarshal([]byte(raw), &ids) == nil && len(ids) > 0 {
		return guardrail.OneLine(strings.Join(ids, ", "))
	}
	if strings.TrimSpace(raw) == "" {
		return "unknown"
	}
	return guardrail.OneLine(raw)
}
