package compliance

import (
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// ReviewPolicy marks the policy arg names reviewed today: the API moves its last review to today
// and its next review one interval later, and keeps the text. version is the version of the text
// the reviewer read, as 'policy get --json' prints it; nil sends the version just read. When the
// policy changed since that version, nothing is written and the stale-version message says so.
func ReviewPolicy(c *client.Client, arg string, version *int64) (client.CompliancePolicy, error) {
	current, err := ResolvePolicy(c, arg)
	if err != nil {
		return client.CompliancePolicy{}, err
	}
	read := current.Version
	if version != nil {
		read = *version
	}
	reviewed, err := c.ReviewCompliancePolicy(current.ID, read)
	if err != nil {
		return client.CompliancePolicy{}, explainStale(err, current.Key)
	}
	return reviewed, nil
}
