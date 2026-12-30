package agentrun

import (
	"errors"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/skills/agentrun"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/exitcode"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// exitTicketStartRefused ends start-ticket for every refusal by the API. The other run commands
// exit 2, 3 or 4 for some of them, which a session reads as a fact about its own run. Here most
// refusals concern only the ticket, so one status covers all and the printed code tells them apart.
const exitTicketStartRefused = 1

// newStartTicketCmd builds the command with which a duty run starts work on a ticket it made.
func newStartTicketCmd() *cobra.Command {
	var runID, ticketID string
	cmd := &cobra.Command{
		Use:   "start-ticket",
		Short: "Start work on a ticket a duty run made",
		Long: "Asks Skills to start work on ticket --ticket, which the agent made during its running duty run --id: " +
			"Skills puts the agent on the ticket and queues a plan run for it. The ticket must be new: in TODO, never " +
			"assigned to anyone and without an earlier run.\n\n" +
			"--ticket takes the ticket's id, which is 'id' in the output of 'oba kazan ticket create --json', or " +
			"'.ticket.id' when attachments were given. A key is not accepted, because the machine token cannot " +
			"resolve one.\n\n" +
			"The plan of the ticket may name only the repository of the duty. 'plan' refuses any other with " +
			"KAY_AGW_055, and that refusal names no repository.\n\n" +
			"A person sets how many tickets the duty may start in 7 days. The default is 0, which starts none " +
			"(KAY_DTY_009).\n\n" +
			"Known limit: a ticket does not record which run made it, so a ticket that another run of the same " +
			"agent made during this duty run is accepted too.\n\n" +
			"The call is sent once. A repeat after an answer that never came (a timeout or a 5xx) starts nothing " +
			"twice: KAY_DTY_012 then means that the ticket was started before, and KAY_DTY_009 can mean the same, " +
			"when the first call used the last start the duty had left.\n\n" +
			"Unlike the other subcommands, start-ticket exits 1 for every refusal by the API, and the printed code " +
			"says what the refusal concerns. KAY_AGW_001, KAY_AGW_012, KAY_AGW_019, KAY_AGW_053 and KAY_AGW_054 " +
			"mean that the duty run itself must stop. With any other code the ticket was refused and the duty run " +
			"can go on, except that these answers say nothing about the ticket: a 400 (the run id is not a UUID), " +
			"KAY_SEC_003 (the machine token), GEN_SEC_002, ORG_SEC_001, ORG_SEC_003, ORG_SEC_005 and APP_SEC_001 " +
			"(the agent's access), a 5xx, and an answer without a code.\n\n" +
			"With --json a started ticket prints null, as the API answers without data.\n\n" +
			"  oba skills agent-run start-ticket --id <duty run> --ticket <ticket id>",
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error {
			return runStartTicket(cmd, runID, ticketID)
		},
	}
	cmd.Flags().StringVar(&runID, "id", "", "the duty run (required)")
	cmd.Flags().StringVar(&ticketID, "ticket", "", "the id of the ticket to start, a UUID and not its key (required)")
	return cmd
}

func runStartTicket(cmd *cobra.Command, runID, ticketID string) error {
	runID, err := required("--id", runID)
	if err != nil {
		return err
	}
	ticketID, err = required("--ticket", ticketID)
	if err != nil {
		return err
	}
	if !userinput.IsID(ticketID) {
		return errors.New("--ticket must be the ticket's id (a UUID), not its key")
	}
	api, err := agentrun.Connect(cmd.Context())
	if err != nil {
		return err
	}
	data, err := agentrun.StartTicket(cmd.Context(), api, runID, ticketID)
	if err != nil {
		return endOnRefusal(cmd, err)
	}
	if err := jsonresult.Set(data); err != nil {
		return err
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Work on ticket %s started; its plan run is queued.\n", ticketID)
	return nil
}

// endOnRefusal prints a refusal by the API itself and ends the command with exitTicketStartRefused,
// since the root command would exit 2 on a 404 and 3 on a 403. An error without an answer of the
// API, such as a failed connection, is returned as it is: the root command prints it and exits 1.
func endOnRefusal(cmd *cobra.Command, err error) error {
	var refused *client.APIError
	if !errors.As(err, &refused) {
		return err
	}
	_, _ = fmt.Fprintln(cmd.ErrOrStderr(), "Error:", err)
	return &exitcode.Error{Code: exitTicketStartRefused}
}
