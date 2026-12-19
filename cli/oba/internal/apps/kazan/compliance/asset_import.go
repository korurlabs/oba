package compliance

import (
	"errors"
	"fmt"
	"io"
	"sort"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// The import actions of one row.
const (
	ActionCreate    = "create"
	ActionUpdate    = "update"
	ActionUnchanged = "unchanged"
)

var assetColumns = []csvColumn{
	{Name: "key", Aliases: []string{"kalkan_id", "asset_key"}, Required: true},
	{Name: "name", Required: true},
	{Name: "category", Required: true},
	// Not required here, so that a file with only the old owner_role column gets errAssetOwnerRoleColumn.
	{Name: "owner", Aliases: []string{"owner_email", "owner_id"}},
	// Read only to refuse it: an asset's owner is a user, see errAssetOwnerRoleColumn.
	{Name: "owner_role"},
	{Name: "location"},
	{Name: "confidentiality", Required: true},
	{Name: "integrity", Required: true},
	{Name: "availability", Required: true},
	{Name: "criticality"},
	{Name: "status"},
	{Name: "retirement_reason", Aliases: []string{"retired_reason"}},
	{Name: "description"},
}

// errAssetOwnerRoleColumn refuses a file that names an asset's owner by a role. The owner is a user
// of the organization, and guessing a person from a role would make the wrong people accountable.
var errAssetOwnerRoleColumn = errors.New("the asset file has an owner_role column, which is no longer read: " +
	"an asset's owner is a user; give the owner's e-mail or user id in an owner column")

// errAssetNoOwnerColumn refuses a file without the owner of its assets.
var errAssetNoOwnerColumn = errors.New("the header of the asset file has no column owner: " +
	"give the e-mail or the user id of each asset's owner")

// AssetRow is one line of an asset import file. Key is the asset's key in Kalkan, such as BM-07.
// Criticality is for checking only: it must be the median of the three C/I/A values when given,
// and is never sent.
type AssetRow struct {
	Line        int
	Key         string
	Input       AssetInput
	Criticality string
}

// ParseAssetFile reads an asset import file: a header with the columns key (or kalkan_id), name,
// category, owner (or owner_email, owner_id: the e-mail or the user id of the asset's owner),
// location, confidentiality, integrity, availability, criticality, status, retired_reason and
// description, in any order, then one asset per line. An owner_role column is refused. It checks
// the layout only; ValidateAssetImport checks the values.
func ParseAssetFile(r io.Reader) ([]AssetRow, error) {
	records, err := readCSV(r, "asset", assetColumns)
	if err != nil {
		return nil, err
	}
	rows := make([]AssetRow, 0, len(records))
	for _, rec := range records {
		if _, hasRole := rec.Values["owner_role"]; hasRole {
			return nil, errAssetOwnerRoleColumn
		}
		if _, hasOwner := rec.Values["owner"]; !hasOwner {
			return nil, errAssetNoOwnerColumn
		}
		rows = append(rows, AssetRow{
			Line: rec.Line,
			Key:  strings.ToUpper(rec.get("key")),
			Input: AssetInput{
				Name: rec.get("name"), Category: rec.get("category"), Owner: rec.get("owner"),
				Location: rec.get("location"), Confidentiality: rec.get("confidentiality"),
				Integrity: rec.get("integrity"), Availability: rec.get("availability"),
				Description: rec.get("description"), Status: rec.get("status"),
				RetirementReason: rec.get("retirement_reason"),
			},
			Criticality: rec.get("criticality"),
		})
	}
	return rows, nil
}

// Criticality is the median of the three C/I/A levels, Kalkan's rule: a level counts only when at
// least two of the three reach it.
func Criticality(confidentiality, integrity, availability string) string {
	rank := map[string]int{"LOW": 0, "MEDIUM": 1, "HIGH": 2}
	levels := []string{confidentiality, integrity, availability}
	sort.Slice(levels, func(i, j int) bool { return rank[levels[i]] < rank[levels[j]] })
	return levels[1]
}

// NewKeyLabel stands for the Kazan key of a row the import creates: the API hands out the next
// number of a counter that never reuses one, so the key is known only from the create's answer.
const NewKeyLabel = "new"

// ImportItem is what an import does to one row: create, update (with the fields that change) or
// leave it unchanged. KalkanKey is the key in the file, such as BM-07; Key is the Kazan key of the
// item noted with it, such as KAST-03, empty for a create until the API answers it.
type ImportItem struct {
	Line      int      `json:"line"`
	KalkanKey string   `json:"kalkanKey"`
	Key       string   `json:"key"`
	Name      string   `json:"name"`
	Action    string   `json:"action"`
	Changed   []string `json:"changed"`
	ID        string   `json:"id,omitempty"`
	number    int
}

// nameKey is how a name or title is compared for the duplicate guard: trimmed, case ignored.
func nameKey(s string) string { return strings.ToLower(strings.TrimSpace(s)) }

// newNameGuard refuses a new row whose name or title an existing item of the kind already has, or
// that an earlier new row of the file already takes. A row finds its item only by the Kalkan note
// in the description, so an item made by hand, or whose note was removed, would otherwise be
// created a second time.
type newNameGuard struct {
	existing map[string]string
	inFile   map[string]int
}

func newNewNameGuard() newNameGuard {
	return newNameGuard{existing: map[string]string{}, inFile: map[string]int{}}
}

// add records the name of an existing item with its key.
func (g newNameGuard) add(name, key string) {
	if _, ok := g.existing[nameKey(name)]; !ok {
		g.existing[nameKey(name)] = key
	}
}

// check returns the problem of the new row on line with this name and Kalkan key, or "".
func (g newNameGuard) check(line int, name, kalkanKey string) string {
	k := nameKey(name)
	if key, ok := g.existing[k]; ok {
		return fmt.Sprintf("line %d: %q already exists as %s without the note %q; add that line to its "+
			"description to import %s into it, or rename the row", line, guardrail.OneLine(name), guardrail.OneLine(key),
			kalkanNotePrefix+kalkanKey, kalkanKey)
	}
	if first, ok := g.inFile[k]; ok {
		return fmt.Sprintf("line %d: %q is already a new row on line %d; a name may be created once",
			line, guardrail.OneLine(name), first)
	}
	g.inFile[k] = line
	return ""
}

// displayKey is the stored key of the item, or NewKeyLabel while a create has none.
func (it ImportItem) displayKey() string {
	if it.Key == "" {
		return NewKeyLabel
	}
	return it.Key
}

// AssetImportPlan is the import of one asset file, in ascending number of the Kalkan keys.
// requests holds the request of each row by its Kalkan key, and versions the version of each
// stored asset the plan updates, by the same key, which its update is based on.
type AssetImportPlan struct {
	Items    []ImportItem `json:"items"`
	requests map[string]client.ComplianceAssetRequest
	versions map[string]int64
}

// ImportCounts sums an import plan.
type ImportCounts struct {
	Create    int `json:"create"`
	Update    int `json:"update"`
	Unchanged int `json:"unchanged"`
}

func countItems(items []ImportItem) ImportCounts {
	var n ImportCounts
	for _, it := range items {
		switch it.Action {
		case ActionCreate:
			n.Create++
		case ActionUpdate:
			n.Update++
		default:
			n.Unchanged++
		}
	}
	return n
}

// Counts sums the plan per action.
func (p AssetImportPlan) Counts() ImportCounts { return countItems(p.Items) }

// Writes is the number of assets the plan writes.
func (p AssetImportPlan) Writes() int {
	n := p.Counts()
	return n.Create + n.Update
}

// ImportReport is the --json result of an import.
type ImportReport struct {
	DryRun  bool         `json:"dryRun"`
	Applied int          `json:"applied"`
	Counts  ImportCounts `json:"counts"`
	Items   []ImportItem `json:"items"`
}

// Report is the --json result of the plan; applied is the number of assets written.
func (p AssetImportPlan) Report(dryRun bool, applied int) ImportReport {
	return ImportReport{DryRun: dryRun, Applied: applied, Counts: p.Counts(), Items: p.Items}
}

// ValidateAssetImport checks every row and returns the plan against the existing assets. Owners are
// resolved as the risk import does, an e-mail against members. A row with a malformed or repeated
// Kalkan key, a missing or invalid value, an owner who is not a member of the organization, or a
// criticality that is not the median of its C/I/A refuses the whole file with every problem listed. Kalkan keys are not
// kept: a row is the existing asset whose description carries the note "Kalkan: <key>", and is
// otherwise created with the next Kazan key and that note, unless an existing asset or an earlier
// new row has the same name (trimmed, case ignored).
func ValidateAssetImport(rows []AssetRow, existing []client.ComplianceAsset, members []client.Member) (AssetImportPlan, error) {
	plan := AssetImportPlan{Items: []ImportItem{}, requests: map[string]client.ComplianceAssetRequest{},
		versions: map[string]int64{}}
	imported := importedAssets(existing)
	names := newNewNameGuard()
	owners := newImportOwners(members)
	for _, a := range existing {
		names.add(a.Name, a.Key)
	}
	var problems []string
	seen := map[string]int{}
	for _, row := range rows {
		bad := func(format string, args ...any) {
			problems = append(problems, fmt.Sprintf("line %d: ", row.Line)+fmt.Sprintf(format, args...))
		}
		number, ok := kalkanNumber(row.Key)
		if !ok {
			bad("%q is not a Kalkan asset key, such as BM-03", guardrail.OneLine(row.Key))
			continue
		}
		if first, dup := seen[row.Key]; dup {
			bad("%s is already on line %d", row.Key, first)
			continue
		}
		seen[row.Key] = row.Line
		in := row.Input
		in.Description = withKalkanNote(in.Description, row.Key)
		req, err := in.Request()
		if err != nil {
			bad("%s: %s", row.Key, err)
			continue
		}
		ownerID, err := owners.resolve(in.Owner)
		if err != nil {
			bad("%s: owner: %s", row.Key, err)
			continue
		}
		req.OwnerID = ownerID
		if row.Criticality != "" {
			want := Criticality(req.Confidentiality, req.Integrity, req.Availability)
			got, err := parseEnum("criticality", row.Criticality, CIALevels)
			if err != nil {
				bad("%s: %s", row.Key, err)
				continue
			}
			if got != want {
				bad("%s: criticality %s is not the median of C/I/A %s/%s/%s, which is %s", row.Key, got,
					req.Confidentiality, req.Integrity, req.Availability, want)
				continue
			}
		}
		item := ImportItem{Line: row.Line, KalkanKey: row.Key, Name: req.Name, Changed: []string{}, number: number}
		current, found, ambiguous := imported.find(row.Key)
		switch {
		case ambiguous != "":
			bad("%s", ambiguous)
			continue
		case found:
			item.ID = current.ID
			item.Key = current.Key
			plan.versions[row.Key] = current.Version
			// The file has no supplier column and the API replaces every field, so an update
			// keeps the supplier stored on the asset.
			req.SupplierID = storedSupplierID(current)
			item.Changed = assetChanges(assetRequest(current), req)
			item.Action = ActionUnchanged
			if len(item.Changed) > 0 {
				item.Action = ActionUpdate
			}
		default:
			if p := names.check(row.Line, req.Name, row.Key); p != "" {
				problems = append(problems, p)
				continue
			}
			item.Action = ActionCreate
		}
		plan.requests[row.Key] = req
		plan.Items = append(plan.Items, item)
	}
	if len(problems) > 0 {
		return AssetImportPlan{}, &ImportError{What: "asset", Problems: problems}
	}
	sort.SliceStable(plan.Items, func(i, j int) bool { return plan.Items[i].number < plan.Items[j].number })
	return plan, nil
}

// importedAssets indexes the assets by the Kalkan key their description notes.
func importedAssets(list []client.ComplianceAsset) kalkanIndex[client.ComplianceAsset] {
	return newKalkanIndex(list,
		func(a client.ComplianceAsset) *string { return a.Description },
		func(a client.ComplianceAsset) string { return a.Key })
}

func assetChanges(have, want client.ComplianceAssetRequest) []string {
	changed := []string{}
	diff := func(name, a, b string) {
		if strings.TrimSpace(a) != strings.TrimSpace(b) {
			changed = append(changed, name)
		}
	}
	diff("name", have.Name, want.Name)
	diff("category", have.Category, want.Category)
	if !strings.EqualFold(strings.TrimSpace(have.OwnerID), strings.TrimSpace(want.OwnerID)) {
		changed = append(changed, "owner")
	}
	diff("location", deref(have.Location), deref(want.Location))
	diff("confidentiality", have.Confidentiality, want.Confidentiality)
	diff("integrity", have.Integrity, want.Integrity)
	diff("availability", have.Availability, want.Availability)
	diff("description", deref(have.Description), deref(want.Description))
	diff("status", have.Status, want.Status)
	diff("retirementReason", deref(have.RetirementReason), deref(want.RetirementReason))
	return changed
}

// LoadAssetImport reads, out of --json, the organization's assets once and its members once when
// an owner of the file is not a user id, and validates rows against them.
func LoadAssetImport(c *client.Client, rows []AssetRow) (AssetImportPlan, error) {
	lookup := c.Unrecorded()
	existing, err := lookup.ListAllComplianceAssets(client.ComplianceListQuery{})
	if err != nil {
		return AssetImportPlan{}, err
	}
	owners := make([]string, len(rows))
	for i, row := range rows {
		owners[i] = row.Input.Owner
	}
	members, err := ownerMembers(lookup, owners)
	if err != nil {
		return AssetImportPlan{}, err
	}
	return ValidateAssetImport(rows, existing, members)
}

// ApplyAssetImport creates the missing assets in ascending number of the Kalkan keys and updates
// the changed ones, and returns how many were written. A created asset takes the ID and Kazan key
// of the create's answer. An update is based on the version the asset list showed, so an asset
// changed since the plan was read is refused with the stale-version message.
func ApplyAssetImport(c *client.Client, plan AssetImportPlan) (int, error) {
	applied := 0
	for i, it := range plan.Items {
		req := plan.requests[it.KalkanKey]
		switch it.Action {
		case ActionCreate:
			created, err := c.CreateComplianceAsset(req)
			if err != nil {
				return applied, fmt.Errorf("asset of line %d (%s): %w", it.Line, guardrail.OneLine(it.KalkanKey), err)
			}
			applied++
			plan.Items[i].ID = created.ID
			plan.Items[i].Key = created.Key
		case ActionUpdate:
			update := client.ComplianceAssetUpdateRequest{ComplianceAssetRequest: req, Version: plan.versions[it.KalkanKey]}
			if _, err := c.UpdateComplianceAsset(it.ID, update); err != nil {
				return applied, fmt.Errorf("asset %s: %w", it.Key, explainStale(err, it.Key))
			}
			applied++
		}
	}
	return applied, nil
}

// PrintImportPlan writes the plan, one line per row with its Kalkan key, the Kazan key it maps to
// (NewKeyLabel until created) and its name, then the totals. extra gives the further lines of the
// item at an index.
func PrintImportPlan(out io.Writer, what string, items []ImportItem, extra func(int) []string) {
	for i, it := range items {
		line := fmt.Sprintf("%-9s %s → %s %q", it.Action, guardrail.OneLine(it.KalkanKey),
			guardrail.OneLine(it.displayKey()), guardrail.OneLine(it.Name))
		if len(it.Changed) > 0 {
			line += ": " + strings.Join(it.Changed, ", ")
		}
		_, _ = fmt.Fprintln(out, line)
		if extra != nil {
			for _, e := range extra(i) {
				_, _ = fmt.Fprintln(out, "  "+e)
			}
		}
	}
	n := countItems(items)
	_, _ = fmt.Fprintf(out, "%d %s(s): %d to create, %d to update, %d unchanged.\n",
		len(items), what, n.Create, n.Update, n.Unchanged)
}

// PrintCreatedKeys writes the Kalkan key and the Kazan key of every item a run created, so that
// the mapping the plan showed as NewKeyLabel is complete once the run is done.
func PrintCreatedKeys(out io.Writer, items []ImportItem) {
	for _, it := range items {
		if it.Action == ActionCreate && it.Key != "" {
			_, _ = fmt.Fprintf(out, "created   %s → %s\n", guardrail.OneLine(it.KalkanKey), guardrail.OneLine(it.Key))
		}
	}
}
