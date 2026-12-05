package compliance

import "github.com/korurlabs/oba-cli/internal/dojo/client"

// SetStatus sets the status of the control arg names, and nothing else, and returns the control. A
// value that is not a status is refused before any call.
func SetStatus(c *client.Client, arg, status string) (client.ComplianceControl, error) {
	parsed, err := ParseStatus(status)
	if err != nil {
		return client.ComplianceControl{}, err
	}
	ch, err := ResolveControl(c, arg)
	if err != nil {
		return client.ComplianceControl{}, err
	}
	return c.SetComplianceControlStatus(ch.ID, parsed)
}
