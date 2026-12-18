package outreach

import (
	"fmt"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// Mark sets the purpose of one outreach, REAL or TEST, in any status. The API changes only the
// purpose, so a SENT outreach keeps its title, contact and mail.
func Mark(c *client.Client, outreachID, purpose string) (client.Outreach, error) {
	return c.ChangeOutreachPurpose(outreachID, purpose)
}

// MarkedLine is the line printed after a mark: the outreach and the purpose it now has.
func MarkedLine(o client.Outreach) string {
	return fmt.Sprintf("Marked outreach %s (%s) as %s", o.ID, orDash(o.Title), orDash(o.Purpose))
}
