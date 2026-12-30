// Package propose builds oba skills propose, which proposes a change of a checkout's delivered
// config to Skills for review.
package propose

import (
	"bufio"
	"errors"
	"fmt"
	"io"
	"os"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/skills/packlookup"
	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/propose"
)

// proposeTimeout bounds the token lookup and the proposal call; the server validates and
// stores the whole change in one transaction.

type proposeOptions struct {
	reason string
	from   string
	remove []string
	dryRun bool
	pack   string
}

var proposeOpts proposeOptions

// NewCmd builds the oba skills propose command.
func NewCmd() *cobra.Command {
	proposeOpts = proposeOptions{}
	var proposeCmd = &cobra.Command{
		Use:   "propose [--reason <text>] [--from <dir>] [--remove <path>...] [<path>...]",
		Short: "Propose a change of the delivered config for review in Skills",
		Long: `Collects the config files changed against the release this checkout runs and proposes them
in Skills as one change, in review at once. A path is a delivered file you edited, replaced or
deleted, or a new file at a path Skills delivers; a directory stands for every config file below it.
Without paths it proposes every changed delivered path and every new config file.

A session agent may not edit delivered paths in place. It writes the new files below a scratch
directory with the repository's layout and passes it as --from; a path named then is a path of
the repository, read from that directory. --remove names a delivered path to remove.

The CLI refuses locally what Skills would refuse: paths off the allow-list, links at a SKILL.md, a
hook or the settings, links that leave the repository or end at nothing, paths that differ only
in letter case, files that break a size limit (unless the release already held them over it and
they do not grow), and settings that hold hooks or permissions.allow, ask or deny. Skills generates
those keys from the guardrails: to change one, write a guardrail with oba skills guardrail new and
propose its file (see oba skills guardrail --help). Without --reason it asks for one (10 to 1000
characters) when run in a terminal.

Each path goes to the pack that delivered it. --pack names the pack every path goes to instead,
by name or id, so a child pack overrides a file its parent pack delivers: in a repository that
composes oba, a child of korur, --pack oba proposes a change of a korur file into oba, and the
reviewer compares it with korur's file. Skills refuses a pack the release does not compose, and one
that is neither the pack that delivered a path nor a child of it. When the parent changed the file
since your release, Skills refuses the override as stale: sync and propose again. Resolving the name
reads the organization's packs as the user of 'oba login'.`,
		RunE: runPropose,
	}

	flags := proposeCmd.Flags()
	flags.StringVar(&proposeOpts.reason, "reason", "", "why the change is needed, 10 to 1000 characters; the reviewer reads it")
	flags.StringVar(&proposeOpts.from, "from", "", "directory with the repository's layout to read the named paths from, instead of the checkout")
	flags.StringArrayVar(&proposeOpts.remove, "remove", nil, "delivered path to remove (repeatable)")
	flags.BoolVar(&proposeOpts.dryRun, "dry-run", false, "list and check the changes without sending them")
	flags.StringVar(&proposeOpts.pack, "pack", "", "pack name or id every path goes to, to override a parent pack's file from a child pack")
	return proposeCmd
}

func runPropose(cmd *cobra.Command, args []string) error {
	checkout, err := delivery.CurrentCheckout()
	if err != nil {
		return err
	}
	if checkout.Kind != delivery.Delivered {
		return delivery.NotDelivered(checkout)
	}
	d, err := delivery.Open(cmd.Context(), checkout, false)
	if err != nil {
		return err
	}
	src, state, changes, err := propose.Gather(cmd.Context(), checkout, d, args, proposeOpts.remove, proposeOpts.from)
	if err != nil {
		return err
	}
	release := src.Release.Number
	w := cmd.OutOrStdout()
	if len(changes) == 0 {
		return fmt.Errorf("nothing changed against config release %d of %s", release, checkout.Name(state))
	}
	_, _ = fmt.Fprintf(w, "%d changes against config release %d of %s:\n", len(changes), release, checkout.Name(state))
	for _, line := range propose.Describe(changes) {
		_, _ = fmt.Fprintln(w, "  "+line)
	}
	if err := propose.Check(src, changes); err != nil {
		return err
	}
	targetPackID, err := resolveTargetPack(cmd)
	if err != nil {
		return err
	}
	if proposeOpts.dryRun {
		_, _ = fmt.Fprintln(w, "Dry run: Skills would accept these paths; nothing was sent.")
		return nil
	}

	reason, err := proposalReason(cmd.InOrStdin(), w)
	if err != nil {
		return err
	}
	remote := state.RequestRemote
	if remote == "" {
		if remote, _, err = checkout.Remotes(); err != nil {
			return err
		}
	}
	request, err := propose.Request(remote, release, reason, changes)
	if err != nil {
		return err
	}
	request.TargetPackID = targetPackID
	proposal, err := propose.Send(cmd.Context(), request)
	if err != nil {
		return propose.Explain(err, release)
	}
	printProposal(w, proposal, release)
	return nil
}

// resolveTargetPack turns --pack into the id of exactly one pack of the organization, with the
// lookup `oba skills repository add --pack` uses, so an unknown or ambiguous pack stops the command
// before anything is sent. Without --pack it reads nothing and returns no id: each path then goes
// to the pack that delivered it.
//
// Example: `--pack oba` in an organization with the packs korur and oba gives the id of oba;
// `--pack frontend` there exits 2 and lists korur and oba.
func resolveTargetPack(cmd *cobra.Command) (string, error) {
	if !cmd.Flags().Changed("pack") {
		return "", nil
	}
	api, err := client.ForOrganization()
	if err != nil {
		return "", err
	}
	organizationPacks, err := api.Packs(cmd.Context())
	if err != nil {
		return "", err
	}
	pack, err := packlookup.FindPackByIDThenExactNameThenNameIgnoringCase(organizationPacks, proposeOpts.pack)
	if err != nil {
		return "", err
	}
	return pack.ID, nil
}

// proposalReason is --reason, else a line read from a terminal.
func proposalReason(in io.Reader, w io.Writer) (string, error) {
	reason := strings.TrimSpace(proposeOpts.reason)
	if reason == "" {
		if !interactive(in) {
			return "", errors.New("pass --reason <text>: why the change is needed, 10 to 1000 characters")
		}
		_, _ = fmt.Fprint(w, "Why is this change needed? (10 to 1000 characters, for the reviewer): ")
		line, err := bufio.NewReader(in).ReadString('\n')
		if err != nil && !errors.Is(err, io.EOF) {
			return "", fmt.Errorf("read the reason: %w", err)
		}
		reason = strings.TrimSpace(line)
	}
	return reason, propose.CheckReason(reason)
}

// interactive reports whether the reason can be asked for: stdin is a terminal, or a reader a
// test hands in.
func interactive(in io.Reader) bool {
	file, ok := in.(*os.File)
	if !ok {
		return true
	}
	info, err := file.Stat()
	return err == nil && info.Mode()&os.ModeCharDevice != 0
}

func printProposal(w io.Writer, proposal client.Proposal, release int) {
	_, _ = fmt.Fprintf(w, "Proposal %d of %s is in review: %s\n", proposal.Number, proposal.Name, proposal.ReviewURL)
	if proposal.ExecutableChange {
		_, _ = fmt.Fprintln(w, "It changes an executable file, so an OWNER other than you approves it.")
	} else {
		_, _ = fmt.Fprintln(w, "An ADMIN or OWNER other than you approves it.")
	}
	_, _ = fmt.Fprintf(w, "Until a release carries it, this checkout runs config release %d, and `oba skills sync` puts the delivered files back.\n", release)
}
