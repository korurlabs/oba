// Package repository builds oba skills repository, which connects repositories of the organization
// to Skills as the signed-in user.
package repository

import (
	"github.com/spf13/cobra"
)

type addOptions struct {
	name  string
	packs []string
}

var addOpts addOptions

type packsOptions struct {
	packs []string
}

var packsOpts packsOptions

// NewCmd builds the oba skills repository command.
func NewCmd() *cobra.Command {
	addOpts = addOptions{}
	packsOpts = packsOptions{}
	var repositoryCmd = &cobra.Command{
		Use:     "repository",
		Aliases: []string{"repo"},
		Short:   "Connect repositories of the organization to Skills and set their packs",
		Long: `A repository Skills delivers to receives the organization's required packs as signed releases.
These commands act as you, in the organization --org names, else the chosen one, with the sign-in
of oba login (or OBA_TOKEN).`,
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error { return cmd.Help() },
	}

	var addCmd = &cobra.Command{
		Use:   "add [<remote>] [--name <name>] [--pack <name>]...",
		Short: "Connect a repository by its git remote and build its first release (OWNER)",
		Long: `Connects the repository of <remote>, an HTTPS or SSH git remote, to Skills. Without <remote> it
takes the origin remote of the checkout you are in. Credentials in the remote are dropped and an
ssh host alias is resolved before it is sent, as the seed does.

Skills adds the repository and, in the same transaction, builds its first release from the
organization's required packs plus the packs --pack names, which the repository composes at its
root in the order given. Each --pack is a pack name or id of the organization; an unknown name
exits 2 and lists the packs there are, a name that matches several packs with case ignored is
refused with their ids, and a pack given twice is refused, all before anything is sent. While no
pack the repository would compose, nor a pack above one, has an approved version, Skills refuses and
connects nothing: pass a pack with an approved version, or mark one required. A remote the
organization already has, active or archived, is refused too. When the composition breaks a rule,
the error lists every violation and nothing is connected.

Only an OWNER of the organization may do this. It does not sync: run oba skills sync in a checkout
of the repository to deliver the release. It prints the repository, its remote and the release;
--json prints Skills' answer: repository and release. Exit status 0 on success, 2 for a pack the
organization does not have, 1 on any other error.`,
		Args: cobra.MaximumNArgs(1),
		RunE: runAdd,
	}

	addCmd.Flags().StringVar(&addOpts.name, "name", "", "the repository's name in Skills (default: the last part of the remote)")
	addCmd.Flags().StringArrayVar(&addOpts.packs, "pack", nil, "a pack the repository composes at its root, by name or id; repeat for more")
	repositoryCmd.AddCommand(addCmd)

	var packsCmd = &cobra.Command{
		Use:   "packs <remote> [--pack <name|id>]...",
		Short: "List the packs a connected repository composes, or replace them (OWNER to replace)",
		Long: `Without --pack, lists the packs the repository of <remote> composes, in order: the
organization's required packs, then the repository's own, each with its folder.

With --pack, replaces the repository's own packs with exactly the packs named, at the repository
root, in the order given; a pack mounted in a folder is set in the Skills web app. Each --pack is a
pack name or id; an unknown or ambiguous pack, or one given twice, changes nothing. Skills releases
the repository in the same transaction; an unchanged list creates no release, and while nothing it
composes has an approved version the packs are stored without one. When the list breaks a rule,
the error lists every violation and nothing changes. Only an OWNER may replace the packs.

<remote> is the git remote of a connected repository in any form (https, ssh, or host/owner/name
as this command prints it); only the repository stored with exactly that remote is used. It
prints the packs; --json prints Skills' answer: repositoryId, packs and release. Exit status 2 for a
repository or pack the organization does not have.`,
		Args: cobra.ExactArgs(1),
		RunE: runPacks,
	}

	packsCmd.Flags().StringArrayVar(&packsOpts.packs, "pack", nil, "a pack the repository composes at its root, by name or id; repeat for more")
	repositoryCmd.AddCommand(packsCmd)
	return repositoryCmd
}
