package mailsender

import (
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// Find resolves ref, a mail sender id or a mail address with case ignored, with one list read.
// A miss is a 404 APIError (OTK_NOT_006).
func Find(c *client.Client, ref string) (client.MailSender, error) {
	return c.FindMailSender(ref)
}

// Delete deletes the mail sender; the outreaches sent from it stay sent and lose their sender.
func Delete(c *client.Client, sender client.MailSender) error {
	return c.DeleteMailSender(sender.ID)
}
