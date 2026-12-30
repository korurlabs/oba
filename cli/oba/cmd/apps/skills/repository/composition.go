package repository

import (
	"errors"
	"fmt"
	"io"
	"net/http"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/skills/packlookup"
	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/seed"
	dojoclient "github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

// runPacks prints the packs a connected repository composes or, with --pack, replaces its own
// packs with exactly those, at its root and in flag order. Both the repository and every pack are
// found before the replace is sent, so an unknown or ambiguous one changes nothing.
//
// Example: `oba skills repository packs github.com/o/api --pack korur --pack web` makes api compose
// korur then web, after the organization's required packs.
func runPacks(cmd *cobra.Command, args []string) error {
	api, err := client.ForOrganization()
	if err != nil {
		return err
	}
	repository, err := findConnectedRepository(cmd, api, args[0])
	if err != nil {
		return err
	}
	var answer client.RepositoryPacks
	if len(packsOpts.packs) == 0 {
		answer, err = api.RepositoryPacks(cmd.Context(), repository.ID)
	} else {
		answer, err = replacePacks(cmd, api, repository.ID)
	}
	if err != nil {
		return err
	}
	if jsonout.Enabled() {
		return jsonresult.Set(answer.Answer)
	}
	printPacks(cmd.OutOrStdout(), repository, answer)
	return nil
}

// replacePacks turns the --pack values into pack ids and sends them as the repository's new pack
// list, each at the repository root.
func replacePacks(cmd *cobra.Command, api *client.Client, repositoryID string) (client.RepositoryPacks, error) {
	organizationPacks, err := api.Packs(cmd.Context())
	if err != nil {
		return client.RepositoryPacks{}, err
	}
	packIDs, err := packlookup.FindPackForEveryPackFlag(organizationPacks, packsOpts.packs)
	if err != nil {
		return client.RepositoryPacks{}, err
	}
	items := make([]client.RepositoryPackItem, len(packIDs))
	for i, packID := range packIDs {
		items[i] = client.RepositoryPackItem{PackID: packID}
	}
	answer, err := api.ReplaceRepositoryPacks(cmd.Context(), repositoryID, items)
	if err != nil {
		return client.RepositoryPacks{}, explainReplaceRefusal(err)
	}
	return answer, nil
}

// findConnectedRepository finds the one repository of the organization whose stored remote is the
// remote given, cleaned and with its ssh host alias resolved as add sends it, then normalized to
// host/owner/name as Skills stores it; a remote without a scheme is read as https. Only an exact
// match counts, since the packs of the repository found are replaced.
//
// Example: "git@github.com:o/api.git" and "https://github.com/O/api" both find the repository
// stored as github.com/o/api, and "github.com/o/ap" finds nothing and exits 2.
func findConnectedRepository(cmd *cobra.Command, api *client.Client, remoteArg string) (client.Repository, error) {
	given := strings.TrimSpace(remoteArg)
	if given == "" {
		return client.Repository{}, errors.New("the remote is empty; give the git remote of a connected repository")
	}
	resolved, warning := seed.NewRemoteResolver().Resolve(seed.CleanRemote(given))
	if warning != "" {
		_, _ = fmt.Fprintln(cmd.ErrOrStderr(), "warning: "+warning)
	}
	normalized := seed.NormalizeRemote(resolved)
	if normalized == "" {
		normalized = seed.NormalizeRemote("https://" + resolved)
	}
	if normalized == "" {
		return client.Repository{}, fmt.Errorf("%q is not a git remote Skills accepts", guardrail.OneLine(given))
	}
	repositories, err := api.Repositories(cmd.Context())
	if err != nil {
		return client.Repository{}, err
	}
	var matches []client.Repository
	for _, repository := range repositories {
		if repository.RemoteURL == normalized {
			matches = append(matches, repository)
		}
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		return client.Repository{}, &dojoclient.APIError{Status: http.StatusNotFound,
			Message: fmt.Sprintf("repository %s not found in this organization", normalized)}
	default:
		lines := make([]string, len(matches))
		for i, repository := range matches {
			lines[i] = fmt.Sprintf("  %s  %s", repository.ID, guardrail.OneLine(repository.Name))
		}
		return client.Repository{}, fmt.Errorf("%d repositories have the remote %s; nothing was changed:\n%s",
			len(matches), normalized, strings.Join(lines, "\n"))
	}
}

// printPacks prints the repository, then each pack it composes in order with its folder.
//
// Example: `Packs of api (github.com/o/api), release 4:` then `  base  (root)  required` and
// `  web  (root)`.
func printPacks(w io.Writer, repository client.Repository, answer client.RepositoryPacks) {
	release := "no release yet"
	if answer.Release != nil {
		release = fmt.Sprintf("release %d", answer.Release.Number)
	}
	_, _ = fmt.Fprintf(w, "Packs of %s (%s), %s:\n", guardrail.OneLine(repository.Name),
		guardrail.OneLine(repository.RemoteURL), release)
	if len(answer.Packs) == 0 {
		_, _ = fmt.Fprintln(w, "  none")
	}
	for _, pack := range answer.Packs {
		line := "  " + guardrail.OneLine(pack.Name) + "  (root)"
		if pack.RootPath != "" {
			line = "  " + guardrail.OneLine(pack.Name) + "  " + guardrail.OneLine(pack.RootPath)
		}
		if pack.Required {
			line += "  required"
		}
		_, _ = fmt.Fprintln(w, line)
	}
}
