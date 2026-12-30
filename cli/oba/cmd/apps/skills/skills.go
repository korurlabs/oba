// Package skills builds the oba skills command and adds the commands of each Skills domain, one package
// per domain under cmd/apps/skills.
package skills

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/skills/agentreview"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/agentrun"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/githook"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/guardrail"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/hook"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/install"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/lessons"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/pack"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/propose"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/repository"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/seed"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/sender"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/signingkey"
	"github.com/korurlabs/oba-cli/cmd/apps/skills/statusline"
	installer "github.com/korurlabs/oba-cli/internal/apps/skills/install"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
)

// NewCmd builds the oba skills command with its subcommands.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "skills",
		Short: "Skills: the agent config of Claude Code, delivered as signed releases",
		Long: "Skills keeps the agent config of the organization's repositories (rules, skills, hooks and " +
			"settings of Claude Code) and delivers it to each checkout as a signed release. 'oba skills seed' " +
			"imports it, 'oba skills repository add' connects a repository that has no agent config yet, " +
			"'oba skills pack required' makes every repository compose a pack, 'oba skills install' " +
			"sets a machine up, 'oba skills launch' and the hooks put the release in place for every session, " +
			"and 'oba skills propose' sends a change of it for review. 'oba skills agent-run' is what an agent's " +
			"session works a run with, and 'oba skills agent-review' what the reviewer agent's session posts its " +
			"review of a pull request, decides a version of an agent's plan and decides a proposed config " +
			"change with.\n\n" +
			"seed, pack, repository and signing-keys act as you, in the current organization, with the sign-in of " +
			"'oba login'. " +
			"The commands that run in sessions and in the background (sync, refresh, launch, watch, hook, " +
			"sender, lessons, propose, agent-run, agent-review) send the machine token instead: " + machine.EnvToken + ", else the one " +
			"in your Kagi personal environment. They call OBA_API_URL, else the production API.\n\n" +
			"In a cloud run (" + machine.EnvRemote + "=true, or the marker /etc/oba-skills/cloud) they send no token: " +
			"the egress proxy of the cloud environment adds the environment's network secret. They call the host " +
			"of the marker's skills_host= line, else OBA_API_URL, else the production API. At Stop the record hook " +
			"waits up to 20 seconds for the session's last events to reach Skills. A 401 names the network secret " +
			"instead of the machine token, and the sender keeps the queue.",
	}
	cmd.AddCommand(delivery.NewCmds()...)
	cmd.AddCommand(
		hook.NewCmd(),
		githook.NewCmd(),
		statusline.NewCmd(),
		install.NewCmd(),
		seed.NewCmd(),
		pack.NewCmd(),
		repository.NewCmd(),
		propose.NewCmd(),
		lessons.NewCmd(),
		guardrail.NewCmd(),
		sender.NewCmd(),
		signingkey.NewCmd(),
		agentrun.NewCmd(),
		agentreview.NewCmd(),
	)
	return cmd
}

// LaunchName is the name under which the oba binary is the wrapper the VS Code extension starts
// Claude Code through; 'oba skills install' links it to oba.
const LaunchName = installer.LaunchName

// ExecuteLaunch runs oba as LaunchName.
func ExecuteLaunch(args []string) {
	delivery.ExecuteLaunch(args)
}
