// Package pack builds oba skills pack, which changes the packs of the organization as the signed-in
// user.
package pack

import (
	"errors"
	"fmt"
	"io"
	"net/http"
	"sort"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/skills/packlookup"
	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

type requiredOptions struct {
	off bool
}

var requiredOpts requiredOptions

type createOptions struct {
	parent      string
	description string
}

var createOpts createOptions

// NewCmd builds the oba skills pack command.
func NewCmd() *cobra.Command {
	requiredOpts = requiredOptions{}
	createOpts = createOptions{}
	var packCmd = &cobra.Command{
		Use:   "pack",
		Short: "Change the packs of the organization in Skills (OWNER)",
		Long: `A pack is a named set of agent config that repositories compose. These commands act as you, in
the organization --org names, else the chosen one, with the sign-in of oba login (or OBA_TOKEN).`,
		Args: cobra.NoArgs,
		RunE: func(cmd *cobra.Command, _ []string) error { return cmd.Help() },
	}

	var requiredCmd = &cobra.Command{
		Use:   "required <name> [--off]",
		Short: "Make every repository of the organization compose a pack, or stop it (OWNER)",
		Long: `Marks the pack <name> required: every repository of the organization composes it, ahead of
the repository's own packs. --off marks it not required, so only the repositories that list the
pack compose it.

Skills checks every active repository whose composition changes and releases each one, all in one
transaction. When the change breaks a rule, such as a pack below a required one overriding one of
its items, nothing changes and the error lists every violation. Marking a pack the state it
already has creates no release.

Only an OWNER of the organization may do this. It prints the pack, its new state and the number of
releases created; --json prints Skills' answer: packId, required and releaseCount.`,
		Args: cobra.ExactArgs(1),
		RunE: runRequired,
	}

	requiredCmd.Flags().BoolVar(&requiredOpts.off, "off", false, "mark the pack not required, so only the repositories that list it compose it")
	packCmd.AddCommand(requiredCmd)

	var createCmd = &cobra.Command{
		Use:   "create <name> [--parent <name|id>] [--description <text>]",
		Short: "Create a pack, or a child pack of another (OWNER)",
		Long: `Creates the pack <name> without versions: lowercase letters, digits and hyphens, at most 60.
--parent makes it a child pack of that pack, given by name or id; an unknown name exits 2 and lists
the packs there are, and a name that matches several packs with case ignored is refused with their
ids, both before anything is sent. A name the organization already has is refused.

Only an OWNER of the organization may do this. It prints the pack and its id; --json prints Skills'
answer: the pack.`,
		Args: cobra.ExactArgs(1),
		RunE: runCreate,
	}

	createCmd.Flags().StringVar(&createOpts.parent, "parent", "", "the parent pack, by name or id (default: a root pack)")
	createCmd.Flags().StringVar(&createOpts.description, "description", "", "what the pack is for, plain text")
	packCmd.AddCommand(createCmd)
	return packCmd
}

// runCreate creates a pack. A --parent is turned into a pack id first, so an unknown or ambiguous
// parent stops the command before the pack is created.
//
// Example: `oba skills pack create web --parent base` prints `Created pack web (p-web), a child of base.`
func runCreate(cmd *cobra.Command, args []string) error {
	name := strings.TrimSpace(args[0])
	parentFlagValue := strings.TrimSpace(createOpts.parent)
	if cmd.Flags().Changed("parent") && parentFlagValue == "" {
		return errors.New("--parent is empty; give a pack name or id, or leave it out for a root pack")
	}
	api, err := client.ForOrganization()
	if err != nil {
		return err
	}
	var parent client.Pack
	if parentFlagValue != "" {
		packs, err := api.Packs(cmd.Context())
		if err != nil {
			return err
		}
		if parent, err = packlookup.FindPackByIDThenExactNameThenNameIgnoringCase(packs, parentFlagValue); err != nil {
			return err
		}
	}
	created, err := api.CreatePack(cmd.Context(), name, strings.TrimSpace(createOpts.description), parent.ID)
	if err != nil {
		return explainCreateRefusal(err, name)
	}
	if jsonout.Enabled() {
		return jsonresult.Set(created.Answer)
	}
	line := fmt.Sprintf("Created pack %s (%s)", guardrail.OneLine(created.Pack.Name), created.Pack.ID)
	if parent.ID != "" {
		line += ", a child of " + guardrail.OneLine(parent.Name)
	}
	_, _ = fmt.Fprintln(cmd.OutOrStdout(), line+".")
	return nil
}

// explainCreateRefusal says why Skills refused the new pack: a name taken, or a parent deleted since
// it was looked up. Any other refusal is explained as for every change of a pack.
func explainCreateRefusal(err error, name string) error {
	switch {
	case client.IsCode(err, client.CodePackNameTaken):
		return fmt.Errorf("not created: the organization already has a pack named %q: %w", guardrail.OneLine(name), err)
	case client.IsCode(err, client.CodeNotFound):
		return fmt.Errorf("not created: the parent pack no longer exists in this organization: %w", err)
	}
	return explainRefusal(err, "create a pack")
}

func runRequired(cmd *cobra.Command, args []string) error {
	name := strings.TrimSpace(args[0])
	api, err := client.ForOrganization()
	if err != nil {
		return err
	}
	packs, err := api.Packs(cmd.Context())
	if err != nil {
		return err
	}
	pack, err := packNamed(packs, name)
	if err != nil {
		return err
	}
	result, err := api.SetPackRequired(cmd.Context(), pack.ID, !requiredOpts.off)
	if err != nil {
		return explainRefusal(err, "mark a pack required or not required")
	}
	if jsonout.Enabled() {
		return jsonresult.SetValue(result)
	}
	printRequired(cmd.OutOrStdout(), pack.Name, result)
	return nil
}

// packNamed finds the pack of that name. Names are unique in an organization, so the error of an
// unknown name lists every pack the user could have meant.
func packNamed(packs []client.Pack, name string) (client.Pack, error) {
	names := make([]string, 0, len(packs))
	for _, pack := range packs {
		if pack.Name == name {
			return pack, nil
		}
		names = append(names, guardrail.OneLine(pack.Name))
	}
	if len(names) == 0 {
		return client.Pack{}, fmt.Errorf("the organization has no pack named %q: it has no packs yet", name)
	}
	sort.Strings(names)
	return client.Pack{}, fmt.Errorf("the organization has no pack named %q; its packs are: %s", name, strings.Join(names, ", "))
}

func printRequired(w io.Writer, name string, result client.PackRequired) {
	state := "not required"
	if result.Required {
		state = "required"
	}
	releases := "no release"
	switch {
	case result.ReleaseCount == 1:
		releases = "1 release"
	case result.ReleaseCount > 1:
		releases = fmt.Sprintf("%d releases", result.ReleaseCount)
	}
	_, _ = fmt.Fprintf(w, "Pack %s (%s): %s, %s created.\n", name, result.PackID, state, releases)
}

// explainRefusal says why Skills refused the change: a 403 of this call means the user is not an
// OWNER, since listing the packs before it needs only a membership, and a refusal with violations
// lists each one. Any other error is returned as it is. action names the change in the message.
func explainRefusal(err error, action string) error {
	var apiErr *client.APIError
	if !errors.As(err, &apiErr) {
		return err
	}
	if apiErr.Status == http.StatusForbidden {
		return fmt.Errorf("only an OWNER of the organization may %s: %w", action, err)
	}
	return client.WithViolations(err)
}
