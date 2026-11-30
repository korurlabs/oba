package outreach

import (
	"bufio"
	"errors"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/otak/outreach"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

// stdinIsTerminal is a variable so that tests can stand in for a terminal.
var stdinIsTerminal = terminal.StdinIsTerminal

const outreachSendHelp = `Sends the mail of a DRAFT or FAILED MAIL outreach, with its attachments, to the contact's mail
address from a mail sender of the organization, after asking for confirmation: a sent mail
cannot be recalled. Without a terminal to ask on, pass --yes. --sender takes the mail sender's
id or its mail address ('oba otak mail-sender list' lists them). Only an admin or owner of the
organization may send.

A WHATSAPP or CALL is recorded with 'oba otak outreach complete' instead, and a SENT outreach is
not sent again. When Microsoft Graph fails (NTF_UPS_001) the outreach is FAILED and can be sent
again; a contact without a mail address is refused with OTK_VAL_007, attachments over 3 MB with
OTK_VAL_008.

  oba otak outreach send <outreachId> --sender sales@example.com
  oba otak outreach send <outreachId> --sender <mailSenderId> --yes`

func newSendCmd() *cobra.Command {
	var sender string
	var yes bool
	cmd := &cobra.Command{
		Use:   "send <outreachId>",
		Short: "Send a MAIL outreach from a mail sender; needs the ADMIN role",
		Long:  outreachSendHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runOutreachSend(cmd, strings.TrimSpace(args[0]), strings.TrimSpace(sender), yes)
		},
	}
	cmd.Flags().StringVar(&sender, "sender", "", "the mail sender id or mail address to send from (required)")
	cmd.Flags().BoolVarP(&yes, "yes", "y", false, "send without asking for confirmation")
	_ = cmd.MarkFlagRequired("sender")
	return cmd
}

func runOutreachSend(cmd *cobra.Command, outreachID, senderRef string, yes bool) error {
	if senderRef == "" {
		return errors.New("--sender needs a mail sender id or mail address")
	}
	if !yes && !stdinIsTerminal() {
		return terminal.ErrSendNeedsYes
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	target, sender, err := outreach.SendTarget(c, outreachID, senderRef)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if !yes {
		src := cmd.InOrStdin()
		confirmed, err := terminal.Confirm(bufio.NewReader(src), src, out, outreach.SendQuestion(target, sender))
		if err != nil {
			return err
		}
		if !confirmed {
			// The outreach and sender reads before the question are not the result of a cancelled run.
			jsonresult.Nothing()
			_, _ = fmt.Fprintln(out, "Cancelled.")
			return nil
		}
	}
	sent, err := outreach.Send(c, outreachID, sender.ID)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintln(out, outreach.SentLine(sent))
	return nil
}
