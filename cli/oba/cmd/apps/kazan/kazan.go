// Package kazan builds the oba kazan command and adds the commands of each Kazan domain, one
// package per domain under cmd/apps/kazan.
package kazan

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/kazan/attachment"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/backlog"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/backup"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/board"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/boardflag"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/comment"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/label"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/member"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/milestone"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/playbook"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/pr"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/project"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/roadmap"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/runbook"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/sprint"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/ticket"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/updates"
	"github.com/korurlabs/oba-cli/cmd/apps/kazan/vulnerability"
)

// NewCmd builds the oba kazan command with its subcommands and the persistent --board flag.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "kazan",
		Short: "Kazan: the boards, tickets and sprints of your organization",
		Long: "Kazan plans the work of the current organization on boards: tickets, sprints, milestones, the " +
			"roadmap, the daily updates of its members and the pull requests shared in its PR channel.\n\n" +
			"Commands that act on one board take it from --board, else from the default board chosen with " +
			"'oba kazan board use <board>' for the current organization. The compliance score and the " +
			"vulnerabilities belong to the organization, not to a board: 'oba kazan compliance' reads the " +
			"score and manages its controls, 'oba kazan vulnerability' manages the vulnerabilities, 'oba kazan " +
			"runbook' the runbooks drills follow and 'oba kazan playbook' the playbooks that order runbooks for " +
			"one scenario; all four ignore --board. 'oba kazan backup' reads the backup " +
			"sources of the organization and the compliance asset each follows, and ignores --board too.",
	}
	boardflag.Add(cmd)
	cmd.AddCommand(
		board.NewCmd(),
		ticket.NewCmd(),
		comment.NewCmd(),
		attachment.NewCmd(),
		label.NewCmd(),
		backlog.NewCmd(),
		project.NewCmd(),
		member.NewCmd(),
		sprint.NewCmd(),
		milestone.NewCmd(),
		roadmap.NewCmd(),
		updates.NewCmd(),
		pr.NewCmd(),
		compliance.NewCmd(),
		vulnerability.NewCmd(),
		runbook.NewCmd(),
		playbook.NewCmd(),
		backup.NewCmd(),
	)
	return cmd
}
