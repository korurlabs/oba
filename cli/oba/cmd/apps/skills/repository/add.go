package repository

import (
	"errors"
	"fmt"
	"io"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/apps/skills/packlookup"
	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/skills/client"
	"github.com/korurlabs/oba-cli/internal/apps/skills/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/skills/seed"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

// runAdd connects a repository to Skills and prints its first release. In order it:
//
//  1. takes the remote given, or the origin remote of this checkout, and cleans it;
//  2. turns the --pack values into pack ids, which may stop the command before anything is sent;
//  3. sends the connect request with the name and the pack ids;
//  4. prints the answer, or the whole answer with --json.
//
// Example: `oba skills repository add https://github.com/o/api.git --pack korur` connects api with
// the required packs plus korur and prints `Connected api (https://github.com/o/api.git): release
// 1, 12 files.`
func runAdd(cmd *cobra.Command, args []string) error {
	raw, err := remoteToConnect(args)
	if err != nil {
		return err
	}
	remote, warning := seed.NewRemoteResolver().Resolve(seed.CleanRemote(raw))
	if warning != "" {
		_, _ = fmt.Fprintln(cmd.ErrOrStderr(), "warning: "+warning)
	}
	api, err := client.ForOrganization()
	if err != nil {
		return err
	}
	packIDs, err := resolvePackFlagsToPackIDs(cmd, api)
	if err != nil {
		return err
	}
	created, err := api.CreateRepository(cmd.Context(), remote, strings.TrimSpace(addOpts.name), packIDs)
	if err != nil {
		return explainRefusal(err)
	}
	if jsonout.Enabled() {
		return jsonresult.Set(created.Answer)
	}
	printCreated(cmd.OutOrStdout(), created)
	return nil
}

// resolvePackFlagsToPackIDs turns the --pack values into pack ids before the repository is
// connected. It reads the organization's pack list once and matches every value against it, so
// an unknown or ambiguous pack stops the command before anything is sent. Without --pack it reads
// nothing and returns no ids: the repository then composes the organization's required packs only.
//
// Example: `--pack korur --pack Backend-Java` with the packs korur and backend-java gives the ids
// of korur and backend-java, in that flag order. `--pack frontend` in the same organization exits
// 2 before the connect request is sent.
func resolvePackFlagsToPackIDs(cmd *cobra.Command, api *client.Client) ([]string, error) {
	if len(addOpts.packs) == 0 {
		return nil, nil
	}
	organizationPacks, err := api.Packs(cmd.Context())
	if err != nil {
		return nil, err
	}
	return packlookup.FindPackForEveryPackFlag(organizationPacks, addOpts.packs)
}

// remoteToConnect is the remote given, else the origin remote of the checkout the command runs
// in, both as written: the caller cleans it before it leaves the machine.
//
// Example: `oba skills repository add git@github.com:o/api.git` gives "git@github.com:o/api.git";
// without an argument, run in a checkout of api, it gives that checkout's origin remote.
func remoteToConnect(args []string) (string, error) {
	if len(args) == 1 {
		remote := strings.TrimSpace(args[0])
		if remote == "" {
			return "", errors.New("the remote is empty; give a git remote, or none to take the origin remote of this checkout")
		}
		return remote, nil
	}
	checkout, err := delivery.FindCheckout(".")
	if checkout == nil {
		return "", err
	}
	// rule-10-no-op -- reason: FindCheckout reports here only that the repository list or the remotes could not be read for recognition; the root it still returns is all a connect needs.
	if checkout.Kind == delivery.NotRepository {
		return "", errors.New("not in a git checkout; give the remote")
	}
	return seed.OriginRemote(checkout.Root)
}

// printCreated tells the user the repository is connected and what to run next.
//
// Example: a first release 1 with 12 files of the repository api prints
// `Connected api (https://github.com/o/api.git): release 1, 12 files.` and then
// `Run oba skills sync in a checkout of it to deliver it.`
func printCreated(w io.Writer, created client.RepositoryCreated) {
	files := fmt.Sprintf("%d files", created.Release.FileCount)
	if created.Release.FileCount == 1 {
		files = "1 file"
	}
	_, _ = fmt.Fprintf(w, "Connected %s (%s): release %d, %s.\n", guardrail.OneLine(created.Repository.Name),
		guardrail.OneLine(created.Repository.RemoteURL), created.Release.Number, files)
	_, _ = fmt.Fprintln(w, "Run oba skills sync in a checkout of it to deliver it.")
}
