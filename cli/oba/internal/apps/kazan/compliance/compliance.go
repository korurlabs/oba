// Package compliance reads the compliance score of the organization, its category breakdown and its
// trend, and lists, reads, creates, changes and deletes the controls behind it. The score belongs to
// the organization, not to a board. A control is named by its id, by its key (such as KCTL-07) or
// by its name, which is unique in the organization; none is ever matched in part.
package compliance

import (
	"fmt"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// Categories are the control categories in the API's declaration order, which is also the order of
// the breakdown and of the control list.
var Categories = []string{
	"IDENTITY", "OFFICE", "NETWORK_EDGE", "CLOUD_PLATFORM", "APPLICATIONS",
	"DATA", "DEVICES", "DEVELOPMENT_SUPPLY_CHAIN", "DETECTION_RESPONSE", "COMPLIANCE",
}

// Outcomes are the results a control can record. TODO and NOT_APPLICABLE do not count toward the
// score.
var Outcomes = []string{"TODO", "PASS", "PARTIAL", "FAIL", "NO_LICENSE", "NOT_APPLICABLE"}

// Statuses are the work states of a control.
var Statuses = []string{"NOT_STARTED", "IN_PROGRESS", "DONE", "NOT_APPLICABLE"}

// The limits of the API's control fields, checked before any call so that a script sees the
// mistake without a round trip. The server stays the authority.
const (
	maxNameLength = 255
	maxTextLength = 5000
	minWeight     = 1
	maxWeight     = 100
	minSortOrder  = 0
	maxSortOrder  = 9999
	minTrendDays  = 1
	maxTrendDays  = 365
	maxKeyLength  = 32
	maxSearchLen  = 255
)

// Label names a control in command output with its key, when it has one, its name and its id.
func Label(ch client.ComplianceControl) string {
	label := ch.ID
	if ch.Name != "" {
		label = fmt.Sprintf("%q (%s)", guardrail.OneLine(ch.Name), ch.ID)
	}
	if ch.Key != "" {
		label = guardrail.OneLine(ch.Key) + " " + label
	}
	return label
}

// orDash is a nullable value for a table cell or a labelled line.
func orDash(value *string) string {
	if value == nil || *value == "" {
		return "-"
	}
	return guardrail.OneLine(*value)
}
