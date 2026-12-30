package fact

import (
	"fmt"
	"net/url"
	"strconv"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const (
	queryStatus         = "status"
	queryEndsWithinDays = "endsWithinDays"
	queryEnded          = "ended"

	// statusProposed, statusApproved and statusRetired are the values of the API's FactStatus.
	statusProposed = "PROPOSED"
	statusApproved = "APPROVED"
	statusRetired  = "RETIRED"

	// The API refuses a number of days outside these bounds.
	minEndsWithinDays = 0
	maxEndsWithinDays = 365
)

// ListQuery narrows a fact list to the facts that match every filter given; a match keeps all its
// versions. Status is a FactStatus, case ignored, or empty for every status. EndsWithinDays and
// Ended look at the end date of the approved version, against the current day in UTC.
type ListQuery struct {
	Status         string
	EndsWithinDays *int // nil: not given; 0 asks for the facts that end today
	Ended          bool
}

// Check refuses a wrong filter value without any call.
func (q ListQuery) Check() error {
	_, err := q.values()
	return err
}

// List reads every fact that matches q. A wrong filter value is refused before any call.
func List(c *client.Client, q ListQuery) ([]client.Fact, error) {
	query, err := q.values()
	if err != nil {
		return nil, err
	}
	return c.ListFacts(query)
}

// values is q as the API's query, holding only the filters that were given.
func (q ListQuery) values() (url.Values, error) {
	query := url.Values{}
	status, err := matchStatus(q.Status)
	if err != nil {
		return nil, err
	}
	if status != "" {
		query.Set(queryStatus, status)
	}
	if q.EndsWithinDays != nil {
		days := *q.EndsWithinDays
		if days < minEndsWithinDays || days > maxEndsWithinDays {
			return nil, fmt.Errorf("--ends-within-days must be between %d and %d, got %d", minEndsWithinDays, maxEndsWithinDays, days)
		}
		query.Set(queryEndsWithinDays, strconv.Itoa(days))
	}
	if q.Ended {
		query.Set(queryEnded, "true")
	}
	return query, nil
}

// matchStatus maps the status the user gave to the API's spelling; empty stays empty.
func matchStatus(given string) (string, error) {
	value := strings.TrimSpace(given)
	if value == "" {
		return "", nil
	}
	for _, status := range []string{statusProposed, statusApproved, statusRetired} {
		if strings.EqualFold(value, status) {
			return status, nil
		}
	}
	return "", fmt.Errorf("unknown status %q; allowed: %s, %s, %s", value, statusProposed, statusApproved, statusRetired)
}
