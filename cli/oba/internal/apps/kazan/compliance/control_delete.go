package compliance

import "github.com/korurlabs/oba-cli/internal/dojo/client"

// DeleteControl deletes control ch, found with ResolveControl; the score is recalculated without it.
func DeleteControl(c *client.Client, ch client.ComplianceControlListItem) error {
	return c.DeleteComplianceControl(ch.ID)
}
