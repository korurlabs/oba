package page

import (
	"errors"
	"fmt"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kalkan/page"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const pageMoveHelp = `Moves the page at <path>, with every page below it, under the page at --to: at --position
among its children, counted from 0, or last without it. Moving a page inside or across root pages
needs the EDIT level on both roots. With --position and no --to, reorders a root page among the
roots, which needs the EDIT level on it.

A root page moved under a page stops being a root: its pages join the target's root, and its own
grants move there too. Each member keeps the higher of the level they held on the moved root and
the level they hold on the target's root, so a VIEW grant on the moved root becomes VIEW on the
whole target root. This needs the ADMIN role and the MANAGE level on both roots.

A refused move (such as a target below the page itself, or a slug the target already has below
it) changes nothing and exits non-zero. With --json, prints the moved page as the API sent it.

  oba kalkan page move laws --to company/legal
  oba kalkan page move engineering/plans --to engineering --position 0
  oba kalkan page move isms --position 0`

func newMoveCmd() *cobra.Command {
	var to string
	var position int
	cmd := &cobra.Command{
		Use:   "move <path>",
		Short: "Move a page under another page, or reorder a root page",
		Long:  pageMoveHelp + "\n\n" + pagePathHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			var at *int
			if cmd.Flags().Changed("position") {
				at = &position
			}
			return runMove(cmd, args[0], to, at)
		},
	}
	cmd.Flags().StringVar(&to, "to", "", "the path of the new parent page")
	cmd.Flags().IntVar(&position, "position", 0, "the position among the new siblings, from 0; left out, the page goes last")
	return cmd
}

var errNegativePosition = errors.New("--position must be 0 or more")

func runMove(cmd *cobra.Command, rawPath, rawTo string, position *int) error {
	path, err := client.NormalizeKalkanPagePath(rawPath)
	if err != nil {
		return err
	}
	to := ""
	if rawTo != "" {
		if to, err = client.NormalizeKalkanPagePath(rawTo); err != nil {
			return err
		}
	}
	if to == "" && position == nil {
		return page.ErrMoveNeedsTarget
	}
	if position != nil && *position < 0 {
		return errNegativePosition
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	moved, err := page.Move(c, path, to, position)
	if err != nil {
		return err
	}
	out := cmd.OutOrStdout()
	if to == "" {
		_, _ = fmt.Fprintf(out, "Moved root page %s to position %d\n", path, *position)
		return nil
	}
	_, _ = fmt.Fprintf(out, "Moved page %s to %s\n", path, moved.Path)
	return nil
}
