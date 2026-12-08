package compliance

import (
	"errors"
	"fmt"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/attachment"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const evidenceFileAddHelp = `Attaches local files to an evidence item in one upload, so that either all of them are stored or
none: repeat --file for more files, at most 12 MB together. The files are the proof of a FILE item;
they can only be added once the item exists. Content already attached to an evidence item is
refused. Every member may read the files; only an owner or admin may add them.

  oba kazan compliance evidence file add KEVD-03 --file restore-test-2026-12.pdf`

func newEvidenceFileCmd() *cobra.Command {
	cmd := &cobra.Command{
		Use:   "file",
		Short: "List and add the files of an evidence item",
		Long:  "Lists and adds the files attached to an evidence item, the proof of a FILE item.\n\n" + evidenceRefHelp,
	}
	list := &cobra.Command{
		Use:   "list <key|id>",
		Short: "List the files of an evidence item",
		Long: "Lists the files of an evidence item in upload order: NAME, SIZE (bytes), TYPE, CREATED, ID.\n\n" +
			evidenceRefHelp + "\n\n  oba kazan compliance evidence file list KEVD-03",
		Args: cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			c, e, err := evidenceTarget(args[0])
			if err != nil {
				return err
			}
			files, err := attachment.List(c, client.StorageEntityTypeEvidence, e.ID)
			if err != nil {
				return err
			}
			return attachment.PrintList(cmd.OutOrStdout(), files)
		},
	}
	var paths []string
	add := &cobra.Command{
		Use:   "add <key|id> --file <path>...",
		Short: "Attach files to an evidence item",
		Long:  evidenceFileAddHelp + "\n\n" + evidenceRefHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			return runEvidenceFileAdd(cmd, args[0], paths)
		},
	}
	add.Flags().StringArrayVar(&paths, "file", nil, "a file to attach; repeat it for more files")
	cmd.AddCommand(list, add)
	return cmd
}

// evidenceTarget returns the organization client and the evidence item arg names.
func evidenceTarget(arg string) (*client.Client, client.ComplianceEvidence, error) {
	c, err := session.OrganizationClient()
	if err != nil {
		return nil, client.ComplianceEvidence{}, err
	}
	e, err := compliance.ResolveEvidenceRow(c, arg)
	if err != nil {
		return nil, client.ComplianceEvidence{}, err
	}
	return c, e, nil
}

func runEvidenceFileAdd(cmd *cobra.Command, arg string, paths []string) error {
	// The files are read and checked before any request, so that a bad path fails fast.
	files, err := attachment.ReadFiles(paths)
	if err != nil {
		return err
	}
	if len(files) == 0 {
		return errors.New("--file is required: the file to attach (repeat the flag for more files)")
	}
	c, e, err := evidenceTarget(arg)
	if err != nil {
		return err
	}
	added, err := attachment.Add(c, client.StorageEntityTypeEvidence, e.ID, files)
	if err != nil {
		return err
	}
	names := make([]string, 0, len(added))
	for _, a := range added {
		names = append(names, guardrail.OneLine(a.FileName))
	}
	_, _ = fmt.Fprintf(cmd.OutOrStdout(), "Attached %d file(s) to evidence %s: %s\n", len(added),
		compliance.EvidenceLabel(e), strings.Join(names, ", "))
	return nil
}
