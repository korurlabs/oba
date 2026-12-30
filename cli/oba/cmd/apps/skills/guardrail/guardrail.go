// Package guardrail builds the oba skills guardrail commands: the help on how to write a guardrail,
// and new, which writes a guardrail file to propose.
package guardrail

import (
	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/skills/guardrail"
)

type newOptions struct {
	guardrailType string
	category      string
	description   string
	body          string
	guardType     string
	decision      string
	patterns      []string
	event         string
	matcher       string
	script        string
	dir           string
}

var newOpts newOptions

// NewCmd builds the oba skills guardrail command.
func NewCmd() *cobra.Command {
	newOpts = newOptions{}
	var guardrailCmd = &cobra.Command{
		Use:   "guardrail",
		Short: "Write a guardrail that Claude Code and Codex enforce, and see how each provider gets it",
		Long:  guardrailHelp,
		Args:  cobra.NoArgs,
		RunE:  func(cmd *cobra.Command, _ []string) error { return cmd.Help() },
	}

	var newCmd = &cobra.Command{
		Use: "new <name> [--type PERMISSION|HOOK] [--category <category>] [--description <text>] " +
			"[--body <reason>] [--guard-type COMMAND|FILE|DOMAIN] [--decision ALLOW|ASK|DENY] " +
			"[--pattern <p>...] [--event <event>] [--matcher <tools>] [--script <file>] [--dir <dir>]",
		Short: "Write a guardrail file locally and print the line that proposes it",
		Long:  newHelp,
		Args:  cobra.ExactArgs(1),
		RunE:  runNew,
	}

	flags := newCmd.Flags()
	flags.StringVar(&newOpts.guardrailType, "type", guardrail.TypePermission, "PERMISSION or HOOK")
	flags.StringVar(&newOpts.category, "category", "SECURITY", "SECURITY, LANGUAGE, QUALITY, DATA or OTHER")
	flags.StringVar(&newOpts.description, "description", "", "what the guardrail protects, shown on the Guardrails page")
	flags.StringVar(&newOpts.body, "body", "", "the reason under the frontmatter (default: the description)")
	flags.StringVar(&newOpts.guardType, "guard-type", "", "PERMISSION: COMMAND, FILE or DOMAIN")
	flags.StringVar(&newOpts.decision, "decision", "", "PERMISSION: ALLOW, ASK or DENY")
	flags.StringArrayVar(&newOpts.patterns, "pattern", nil, "PERMISSION: a provider-neutral pattern, such as git push * (repeatable, 1 to 20)")
	flags.StringVar(&newOpts.event, "event", "", "HOOK: the event, such as PRE_TOOL_USE")
	flags.StringVar(&newOpts.matcher, "matcher", "", "HOOK: tool names joined by |, such as Bash; empty for every tool")
	flags.StringVar(&newOpts.script, "script", "", "HOOK: the script below .agents/hooks/, such as pre-bash-attribution.sh")
	flags.StringVar(&newOpts.dir, "dir", ".", "directory with the repository's layout to write the file below")
	guardrailCmd.AddCommand(newCmd)
	return guardrailCmd
}
