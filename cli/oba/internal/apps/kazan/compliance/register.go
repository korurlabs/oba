package compliance

import (
	"fmt"
	"net/http"
	"slices"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// The values of the asset, risk and evidence enums, in the API's declaration order. They follow
// Kalkan's method: its asset categories, its three-level C/I/A scale and its risk terms.
var (
	AssetCategories = []string{
		"SOFTWARE", "THIRD_PARTY_SERVICE", "INFORMATION", "INFRASTRUCTURE", "HARDWARE", "PHYSICAL", "ACCOUNT",
	}
	CIALevels      = []string{"LOW", "MEDIUM", "HIGH"}
	AssetStatuses  = []string{"ACTIVE", "RETIRED"}
	RiskTreatments = []string{"REDUCTION", "AVOIDANCE", "TRANSFER", "ACCEPTANCE"}
	RiskStatuses   = []string{"OPEN", "IN_TREATMENT", "CONTROLLED", "ACCEPTED"}
	RiskApprovals  = []string{"DRAFT", "IN_REVIEW", "APPROVED"}
	RiskLevels     = []string{"LOW", "MEDIUM", "HIGH", "CRITICAL"}
	EvidenceTypes  = []string{"PULL_REQUEST", "TICKET", "DRILL", "BACKUP_RUN", "FILE"}
	sortDirections = []string{"ASC", "DESC"}
	// The sortBy values of each list; key sorts by number.
	AssetSortFields = []string{"key", "name", "category", "status", "updatedAt", "source", "discoveryStatus",
		"resourceType", "firstSeenAt", "lastSeenAt"}
	RiskSortFields = []string{"key", "title", "score", "likelihood", "impact", "status", "treatment", "updatedAt",
		"nextReviewOn"}
	EvidenceSortFields = []string{"key", "title", "type", "collectedAt", "validUntil", "updatedAt"}
)

// The limits of the asset, risk and evidence fields, checked before any call.
const (
	maxTitleLength            = 255
	maxOwnerRoleLength        = 100
	maxCategoryLength         = 100
	maxMarkdownLength         = 20000
	maxApprovedByLength       = 255
	maxReasonLength           = 2000
	maxRetirementReasonLength = 2000
	minRiskValue              = 1
	maxRiskValue              = 5
	maxLocationLength         = 500
	maxDescriptionLength      = 20000
)

// ParseSort checks the --sort-by and --sort-dir values: the field is sent as given, such as score
// or updatedAt, and the direction is ASC or DESC, case ignored. Empty values are not sent, so the
// API's default order applies.
func ParseSort(sortBy, sortDir string, fields []string) (string, string, error) {
	sortBy = strings.TrimSpace(sortBy)
	if sortBy != "" && !slices.Contains(fields, sortBy) {
		return "", "", fmt.Errorf("invalid --sort-by %q: use one of %s", sortBy, strings.Join(fields, ", "))
	}
	if strings.TrimSpace(sortDir) == "" {
		return sortBy, "", nil
	}
	dir, err := parseEnum("sort-dir", sortDir, sortDirections)
	if err != nil {
		return "", "", err
	}
	return sortBy, dir, nil
}

// optionalDate checks a calendar day typed as YYYY-MM-DD with dates.ToAPIDate; empty stays empty.
func optionalDate(flag, value string) (*string, error) {
	if strings.TrimSpace(value) == "" {
		return nil, nil
	}
	day, err := dates.ToAPIDate(value)
	if err != nil {
		return nil, fmt.Errorf("%s: %w", flag, err)
	}
	return &day, nil
}

// keyed reads the id and the key of an item of one of the compliance lists.
type keyed[T any] struct {
	kind    string // asset, risk, evidence
	plural  string // policies; empty adds an s to kind
	code    string // the API's not-found code
	example string // KAST-03
	// find reads the list rows with key, through the list's exact key filter.
	find func(key string) ([]T, error)
	// get reads the detail of one item by id.
	get func(id string) (T, error)
	// rowIsDetail is set when a list row carries everything the detail does, so a key needs no
	// second read.
	rowIsDetail bool
	id          func(T) string
	key         func(T) string
	label       func(T) string
}

// resolve finds the detail of the one item arg names: an id is read directly; a key, such as
// KAST-03, is found through the exact key filter of the list, case ignored, and then read by id.
// Nothing is matched in part, and no by-key endpoint is read. None exits 2; more than one is
// refused as ambiguous.
func (k keyed[T]) resolve(arg string) (T, error) {
	item, isDetail, err := k.resolveRow(arg)
	if err != nil || isDetail || k.rowIsDetail {
		return item, err
	}
	return k.get(k.id(item))
}

// resolveRow finds the one item arg names as resolve does, but stops at the list row for a key,
// for a caller that needs only the id and key, such as a list filter. The bool reports whether the
// item is the detail, read by id.
func (k keyed[T]) resolveRow(arg string) (T, bool, error) {
	var zero T
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return zero, false, fmt.Errorf("%s key or id is required, such as %s", k.kind, k.example)
	}
	if isDigits(arg) {
		prefix := k.example[:strings.IndexByte(k.example, '-')]
		return zero, false, fmt.Errorf("%q is a number, not a key: pass the whole key, such as %s-%s", arg, prefix, keyNumber(arg))
	}
	if userinput.IsID(arg) {
		item, err := k.get(arg)
		return item, true, err
	}
	key, ok := controlKey(arg)
	if !ok {
		return zero, false, fmt.Errorf("%q is not a %s key, such as %s, nor an id", guardrail.OneLine(arg), k.kind, k.example)
	}
	items, err := k.find(key)
	if err != nil {
		return zero, false, err
	}
	var matches []T
	for _, item := range items {
		if strings.EqualFold(k.key(item), key) {
			matches = append(matches, item)
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], false, nil
	case 0:
		msg := fmt.Sprintf("%s %s not found in this organization", k.kind, key)
		if unpadded(key) {
			i := strings.LastIndexByte(key, '-') + 1
			msg += fmt.Sprintf("; keys have at least two digits, such as %s0%s", key[:i], key[i:])
		}
		return zero, false, &client.APIError{Status: http.StatusNotFound, Code: k.code, Message: msg}
	default:
		lines := make([]string, len(matches))
		for i, item := range matches {
			lines[i] = "  " + k.label(item)
		}
		plural := k.plural
		if plural == "" {
			plural = k.kind + "s"
		}
		return zero, false, fmt.Errorf("%d %s have key %s, so it is ambiguous; pass the id instead:\n%s",
			len(matches), plural, key, strings.Join(lines, "\n"))
	}
}

// keyQuery is the list query of the exact key filter.
func keyQuery(key string) client.ComplianceListQuery {
	return client.ComplianceListQuery{Filters: map[string]string{"key": key}}
}

// resolveAll resolves every arg, in order, refusing a repeated item.
func (k keyed[T]) resolveAll(args []string) ([]T, error) {
	var out []T
	seen := map[string]bool{}
	for _, arg := range args {
		item, err := k.resolve(arg)
		if err != nil {
			return nil, err
		}
		if seen[k.id(item)] {
			continue
		}
		seen[k.id(item)] = true
		out = append(out, item)
	}
	return out, nil
}

// optionalTrimmed is a trimmed value the API stores as null when it is empty.
func optionalTrimmed(value string) *string {
	value = strings.TrimSpace(value)
	if value == "" {
		return nil
	}
	return &value
}

// deref is the value of p, or "" for nil.
func deref(p *string) string {
	if p == nil {
		return ""
	}
	return *p
}

// joinKeys joins the keys of a link list for a table cell, or "-" for none.
func joinKeys(keys []string) string {
	if len(keys) == 0 {
		return "-"
	}
	for i, k := range keys {
		keys[i] = guardrail.OneLine(k)
	}
	return strings.Join(keys, ",")
}

// setOf is the set of the given ids.
func setOf(ids []string) map[string]bool {
	set := make(map[string]bool, len(ids))
	for _, id := range ids {
		set[id] = true
	}
	return set
}
