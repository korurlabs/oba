// Package kaya builds the oba kaya command and adds the commands of each Kaya domain, one package
// per domain under cmd/apps/kaya.
package kaya

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/kaya/agentreview"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/agentrun"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/delivery"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/githook"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/guardrail"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/hook"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/install"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/lessons"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/pack"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/propose"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/repository"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/seed"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/sender"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/signingkey"
	"github.com/korurlabs/oba-cli/cmd/apps/kaya/statusline"
	installer "github.com/korurlabs/oba-cli/internal/apps/kaya/install"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/machine"
)

// NewCmd builds the oba kaya command with its subcommands. It also answers to skills, the name
// the group moves to: machine setup already writes oba skills into the git hooks, the shell
// function, the drop-in and the launcher, so that they keep working once the kaya name is gone.
func NewCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:     "kaya",
		Aliases: []string{"skills"},
		Short:   "Kaya: the agent config of Claude Code, delivered as signed releases",
		Long: "Kaya keeps the agent config of the organization's repositories (rules, skills, hooks and " +
			"settings of Claude Code) and delivers it to each checkout as a signed release. 'oba kaya seed' " +
			"imports it, 'oba kaya repository add' connects a repository that has no agent config yet, " +
			"'oba kaya pack required' makes every repository compose a pack, 'oba kaya install' " +
			"sets a machine up, 'oba kaya launch' and the hooks put the release in place for every session, " +
			"and 'oba kaya propose' sends a change of it for review. 'oba kaya agent-run' is what an agent's " +
			"session works a run with, and 'oba kaya agent-review' what the reviewer agent's session posts its " +
			"review of a pull request, decides a version of an agent's plan, decides a proposed config " +
			"change and judges a proposed marketing action with.\n\n" +
			"seed, pack, repository and signing-keys act as you, in the current organization, with the sign-in of " +
			"'oba login'. " +
			"The commands that run in sessions and in the background (sync, refresh, launch, watch, hook, " +
			"sender, lessons, propose, agent-run, agent-review) send the machine token instead: " + machine.EnvToken + ", else the one " +
			"in your Kagi personal environment. They call OBA_API_URL, else the production API.\n\n" +
			"In a cloud run (" + machine.EnvRemote + "=true, or the marker /etc/oba-skills/cloud) they send no token: " +
			"the egress proxy of the cloud environment adds the environment's network secret. They call the host " +
			"of the marker's skills_host= line, else OBA_API_URL, else the production API. At Stop the record hook " +
			"waits up to 20 seconds for the session's last events to reach Kaya. A 401 names the network secret " +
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

// KayaLaunchName is the launcher name of an install under the former kaya name.
const KayaLaunchName = installer.KayaLaunchName

// ExecuteLaunch runs oba as LaunchName.
func ExecuteLaunch(args []string) {
	delivery.ExecuteLaunch(args)
}
