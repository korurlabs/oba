package compliance

import (
	"errors"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const riskReviewAddHelp = `Records one review of a risk from one JSON object on stdin and prints the risk's approval and
next review date after it. The keys are the API's field names and the values go to the API
unchanged; a key the API does not know is refused before anything is sent. Dates are written as
YYYY-MM-DD. "reviewedOn", "outcome", "note" and "nextReviewOn" are required; nextReviewOn lies
after reviewedOn and at most 24 months after it. "reviewerIds" holds the user ids of the
reviewers, at most 10; without them you are the reviewer.

The outcome is APPROVED (the treatment plan is approved) or RESIDUAL_ACCEPTED (the owner accepts
the residual level), which both make the risk APPROVED on reviewedOn by the reviewers, or CHANGED
(reassessed; change the fields with risk update) or NO_CHANGE, which keep the approval as it is.
An APPROVED or RESIDUAL_ACCEPTED review must have the risk's owner among its reviewers and may
not include an internal auditor, who stays independent of the risks the audit checks; the API
refuses it otherwise (KAZ_VAL_103 for an internal auditor). The owner may not be an internal
auditor either (KAZ_VAL_102). Every review sets the risk's last and next review dates. A review is never changed or deleted; a
correction is a new review.

"version" is the risk's version; without it the command reads the risk and sends the version of
that read. When someone changed the risk since that version, nothing is written and the command
says so. Only an owner or admin may record a review.

Agents and scripts pass the object as a quoted heredoc: stdin does not show in 'ps', and the
quoted 'EOF' stops the shell from expanding $ and backticks inside it:

  oba kazan compliance risk review add KRSK-07 <<'EOF'
  {"reviewedOn": "2026-12-09", "outcome": "RESIDUAL_ACCEPTED", "nextReviewOn": "2027-06-09",
   "note": "Residual MEDIUM accepted by the CISO in the weekly ISMS meeting."}
  EOF

People typing by hand write the object to a file and redirect it, because a heredoc typed at
the prompt lands in the shell history:

  oba kazan compliance risk review add KRSK-07 < review.json

` + riskRefHelp

func newRiskReviewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "review",
		Short: "Record and list the reviews of a risk",
		Long: "A review is a dated record that the risk's owner and the other reviewers looked at the risk: " +
			"the outcome, a note and the date of the next review. The reviews of a risk form its history, " +
			"newest first.\n\n" + riskRefHelp,
	}
	list := &cobra.Command{
		Use:   "list <key|id>",
		Short: "List the reviews of a risk",
		Long: "Lists the reviews of a risk, newest first: REVIEWED, OUTCOME, REVIEWERS, NEXT REVIEW and the " +
			"start of the NOTE. With --json it prints the reviews as the API sent them, the whole note " +
			"included.\n\n" + riskRefHelp + "\n\n" +
			"  oba kazan compliance risk review list KRSK-07\n" +
			"  oba kazan compliance risk review list KRSK-07 --json",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, err := session.OrganizationClient()
			if err != nil {
				return err
			}
			r, err := compliance.ResolveRisk(c, args[0])
			if err != nil {
				return err
			}
			items, err := compliance.RiskReviewItems(r)
			if err != nil {
				return err
			}
			// The risk comes from a read kept out of --json, so its reviews are the result.
			jsonresult.SetList(items)
			return compliance.PrintRiskReviews(cmd.OutOrStdout(), r.Reviews)
		},
	}
	add := &cobra.Command{
		Use:   "add <key|id> < review.json",
		Short: "Record a review of a risk from one JSON object on stdin",
		Long:  riskReviewAddHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runRiskReviewAdd(cmd, args[0])
		},
	}
	add.SetHelpFunc(fieldHelp(riskReviewAddHelp, compliance.RiskReviewFields, true))
	cmd.AddCommand(list, add)
	return cmd
}

func runRiskReviewAdd(cmd *cobra.Command, arg string) error {
	if stdinIsTerminal() {
		return errors.New("no JSON on stdin; pass one JSON object, as 'oba kazan compliance risk review add --help' shows")
	}
	data, err := terminal.ReadStdin(cmd.InOrStdin())
	if err != nil {
		return err
	}
	obj, err := terminal.ParseObject(data)
	if err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	fields, err := compliance.LoadFields(c, compliance.RiskReviewFields)
	if err != nil {
		return err
	}
	reviewed, err := compliance.ReviewRisk(c, fields, arg, data, obj)
	if err != nil {
		return err
	}
	compliance.PrintRiskReviewed(cmd.OutOrStdout(), reviewed)
	return nil
}
