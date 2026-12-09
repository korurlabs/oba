package playbook

import (
	"fmt"
	"reflect"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const updateHelp = `Changes only what its flags give; everything else keeps its value. It needs the owner or admin
role. The command reads the playbook, lays the flags over it and sends the whole playbook back
with the version it read, since the API replaces it as a whole. --description "" clears the
description. The --runbook/--when pairs, when given, are the whole new list of runbooks: give
every runbook the playbook keeps, in the new order. When nothing differs from the stored playbook
nothing is sent. A playbook changed by someone else between the read and the write is refused with
KAZ_STA_041; run the command again.

` + entriesHelp + `

  oba kazan playbook update KPBK-01 --title "Ransomware on a file server or a laptop"
  oba kazan playbook update KPBK-01 --runbook KRBK-04 --when "Always first." \
    --runbook KRBK-01 --when "When backups are intact."

` + keyHelp

func newUpdateCmd() *cobra.Command {
	var title, desc string
	var entries entryFlags
	cmd := &cobra.Command{
		Use:   "update <key>",
		Short: "Change the title, description or runbooks of a playbook",
		Long:  updateHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			in := updateInput{entries: entries}
			if cmd.Flags().Changed("title") {
				in.title = &title
			}
			if cmd.Flags().Changed("description") {
				in.description = &desc
			}
			return runUpdate(cmd, args[0], in)
		},
	}
	f := cmd.Flags()
	f.StringVar(&title, "title", "", "new title")
	f.StringVar(&desc, "description", "", `new description ("" clears it)`)
	entries.add(cmd)
	return cmd
}

// updateInput is the flags of update; a nil field and no pairs were not given.
type updateInput struct {
	title, description *string
	entries            entryFlags
}

// runUpdate changes what the flags give of one playbook. The lookups by key stay out of --json;
// the read of the detail and the write are recorded, so the result is the playbook as updated, or
// as read when nothing was sent.
func runUpdate(cmd *cobra.Command, arg string, in updateInput) error {
	if _, err := client.ParsePlaybookKey(arg); err != nil {
		return err
	}
	if in.title == nil && in.description == nil && !in.entries.given() {
		return terminal.ErrNothingToUpdate
	}
	if in.title != nil {
		if err := checkTitle(*in.title); err != nil {
			return err
		}
	}
	var desc *string
	if in.description != nil {
		var err error
		if desc, err = description(*in.description); err != nil {
			return err
		}
	}
	if in.entries.given() {
		if err := in.entries.check(); err != nil {
			return err
		}
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	row, err := resolve(c, arg)
	if err != nil {
		return err
	}
	current, err := c.GetPlaybook(row.ID)
	if err != nil {
		return err
	}
	stored := storedRequest(current)
	body := stored
	if in.title != nil {
		body.Title = strings.TrimSpace(*in.title)
	}
	if in.description != nil {
		body.Description = desc
	}
	if in.entries.given() {
		if body.Runbooks, err = in.entries.resolve(c.Unrecorded()); err != nil {
			return err
		}
	}
	out := cmd.OutOrStdout()
	if reflect.DeepEqual(body, stored) {
		_, _ = fmt.Fprintf(out, "Nothing to update: %s already has these values.\n", label(current.Key, current.Title))
		return nil
	}
	updated, err := c.UpdatePlaybook(current.ID, body)
	if err != nil {
		return err
	}
	_, _ = fmt.Fprintf(out, "Updated playbook %s\n", label(updated.Key, updated.Title))
	return nil
}

// storedRequest is the playbook as read, in the shape of the update request, with the version it
// was read at.
func storedRequest(p client.Playbook) client.PlaybookWriteRequest {
	runbooks := make([]client.PlaybookRunbookRequest, len(p.Runbooks))
	for i, r := range p.Runbooks {
		runbooks[i] = client.PlaybookRunbookRequest{RunbookID: r.RunbookID, Condition: r.Condition}
	}
	version := p.Version
	var desc *string
	if p.Description != nil && strings.TrimSpace(*p.Description) != "" {
		value := *p.Description
		desc = &value
	}
	return client.PlaybookWriteRequest{Title: p.Title, Description: desc, Runbooks: runbooks, Version: &version}
}
