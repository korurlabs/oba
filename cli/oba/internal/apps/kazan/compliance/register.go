package compliance

import (
	"errors"
	"fmt"
	"net/http"
	"regexp"
	"strings"
	"unicode"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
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
	RiskApprovals  = []string{"DRAFT", "APPROVED"}
	RiskLevels     = []string{"LOW", "MEDIUM", "HIGH", "CRITICAL"}
	EvidenceTypes  = []string{"PULL_REQUEST", "TICKET", "BACKUP_RUN", "FILE"}
	sortDirections = []string{"ASC", "DESC"}
	datePattern    = regexp.MustCompile(`^[0-9]{4}-[0-9]{2}-[0-9]{2}$`)
)

// The limits of the asset, risk and evidence fields, checked before any call.
const (
	maxTitleLength       = 255
	maxOwnerRoleLength   = 100
	maxCategoryLength    = 100
	maxMarkdownLength    = 20000
	maxApprovedByLength  = 255
	maxReasonLength      = 2000
	minRiskValue         = 1
	maxRiskValue         = 5
	maxLocationLength    = 255
	maxDescriptionLength = 20000
)

// NotAvailableError is a 501 from the API: the server knows the endpoint but does not serve it
// yet. Its message says so instead of the bare status.
type NotAvailableError struct {
	Err *client.APIError
}

func (e *NotAvailableError) Error() string {
	return "not available yet: this Oba server does not serve assets, risks and evidence yet (HTTP 501 Not " +
		"Implemented); they arrive with a later backend release"
}

func (e *NotAvailableError) Unwrap() error { return e.Err }

// Unavailable turns a 501 from the API into a NotAvailableError and returns any other error as it
// is.
func Unavailable(err error) error {
	var apiErr *client.APIError
	if errors.As(err, &apiErr) && apiErr.Status == http.StatusNotImplemented {
		return &NotAvailableError{Err: apiErr}
	}
	return err
}

// ParseSort reads a --sort value, such as score, updated-at or updatedAt, as the API's sortBy, and
// --desc as its direction. An empty sort sends neither, so the API's default order applies.
func ParseSort(sortBy string, desc bool) (string, string, error) {
	sortBy = strings.TrimSpace(sortBy)
	if sortBy == "" {
		if desc {
			return "", "", errors.New("--desc needs --sort")
		}
		return "", "", nil
	}
	var b strings.Builder
	upper := false
	for _, r := range sortBy {
		switch {
		case r == '-' || r == '_' || r == ' ':
			upper = true
		case unicode.IsLetter(r) || unicode.IsDigit(r):
			if upper {
				r = unicode.ToUpper(r)
				upper = false
			}
			b.WriteRune(r)
		default:
			return "", "", fmt.Errorf("invalid --sort %q: use a field name, such as key or updated-at", sortBy)
		}
	}
	direction := "asc"
	if desc {
		direction = "desc"
	}
	return b.String(), direction, nil
}

// ParseDate checks a YYYY-MM-DD date; empty stays empty.
func ParseDate(flag, value string) (string, error) {
	value = strings.TrimSpace(value)
	if value == "" {
		return "", nil
	}
	if !datePattern.MatchString(value) {
		return "", fmt.Errorf("%s must be a date as YYYY-MM-DD, got %q", flag, value)
	}
	return value, nil
}

// keyed reads the id and the key of an item of one of the compliance lists.
type keyed[T any] struct {
	kind    string // asset, risk, evidence
	example string // BM-03
	list    func(client.ComplianceListQuery) ([]T, error)
	id      func(T) string
	key     func(T) string
	label   func(T) string
}

// resolve finds the one item arg names: a key, such as BM-03, through the exact key filter of the
// list, case ignored; an id among the whole list. Nothing is matched in part, and no by-key
// endpoint is read. None exits 2; more than one is refused as ambiguous.
func (k keyed[T]) resolve(arg string) (T, error) {
	var zero T
	arg = strings.TrimSpace(arg)
	if arg == "" {
		return zero, fmt.Errorf("%s key or id is required, such as %s", k.kind, k.example)
	}
	if isDigits(arg) {
		prefix := k.example[:strings.IndexByte(k.example, '-')]
		return zero, fmt.Errorf("%q is a number, not a key: pass the whole key, such as %s-%s", arg, prefix, keyNumber(arg))
	}
	if userinput.IsID(arg) {
		items, err := k.list(client.ComplianceListQuery{})
		if err != nil {
			return zero, err
		}
		for _, item := range items {
			if strings.EqualFold(k.id(item), arg) {
				return item, nil
			}
		}
		return zero, &client.APIError{Status: http.StatusNotFound,
			Message: fmt.Sprintf("%s %s not found in this organization", k.kind, arg)}
	}
	key, ok := controlKey(arg)
	if !ok {
		return zero, fmt.Errorf("%q is not a %s key, such as %s, nor an id", guardrail.OneLine(arg), k.kind, k.example)
	}
	items, err := k.list(client.ComplianceListQuery{Filters: map[string]string{"key": key}})
	if err != nil {
		return zero, err
	}
	var matches []T
	for _, item := range items {
		if strings.EqualFold(k.key(item), key) {
			matches = append(matches, item)
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		msg := fmt.Sprintf("%s %s not found in this organization", k.kind, key)
		if unpadded(key) {
			i := strings.LastIndexByte(key, '-') + 1
			msg += fmt.Sprintf("; keys have at least two digits, such as %s0%s", key[:i], key[i:])
		}
		return zero, &client.APIError{Status: http.StatusNotFound, Message: msg}
	default:
		lines := make([]string, len(matches))
		for i, item := range matches {
			lines[i] = "  " + k.label(item)
		}
		return zero, fmt.Errorf("%d %ss have key %s, so it is ambiguous; pass the id instead:\n%s",
			len(matches), k.kind, key, strings.Join(lines, "\n"))
	}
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
