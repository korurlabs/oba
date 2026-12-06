package compliance

import (
	"fmt"
	"io"
	"regexp"
	"sort"
	"strconv"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// storedKeyPattern is the shape of a key the API hands out: a prefix, a dash and a number of at
// least two digits, such as BM-03 or RSK-07.
var storedKeyPattern = regexp.MustCompile(`^([A-Z][A-Z0-9]{1,9})-([0-9]{2,})$`)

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
	{Name: "owner_role", Aliases: []string{"owner"}, Required: true},
	{Name: "location"},
	{Name: "confidentiality", Required: true},
	{Name: "integrity", Required: true},
	{Name: "availability", Required: true},
	{Name: "criticality"},
	{Name: "status"},
	{Name: "retirement_reason", Aliases: []string{"retired_reason"}},
	{Name: "description"},
}

// AssetRow is one line of an asset import file. Criticality is for checking only: it must be the
// median of the three C/I/A values when given, and is never sent.
type AssetRow struct {
	Line        int
	Key         string
	Input       AssetInput
	Criticality string
}

// ParseAssetFile reads an asset import file: a header with the columns key (or kalkan_id), name,
// category, owner_role, location, confidentiality, integrity, availability, criticality, status,
// retired_reason and description, in any order, then one asset per line. It checks the layout only;
// ValidateAssetImport checks the values.
func ParseAssetFile(r io.Reader) ([]AssetRow, error) {
	records, err := readCSV(r, "asset", assetColumns)
	if err != nil {
		return nil, err
	}
	rows := make([]AssetRow, 0, len(records))
	for _, rec := range records {
		rows = append(rows, AssetRow{
			Line: rec.Line,
			Key:  strings.ToUpper(rec.get("key")),
			Input: AssetInput{
				Name: rec.get("name"), Category: rec.get("category"), OwnerRole: rec.get("owner_role"),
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

// ImportItem is what an import does to one row: create, update (with the fields that change) or
// leave it unchanged.
type ImportItem struct {
	Line    int      `json:"line"`
	Key     string   `json:"key"`
	Name    string   `json:"name"`
	Action  string   `json:"action"`
	Changed []string `json:"changed"`
	ID      string   `json:"id,omitempty"`
	number  int
}

// AssetImportPlan is the import of one asset file, in ascending key number.
type AssetImportPlan struct {
	Items    []ImportItem `json:"items"`
	requests map[string]client.ComplianceAssetRequest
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

// ValidateAssetImport checks every row and returns the plan against the existing assets. A row
// with a malformed or repeated key, a missing or invalid value, or a criticality that is not the
// median of its C/I/A refuses the whole file with every problem listed. An existing asset is
// matched by its exact key; a missing one is created. prefix is the organization's prefix of new
// asset keys, "" when unknown.
func ValidateAssetImport(rows []AssetRow, existing []client.ComplianceAsset, prefix string) (AssetImportPlan, error) {
	plan := AssetImportPlan{Items: []ImportItem{}, requests: map[string]client.ComplianceAssetRequest{}}
	byKey := map[string]client.ComplianceAsset{}
	for _, a := range existing {
		byKey[strings.ToUpper(a.Key)] = a
	}
	var problems []string
	seen := map[string]int{}
	for _, row := range rows {
		bad := func(format string, args ...any) {
			problems = append(problems, fmt.Sprintf("line %d: ", row.Line)+fmt.Sprintf(format, args...))
		}
		m := storedKeyPattern.FindStringSubmatch(row.Key)
		if m == nil {
			bad("%q is not an asset key, such as BM-03", guardrail.OneLine(row.Key))
			continue
		}
		if first, dup := seen[row.Key]; dup {
			bad("%s is already on line %d", row.Key, first)
			continue
		}
		seen[row.Key] = row.Line
		req, err := row.Input.Request()
		if err != nil {
			bad("%s: %s", row.Key, err)
			continue
		}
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
		number, _ := strconv.Atoi(m[2])
		item := ImportItem{Line: row.Line, Key: row.Key, Name: req.Name, Changed: []string{}, number: number}
		if current, ok := byKey[row.Key]; ok {
			item.ID = current.ID
			item.Changed = assetChanges(assetRequest(current), req)
			item.Action = ActionUnchanged
			if len(item.Changed) > 0 {
				item.Action = ActionUpdate
			}
		} else {
			item.Action = ActionCreate
			if prefix != "" && m[1] != prefix {
				bad("%s: new assets get the prefix %s, so it would not keep its key", row.Key, prefix)
				continue
			}
		}
		plan.requests[row.Key] = req
		plan.Items = append(plan.Items, item)
	}
	if len(problems) > 0 {
		return AssetImportPlan{}, &ImportError{What: "asset", Problems: problems}
	}
	sort.SliceStable(plan.Items, func(i, j int) bool { return plan.Items[i].number < plan.Items[j].number })
	maxNumber := 0
	for _, a := range existing {
		maxNumber = max(maxNumber, a.Number)
	}
	if err := checkCreateOrder("asset", plan.Items, maxNumber); err != nil {
		return AssetImportPlan{}, err
	}
	return plan, nil
}

// checkCreateOrder refuses a plan whose new keys the API would not hand out: creates take the next
// number, so the missing numbers must follow the highest existing one without a gap.
func checkCreateOrder(what string, items []ImportItem, maxNumber int) error {
	next := maxNumber + 1
	var problems []string
	for _, it := range items {
		if it.Action != ActionCreate {
			continue
		}
		if it.number != next {
			problems = append(problems, fmt.Sprintf("line %d: %s would not keep its number: the next new %s gets number %d",
				it.Line, it.Key, what, next))
		}
		next = it.number + 1
	}
	if len(problems) > 0 {
		return &ImportError{What: what, Problems: problems}
	}
	return nil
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
	diff("ownerRole", have.OwnerRole, want.OwnerRole)
	diff("location", deref(have.Location), deref(want.Location))
	diff("confidentiality", have.Confidentiality, want.Confidentiality)
	diff("integrity", have.Integrity, want.Integrity)
	diff("availability", have.Availability, want.Availability)
	diff("description", deref(have.Description), deref(want.Description))
	diff("status", have.Status, want.Status)
	diff("retirementReason", deref(have.RetirementReason), deref(want.RetirementReason))
	return changed
}

// LoadAssetImport reads the organization's assets once, out of --json, and validates rows against
// them. The prefix of new keys is taken from the newest existing asset, since the settings do not
// expose it; with no asset yet it is not checked before the first create.
func LoadAssetImport(c *client.Client, rows []AssetRow) (AssetImportPlan, error) {
	existing, err := c.Unrecorded().ListComplianceAssets(client.ComplianceListQuery{})
	if err != nil {
		return AssetImportPlan{}, err
	}
	newest := client.ComplianceAsset{}
	for _, a := range existing {
		if a.Number >= newest.Number {
			newest = a
		}
	}
	return ValidateAssetImport(rows, existing, keyPrefix(newest.Key))
}

// keyPrefix is the prefix of a stored key, such as BM of BM-03, or "" for none.
func keyPrefix(key string) string {
	if m := storedKeyPattern.FindStringSubmatch(strings.ToUpper(key)); m != nil {
		return m[1]
	}
	return ""
}

// ApplyAssetImport creates the missing assets in ascending number and updates the changed ones,
// and returns how many were written. A created asset whose key is not the one of its row stops the
// import, since every later key would be off as well.
func ApplyAssetImport(c *client.Client, plan AssetImportPlan) (int, error) {
	applied := 0
	for i, it := range plan.Items {
		req := plan.requests[it.Key]
		switch it.Action {
		case ActionCreate:
			created, err := c.CreateComplianceAsset(req)
			if err != nil {
				return applied, fmt.Errorf("asset %s: %w", it.Key, err)
			}
			applied++
			plan.Items[i].ID = created.ID
			if !strings.EqualFold(created.Key, it.Key) {
				return applied, fmt.Errorf("asset %s was created as %s, so the import stopped; fix or delete %s and run it again",
					it.Key, guardrail.OneLine(created.Key), guardrail.OneLine(created.Key))
			}
		case ActionUpdate:
			if _, err := c.UpdateComplianceAsset(it.ID, req); err != nil {
				return applied, fmt.Errorf("asset %s: %w", it.Key, err)
			}
			applied++
		}
	}
	return applied, nil
}

// PrintImportPlan writes the plan, one line per row, and the totals.
func PrintImportPlan(out io.Writer, what string, items []ImportItem, extra func(ImportItem) []string) {
	for _, it := range items {
		line := fmt.Sprintf("%-9s %s %q", it.Action, guardrail.OneLine(it.Key), guardrail.OneLine(it.Name))
		if len(it.Changed) > 0 {
			line += ": " + strings.Join(it.Changed, ", ")
		}
		_, _ = fmt.Fprintln(out, line)
		if extra != nil {
			for _, e := range extra(it) {
				_, _ = fmt.Fprintln(out, "  "+e)
			}
		}
	}
	n := countItems(items)
	_, _ = fmt.Fprintf(out, "%d %s(s): %d to create, %d to update, %d unchanged.\n",
		len(items), what, n.Create, n.Update, n.Unchanged)
}
