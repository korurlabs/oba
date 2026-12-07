package repository

import (
	"errors"
	"fmt"
	"io"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/cmd/jsonresult"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/client"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/delivery"
	"github.com/korurlabs/oba-cli/internal/apps/kaya/seed"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/jsonout"
)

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
	created, err := api.CreateRepository(cmd.Context(), remote, strings.TrimSpace(addOpts.name))
	if err != nil {
		return explainRefusal(err)
	}
	if jsonout.Enabled() {
		return jsonresult.Set(created.Answer)
	}
	printCreated(cmd.OutOrStdout(), created)
	return nil
}

// remoteToConnect is the remote given, else the origin remote of the checkout the command runs
// in, both as written: the caller cleans it before it leaves the machine.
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

func printCreated(w io.Writer, created client.RepositoryCreated) {
	files := fmt.Sprintf("%d files", created.Release.FileCount)
	if created.Release.FileCount == 1 {
		files = "1 file"
	}
	_, _ = fmt.Fprintf(w, "Connected %s (%s): release %d, %s.\n", guardrail.OneLine(created.Repository.Name),
		guardrail.OneLine(created.Repository.RemoteURL), created.Release.Number, files)
	_, _ = fmt.Fprintln(w, "Run oba kaya sync in a checkout of it to deliver it.")
}
