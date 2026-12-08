package compliance

import (
	"fmt"
	"io"
	"net/http"
	"regexp"
	"sort"
	"strconv"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// KalkanPoliciesPath is the Kalkan page the policy pages sit directly below.
const KalkanPoliciesPath = "policies"

// Imported policies start with the owner role and review interval of the ISMS policy set: the CISO
// owns them and reviews each once a year. Their controls are linked afterwards, since Kalkan holds
// no mapping to import.
const (
	importedPolicyOwnerRole      = "CISO"
	importedPolicyReviewInterval = 12
)

// kalkanPolicySlugPattern is the slug of a Kalkan policy page, such as POL-09.
var kalkanPolicySlugPattern = regexp.MustCompile(`^POL-([0-9]+)$`)

// kalkanPolicyTitlePrefix is the key a Kalkan policy title starts with, such as "POL-09 " or
// "POL-09: ", with the separator after it (a colon, dot, bar, hyphen, en dash or em dash).
var kalkanPolicyTitlePrefix = regexp.MustCompile(`^\s*POL-[0-9]+\s*[:.|\x{2013}\x{2014}-]?\s*`)

// kalkanPolicyReference is a POL key in the text of a Kalkan page, as a word of its own or in a
// link to policies/POL-09; KPOL-09 is not one.
var kalkanPolicyReference = regexp.MustCompile(`\bPOL-([0-9]+)\b`)

// PolicyImportItem is what the import does to one Kalkan policy page: create the policy, or leave
// it unchanged when it exists. PlannedKey is the Kazan key a create expects; KeyNote says why it is
// not the Kalkan number, or that an existing policy was found by its title.
type PolicyImportItem struct {
	ImportItem
	PagePath      string   `json:"pagePath"`
	PlannedKey    string   `json:"plannedKey"`
	KeyNote       string   `json:"keyNote,omitempty"`
	SubPages      []string `json:"subPages"`
	KalkanDeleted bool     `json:"kalkanDeleted"`
	pageID        string
	body          string
}

// PolicyReferenceKey is one POL key a Kalkan page names, with the Kazan key that replaces it; Key
// is empty when no imported page has that key.
type PolicyReferenceKey struct {
	KalkanKey string `json:"kalkanKey"`
	Key       string `json:"key"`
}

// PolicyReference is a Kalkan page, other than the imported ones, whose text names POL keys.
type PolicyReference struct {
	Path string               `json:"path"`
	Keys []PolicyReferenceKey `json:"keys"`
}

// PolicyImportPlan is the import of the Kalkan policy pages, in ascending number.
type PolicyImportPlan struct {
	DeleteKalkan bool               `json:"deleteKalkan"`
	Items        []PolicyImportItem `json:"items"`
	References   []PolicyReference  `json:"references"`
}

func (p PolicyImportPlan) importItems() []ImportItem {
	out := make([]ImportItem, len(p.Items))
	for i, it := range p.Items {
		out[i] = it.ImportItem
	}
	return out
}

// Counts sums the plan per action.
func (p PolicyImportPlan) Counts() ImportCounts { return countItems(p.importItems()) }

// Writes is the number of writes the plan makes: one per policy created and, with --delete-kalkan,
// one per Kalkan page moved to the trash.
func (p PolicyImportPlan) Writes() int {
	n := p.Counts().Create
	if p.DeleteKalkan {
		n += len(p.Items)
	}
	return n
}

// PolicyImportReport is the --json result of policy import.
type PolicyImportReport struct {
	DryRun       bool               `json:"dryRun"`
	DeleteKalkan bool               `json:"deleteKalkan"`
	Applied      int                `json:"applied"`
	Counts       ImportCounts       `json:"counts"`
	Items        []PolicyImportItem `json:"items"`
	References   []PolicyReference  `json:"references"`
}

// Report is the --json result of the plan; applied is the number of writes made.
func (p PolicyImportPlan) Report(dryRun bool, applied int) PolicyImportReport {
	return PolicyImportReport{DryRun: dryRun, DeleteKalkan: p.DeleteKalkan, Applied: applied, Counts: p.Counts(),
		Items: p.Items, References: p.References}
}

// KalkanPolicyPage is a Kalkan policy page as the import reads it: its English title and body
// (empty when it has no English translation), and the paths of the pages below it, which a delete
// moves to the trash with it.
type KalkanPolicyPage struct {
	ID, Path, Slug string
	Title, Body    string
	HasEnglish     bool
	SubPages       []string
}

// KalkanOtherPage is a Kalkan page that is no policy page, with the text of every translation.
type KalkanOtherPage struct {
	Path   string
	Bodies []string
}

// PolicyImportData is what the plan is made from: the Kalkan policy pages, the other Kalkan pages,
// the policies of the register and the prefix of new policy keys.
type PolicyImportData struct {
	Pages        []KalkanPolicyPage
	Others       []KalkanOtherPage
	Policies     []client.CompliancePolicy
	Prefix       string
	DeleteKalkan bool
}

// policyKey is the Kazan key of policy number n, as the API forms it.
func policyKey(prefix string, n int) string { return fmt.Sprintf("%s-%02d", prefix, n) }

// ValidatePolicyImport makes the plan. A page is unchanged when a policy has its title (trimmed, case
// ignored), whatever that policy's key: a run whose keys did not line up with the Kalkan numbers
// leaves policies under other keys, and a rerun must find them rather than refuse or create them
// again. Otherwise the page is created, unless a policy that no page claims by its title holds the
// key of the page's number: that is a key clash, which refuses the run. The API hands out the next
// number, so a create expects the number after the highest stored one and the plan notes when that
// is not the Kalkan number. A page without an English title and body, a title that is only the key,
// two pages of one number and two pages of one title refuse the run, with every problem listed.
func ValidatePolicyImport(d PolicyImportData) (PolicyImportPlan, error) {
	plan := PolicyImportPlan{DeleteKalkan: d.DeleteKalkan, Items: []PolicyImportItem{}, References: []PolicyReference{}}
	byKey := map[string]client.CompliancePolicy{}
	byTitle := map[string]client.CompliancePolicy{}
	next := 1
	for _, p := range d.Policies {
		byKey[strings.ToUpper(p.Key)] = p
		if _, ok := byTitle[nameKey(p.Title)]; !ok {
			byTitle[nameKey(p.Title)] = p
		}
		if p.Number >= next {
			next = p.Number + 1
		}
	}
	pages := append([]KalkanPolicyPage(nil), d.Pages...)
	var problems []string
	numbers := make(map[string]int, len(pages))
	for _, pg := range pages {
		n, ok := kalkanPolicyNumber(pg.Slug)
		if !ok {
			problems = append(problems, fmt.Sprintf("%s is not a policy page, such as %s/POL-09",
				guardrail.OneLine(pg.Path), KalkanPoliciesPath))
			continue
		}
		numbers[pg.ID] = n
	}
	if len(problems) > 0 {
		return PolicyImportPlan{}, policyPageProblems(problems)
	}
	sort.SliceStable(pages, func(i, j int) bool { return numbers[pages[i].ID] < numbers[pages[j].ID] })
	claimed := map[string]bool{}
	for _, pg := range pages {
		if existing, ok := matchPolicyByTitle(byKey, byTitle, policyKey(d.Prefix, numbers[pg.ID]), kalkanPolicyTitle(pg.Title)); ok {
			claimed[existing.ID] = true
		}
	}

	seenNumber := map[int]string{}
	seenTitle := map[string]string{}
	for _, pg := range pages {
		n := numbers[pg.ID]
		if !pg.HasEnglish {
			problems = append(problems, fmt.Sprintf("%s has no English title and text; add the English translation in Kalkan",
				guardrail.OneLine(pg.Path)))
			continue
		}
		if first, dup := seenNumber[n]; dup {
			problems = append(problems, fmt.Sprintf("%s has the number of %s", guardrail.OneLine(pg.Path), guardrail.OneLine(first)))
			continue
		}
		seenNumber[n] = pg.Path
		title := kalkanPolicyTitle(pg.Title)
		if title == "" {
			problems = append(problems, fmt.Sprintf("%s has no title after its key: %q", guardrail.OneLine(pg.Path),
				guardrail.OneLine(pg.Title)))
			continue
		}
		if first, dup := seenTitle[nameKey(title)]; dup {
			problems = append(problems, fmt.Sprintf("%s has the title %q of %s", guardrail.OneLine(pg.Path),
				guardrail.OneLine(title), guardrail.OneLine(first)))
			continue
		}
		seenTitle[nameKey(title)] = pg.Path
		key := policyKey(d.Prefix, n)
		it := PolicyImportItem{
			ImportItem: ImportItem{KalkanKey: pg.Slug, Name: title, Changed: []string{}, number: n},
			PagePath:   pg.Path, PlannedKey: key, SubPages: append([]string{}, pg.SubPages...),
			pageID: pg.ID, body: pg.Body,
		}
		if existing, ok := matchPolicyByTitle(byKey, byTitle, key, title); ok {
			it.Action, it.ID, it.Key = ActionUnchanged, existing.ID, existing.Key
			if !strings.EqualFold(existing.Key, key) {
				it.PlannedKey = existing.Key
				it.KeyNote = fmt.Sprintf("found by its title as %s, not %s", guardrail.OneLine(existing.Key), key)
			}
		} else if existing, ok := byKey[strings.ToUpper(key)]; ok && !claimed[existing.ID] {
			problems = append(problems, fmt.Sprintf("%s is %s, but %s exists with the title %q; rename one of them "+
				"so that the titles match, or delete the policy", guardrail.OneLine(pg.Path), guardrail.OneLine(key),
				guardrail.OneLine(existing.Key), guardrail.OneLine(existing.Title)))
			continue
		} else {
			it.Action = ActionCreate
			if next != n {
				it.PlannedKey = policyKey(d.Prefix, next)
				it.KeyNote = fmt.Sprintf("the key will be %s, not %s: the API hands out the next number", it.PlannedKey, key)
			}
			next++
		}
		plan.Items = append(plan.Items, it)
	}
	if len(problems) > 0 {
		return PolicyImportPlan{}, policyPageProblems(problems)
	}
	plan.References = policyReferences(d.Others, plan.Items)
	return plan, nil
}

// kalkanPolicyTitle is a Kalkan policy title without the key it starts with.
func kalkanPolicyTitle(title string) string {
	return strings.TrimSpace(kalkanPolicyTitlePrefix.ReplaceAllString(title, ""))
}

// matchPolicyByTitle is the stored policy that has the title of a page: the one under the key of the
// page's number when it has that title, else the first one with that title.
func matchPolicyByTitle(byKey, byTitle map[string]client.CompliancePolicy, key, title string) (client.CompliancePolicy, bool) {
	if existing, ok := byKey[strings.ToUpper(key)]; ok && nameKey(existing.Title) == nameKey(title) {
		return existing, true
	}
	existing, ok := byTitle[nameKey(title)]
	return existing, ok
}

// kalkanPolicyNumber is the number of a policy page slug, such as 9 of POL-09, or false when the
// slug has another shape.
func kalkanPolicyNumber(slug string) (int, bool) {
	m := kalkanPolicySlugPattern.FindStringSubmatch(slug)
	if m == nil {
		return 0, false
	}
	n, err := strconv.Atoi(m[1])
	if err != nil {
		return 0, false
	}
	return n, true
}

// policyPageProblems refuses the whole run with every problem of the Kalkan policy pages listed.
func policyPageProblems(problems []string) error {
	return fmt.Errorf("the Kalkan policy pages have %d problem(s); nothing was changed:\n  %s",
		len(problems), strings.Join(problems, "\n  "))
}

// policyReferences lists the pages whose text names a POL key, with the Kazan key of each, so that
// the links and mentions can be changed before the policy pages go to the trash.
func policyReferences(others []KalkanOtherPage, items []PolicyImportItem) []PolicyReference {
	keyByNumber := map[int]string{}
	for _, it := range items {
		keyByNumber[it.number] = it.PlannedKey
	}
	refs := []PolicyReference{}
	for _, o := range others {
		seen := map[string]bool{}
		var keys []PolicyReferenceKey
		for _, body := range o.Bodies {
			for _, m := range kalkanPolicyReference.FindAllStringSubmatch(body, -1) {
				if seen[m[0]] {
					continue
				}
				seen[m[0]] = true
				n, _ := strconv.Atoi(m[1])
				keys = append(keys, PolicyReferenceKey{KalkanKey: m[0], Key: keyByNumber[n]})
			}
		}
		if len(keys) > 0 {
			refs = append(refs, PolicyReference{Path: o.Path, Keys: keys})
		}
	}
	return refs
}

// LoadPolicyImport reads, out of --json, the Kalkan page tree, each page below KalkanPoliciesPath
// whose slug is a POL key, and every other page for the references to them; then the policies and
// the policy key prefix. A tree without the policies page is refused as not found, as a page the
// caller cannot see.
func LoadPolicyImport(c *client.Client, deleteKalkan bool) (PolicyImportPlan, error) {
	lookup := c.Unrecorded()
	tree, err := lookup.ListKalkanPages()
	if err != nil {
		return PolicyImportPlan{}, err
	}
	var root *client.KalkanPageListItem
	for i := range tree {
		if tree[i].Path == KalkanPoliciesPath {
			root = &tree[i]
		}
	}
	if root == nil {
		return PolicyImportPlan{}, &client.APIError{Status: http.StatusNotFound, Code: client.CodeKalkanPageNotFound,
			Message: fmt.Sprintf("No Kalkan page at %s, or you have no access to it.", KalkanPoliciesPath)}
	}
	d := PolicyImportData{DeleteKalkan: deleteKalkan}
	policyPages := map[string]bool{}
	for _, item := range tree {
		if item.ParentID == root.ID && kalkanPolicySlugPattern.MatchString(item.Slug) {
			policyPages[item.ID] = true
		}
	}
	for _, item := range tree {
		if !policyPages[item.ID] && belowPolicyPage(tree, policyPages, item) {
			continue // It goes to the trash with its policy page.
		}
		detail, err := lookup.GetKalkanPage(item.ID)
		if err != nil {
			return PolicyImportPlan{}, err
		}
		if !policyPages[item.ID] {
			other := KalkanOtherPage{Path: item.Path}
			for _, tr := range detail.Translations {
				other.Bodies = append(other.Bodies, tr.Body)
			}
			d.Others = append(d.Others, other)
			continue
		}
		pg := KalkanPolicyPage{ID: item.ID, Path: item.Path, Slug: item.Slug, SubPages: []string{}}
		for _, tr := range detail.Translations {
			if strings.EqualFold(tr.Locale, client.KalkanLocaleEN) &&
				strings.TrimSpace(tr.Title) != "" && strings.TrimSpace(tr.Body) != "" {
				pg.Title, pg.Body, pg.HasEnglish = tr.Title, tr.Body, true
			}
		}
		for _, sub := range tree {
			if strings.HasPrefix(sub.Path, item.Path+"/") {
				pg.SubPages = append(pg.SubPages, sub.Path)
			}
		}
		d.Pages = append(d.Pages, pg)
	}
	settings, err := lookup.GetComplianceSettings()
	if err != nil {
		return PolicyImportPlan{}, err
	}
	d.Prefix = settings.PolicyKeyPrefix
	if d.Policies, err = lookup.ListCompliancePolicies(client.ComplianceListQuery{}); err != nil {
		return PolicyImportPlan{}, err
	}
	return ValidatePolicyImport(d)
}

// belowPolicyPage reports whether item sits below one of the policy pages.
func belowPolicyPage(tree []client.KalkanPageListItem, policyPages map[string]bool, item client.KalkanPageListItem) bool {
	for _, p := range tree {
		if policyPages[p.ID] && strings.HasPrefix(item.Path, p.Path+"/") {
			return true
		}
	}
	return false
}

// importedPolicyRequest is the create request of an imported policy: the English title and body,
// the CISO as owner, a yearly review and no controls.
type importedPolicyRequest struct {
	Title                string   `json:"title"`
	OwnerRole            string   `json:"ownerRole"`
	ReviewIntervalMonths int      `json:"reviewIntervalMonths"`
	Body                 string   `json:"body"`
	ControlIDs           []string `json:"controlIds"`
}

// ApplyPolicyImport creates the missing policies in ascending number through the normal create, so
// their review dates start today, and returns how many writes it made. An answer whose key is not
// the planned one stops the run before the next create, since the plan's keys and the reference
// list no longer hold; a second run finds the created policy by its title. With --delete-kalkan,
// and only after every create succeeded, it moves each imported page, with the pages below it, to
// the Kalkan trash.
func ApplyPolicyImport(c *client.Client, plan PolicyImportPlan) (int, error) {
	applied := 0
	for i := range plan.Items {
		it := &plan.Items[i]
		if it.Action != ActionCreate {
			continue
		}
		created, err := c.CreateCompliancePolicy(importedPolicyRequest{
			Title: it.Name, OwnerRole: importedPolicyOwnerRole, ReviewIntervalMonths: importedPolicyReviewInterval,
			Body: it.body, ControlIDs: []string{},
		})
		if err != nil {
			return applied, fmt.Errorf("policy of %s: %w", guardrail.OneLine(it.PagePath), err)
		}
		applied++
		it.ID, it.Key = created.ID, created.Key
		if !strings.EqualFold(created.Key, it.PlannedKey) {
			return applied, fmt.Errorf("%s was created as %s, not %s as planned: a deleted policy has used a number; "+
				"nothing else was written; run the import again to see the new plan", guardrail.OneLine(it.PagePath),
				guardrail.OneLine(created.Key), it.PlannedKey)
		}
	}
	if !plan.DeleteKalkan {
		return applied, nil
	}
	for i := range plan.Items {
		it := &plan.Items[i]
		if err := c.DeleteKalkanPage(it.pageID); err != nil {
			return applied, fmt.Errorf("the Kalkan page %s: %w", guardrail.OneLine(it.PagePath), err)
		}
		it.KalkanDeleted = true
		applied++
	}
	return applied, nil
}

// PrintPolicyImportPlan writes the plan per page with the key a create expects, the pages
// --delete-kalkan moves to the trash, and the other pages that name a POL key.
func PrintPolicyImportPlan(out io.Writer, plan PolicyImportPlan) {
	PrintImportPlan(out, "policy", plan.importItems(), func(i int) []string {
		it := plan.Items[i]
		var lines []string
		if it.Action == ActionCreate {
			lines = append(lines, "key: "+it.PlannedKey)
		}
		if it.KeyNote != "" {
			lines = append(lines, "note: "+it.KeyNote)
		}
		return lines
	})
	if plan.DeleteKalkan && len(plan.Items) > 0 {
		_, _ = fmt.Fprintln(out, "Moves to the Kalkan trash after every create succeeded:")
		for _, it := range plan.Items {
			_, _ = fmt.Fprintln(out, "  "+guardrail.OneLine(it.PagePath))
			for _, sub := range it.SubPages {
				_, _ = fmt.Fprintln(out, "    with "+guardrail.OneLine(sub))
			}
		}
	}
	if len(plan.References) == 0 {
		_, _ = fmt.Fprintln(out, "No other Kalkan page names a POL key.")
		return
	}
	_, _ = fmt.Fprintln(out, "Kalkan pages that name a POL key, to change to the Kazan key:")
	for _, ref := range plan.References {
		parts := make([]string, len(ref.Keys))
		for i, k := range ref.Keys {
			key := k.Key
			if key == "" {
				key = "no imported policy"
			}
			parts[i] = guardrail.OneLine(k.KalkanKey) + " → " + guardrail.OneLine(key)
		}
		_, _ = fmt.Fprintf(out, "  %s: %s\n", guardrail.OneLine(ref.Path), strings.Join(parts, ", "))
	}
}

// PrintPolicyImportResult writes the Kazan key of every policy a run created and every Kalkan
// page it moved to the trash.
func PrintPolicyImportResult(out io.Writer, plan PolicyImportPlan) {
	PrintCreatedKeys(out, plan.importItems())
	for _, it := range plan.Items {
		if it.KalkanDeleted {
			_, _ = fmt.Fprintf(out, "trashed   %s\n", guardrail.OneLine(it.PagePath))
		}
	}
}
