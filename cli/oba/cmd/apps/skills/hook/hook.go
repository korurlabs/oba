// Package hook builds oba skills hook, the Claude Code hooks of config delivery and of the
// recorder, which Skills' managed settings drop-in registers; oba skills install --managed renders it.
package hook

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/skills/hook"
)

// NewCmd builds the oba skills hook command.
func NewCmd() *cobra.Command {
	return &cobra.Command{
		Use:   "hook <session-start|session-end|pre-tool-use|post-tool-use|user-prompt-submit|plan-gate|record>",
		Short: "Claude Code hooks of config delivery and capture (registered by Skills' managed settings drop-in)",
		Long: "Read the hook event on stdin. session-start reports the session's config release and, when " +
			"Claude Code was not started by oba skills launch, syncs first, adds the plan feedback a session that " +
			"ended on the branch left, and refreshes .skills/lessons.md and names the lessons new since the last session; " +
			"in a checkout not cut over it only names the repository's lessons new since the last session there and writes nothing; " +
			"session-end activates a staged release once the checkout has no other " +
			"session; pre-tool-use refuses tools without a verified release and edits of delivered paths, and " +
			"runs the checkout's hook dispatcher when neither the project settings nor the user-level guard launcher do, in a cloud run " +
			"only in a checkout Skills delivers to, and refuses nothing of its own in a checkout not cut over; in a cloud run it also " +
			"refuses those tools while the repository list cannot be fetched, as Skills cannot tell whether the checkout is guarded; post-tool-use and " +
			"user-prompt-submit add the plan feedback oba skills watch fetched for the session; plan-gate, before ExitPlanMode outside " +
			"a cloud run, first refuses the call with the plan's link in Skills and then holds the next call of the same plan until a " +
			"reviewer decides in Skills (for at most 15 minutes, then the plan dialog decides), and after ExitPlanMode records in Skills " +
			"that the plan was approved in the terminal; any failure leaves the call to the plan dialog; record queues the event for Skills in a " +
			"checkout one of whose remotes is on the organization's repository list, as this machine last fetched it. " +
			"Besides plan-gate, only session-start calls Skills (without oba skills launch to sync, and " +
			"for at most 2 seconds each for plan feedback and for lessons). In a cloud run record also sends the session's queue " +
			"after Stop (for at most 20 seconds) and SessionEnd (1 second), and a hook that finds no cached repository list " +
			"fetches it (session-start for at most 60 seconds, ending all its calls to Skills within 80 seconds, the others for at most " +
			"3 seconds). An error of the hook itself never blocks Claude Code. " +
			"Skills' managed settings drop-in registers every one of them; oba skills install --managed renders it.",
		Args:      cobra.ExactArgs(1),
		ValidArgs: hook.Names,
		RunE: func(cmd *cobra.Command, args []string) error {
			return hook.Run(cmd.Context(), args[0], cmd.InOrStdin(), cmd.OutOrStdout(), cmd.ErrOrStderr())
		},
	}
}
