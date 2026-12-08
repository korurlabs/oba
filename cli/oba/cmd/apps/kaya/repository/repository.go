// Package repository builds oba kaya repository, which connects repositories of the organization
// to Kaya as the signed-in user.
package repository

import (
	"github.com/spf13/cobra"
)

type addOptions struct {
	name string
}

var addOpts addOptions

// NewCmd builds the oba kaya repository command.
func NewCmd() *cobra.Command {
	addOpts = addOptions{}
	var repositoryCmd = &cobra.Command{
		Use:     "repository",
		Aliases: []string{"repo"},
		Short:   "Connect repositories of the organization to Kaya (OWNER)",
		Long: `A repository Kaya delivers to receives the organization's required packs as signed releases.
These commands act as you, in the organization --org names, else the chosen one, with the sign-in
of oba login (or OBA_TOKEN).`,
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error { return cmd.Help() },
	}

	var addCmd = &cobra.Command{
		Use:   "add [<remote>] [--name <name>]",
		Short: "Connect a repository by its git remote and build its first release (OWNER)",
		Long: `Connects the repository of <remote>, an HTTPS or SSH git remote, to Kaya. Without <remote> it
takes the origin remote of the checkout you are in. Credentials in the remote are dropped and an
ssh host alias is resolved before it is sent, as the seed does.

Kaya adds the repository and, in the same transaction, builds its first release from the
organization's required packs. While no required pack has an approved version, Kaya refuses and
connects nothing: mark a pack required and approve a version of it first. A remote the
organization already has, active or archived, is refused too. When the composition breaks a rule,
the error lists every violation and nothing is connected.

Only an OWNER of the organization may do this. It does not sync: run oba kaya sync in a checkout
of the repository to deliver the release. It prints the repository, its remote and the release;
--json prints Kaya's answer: repository and release. Exit status 0 on success, 1 on any error.`,
		Args: cobra.MaximumNArgs(1),
		RunE: runAdd,
	}

	addCmd.Flags().StringVar(&addOpts.name, "name", "", "the repository's name in Kaya (default: the last part of the remote)")
	repositoryCmd.AddCommand(addCmd)
	return repositoryCmd
}
