package outreach

import (
	"errors"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/otak/outreach"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const (
	outreachTestHelp = `Sends the mail of a DRAFT or FAILED MAIL outreach, with its signature and attachments, to an
internal address, so that it can be checked before the real send. --to must be the mail address
of a member of the organization or of one of its mail senders (OTK_VAL_020 otherwise). --sender
takes the mail sender's id or its mail address ('oba otak mail-sender list' lists them). The
outreach stays as it was, and the test is recorded: 'oba otak outreach test-sends' lists them.
Only an admin or owner of the organization may send a test.

  oba otak outreach test <outreachId> --to me@example.com --sender sales@example.com`
	outreachTestSendsHelp = `Lists the tests of an outreach's mail, newest first: SENT AT, SENT TO, SENDER, SUBJECT,
ATTACHMENTS (how many), ID. --json gives each test as recorded, with its body and attachment
names.

  oba otak outreach test-sends <outreachId>`
)

func newTestCmd() *cobra.Command {
	var to, sender string
	cmd := &cobra.Command{
		Use:   "test <outreachId>",
		Short: "Send a test of a MAIL outreach to an internal address; needs the ADMIN role",
		Long:  outreachTestHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runOutreachTest(cmd, strings.TrimSpace(args[0]), strings.TrimSpace(to), strings.TrimSpace(sender))
		},
	}
	cmd.Flags().StringVar(&to, "to", "", "the internal mail address to send the test to (required)")
	cmd.Flags().StringVar(&sender, "sender", "", "the mail sender id or mail address to send from (required)")
	_ = cmd.MarkFlagRequired("to")
	_ = cmd.MarkFlagRequired("sender")
	return cmd
}

func newTestSendsCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "test-sends <outreachId>",
		Short: "List the test sends of an outreach",
		Long:  outreachTestSendsHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			sends, err := outreach.ListTestSends(c, strings.TrimSpace(args[0]))
			if err != nil {
				return err
			}
			return outreach.PrintTestSends(cmd.OutOrStdout(), sends)
		},
	}
}

func runOutreachTest(cmd *cobra.Command, outreachID, to, senderRef string) error {
	if to == "" {
		return errors.New("--to needs a mail address")
	}
	if senderRef == "" {
		return errors.New("--sender needs a mail sender id or mail address")
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	// The same checks as a send: a test of a mail the API would never send is refused here.
	target, sender, err := outreach.SendTarget(c, outreachID, senderRef)
	if err != nil {
		return err
	}
	sent, err := outreach.SendTest(c, outreachID, sender.ID, to)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintln(cmd.OutOrStdout(), outreach.TestSentLine(target, sent))
	return nil
}
