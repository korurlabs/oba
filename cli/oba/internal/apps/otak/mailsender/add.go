package mailsender

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// AddInput is a mail sender to add: the mailbox address and its type as the API names it
// (client.EmailTypePersonal or client.EmailTypeShared).
type AddInput struct {
	MailAddress string
	Type        string
}

// Type maps the --type value personal or shared, trimmed and with case ignored, to the API's
// type. Empty is PERSONAL, the default of the web form, so both add a mailbox the same way.
func Type(value string) (string, error) {
	switch strings.ToLower(strings.TrimSpace(value)) {
	case "", "personal":
		return client.EmailTypePersonal, nil
	case "shared":
		return client.EmailTypeShared, nil
	default:
		return "", fmt.Errorf("unknown mail sender type %q; use personal or shared", value)
	}
}

// Add adds the mailbox as a mail sender and returns it. The address is only trimmed: the API
// checks its format and that the mailbox exists, so the CLI and the API cannot disagree on it.
func Add(c *client.Client, in AddInput) (client.MailSender, error) {
	return c.CreateMailSender(client.NewMailSender{Type: in.Type, MailAddress: strings.TrimSpace(in.MailAddress)})
}
