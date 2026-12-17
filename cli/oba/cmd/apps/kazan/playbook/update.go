package playbook

import (
	"fmt"
	"reflect"
	"sort"
	"strings"

	"github.com/spf13/cobra"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/shrine/session"
)

const updateHelp = `Changes only what its flags give; everything else keeps its value. It needs the owner or admin
role. The command reads the playbook, lays the flags over it and sends the whole playbook back
with the version it read, since the API replaces it as a whole. --description "" clears the
description. The --runbook values, when given, are the whole new set of runbooks: give every
runbook the playbook keeps. The set is compared with the stored one with order ignored, and when
nothing differs from the stored playbook nothing is sent. A playbook changed by someone else
between the read and the write is refused with KAZ_STA_041; run the command again.

` + runbooksHelp + `

` + controlsHelp + ` On update the --control values give the whole new set of controls;
without them the controls stay as they are. --clear-controls unlinks all of them.

  oba kazan playbook update KPBK-01 --title "Ransomware on a file server or a laptop"
  oba kazan playbook update KPBK-01 --runbook KRBK-04 --runbook KRBK-01 --runbook KRBK-07
  oba kazan playbook update KPBK-01 --control KCTL-07 --control KCTL-12

` + keyHelp

func newUpdateCmd() *cobra.Command {
	var title, desc string
	var runbooks runbookFlags
	var controls controlFlags
	cmd := &cobra.Command{
		Use:   "update <key>",
		Short: "Change the title, description, runbooks or controls of a playbook",
		Long:  updateHelp,
		Args:  cobra.ExactArgs(1),
		RunE: func(cmd *cobra.Command, args []string) error {
			in := updateInput{runbooks: runbooks, controls: controls}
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
	runbooks.add(cmd)
	controls.add(cmd, true)
	return cmd
}

// updateInput is the flags of update; a nil field, no --runbook and neither --control nor
// --clear-controls were not given.
type updateInput struct {
	title, description *string
	runbooks           runbookFlags
	controls           controlFlags
}

// runUpdate changes what the flags give of one playbook. The lookups by key stay out of --json;
// the read of the detail and the write are recorded, so the result is the playbook as updated, or
// as read when nothing was sent. The controls of the playbook as read go back unless the flags give
// a new set.
func runUpdate(cmd *cobra.Command, arg string, in updateInput) error {
	if _, err := client.ParsePlaybookKey(arg); err != nil {
		return err
	}
	if in.title == nil && in.description == nil && !in.runbooks.given() && !in.controls.sets() {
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
	if in.runbooks.given() {
		if err := in.runbooks.check(); err != nil {
			return err
		}
	}
	if err := in.controls.check(); err != nil {
		return err
	}
	c, err := session.OrganizationClient()
	if err != nil {
		return err
	}
	// The controls resolve first, so that a refused control stops the command before anything is written.
	var controlIDs []string
	if in.controls.sets() {
		if controlIDs, err = in.controls.resolve(c); err != nil {
			return err
		}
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
	if in.runbooks.given() {
		if body.RunbookIDs, err = in.runbooks.resolve(c.Unrecorded()); err != nil {
			return err
		}
	}
	if in.controls.sets() {
		body.ControlIDs = controlIDs
	}
	out := cmd.OutOrStdout()
	if sameRequest(body, stored) {
		_, _ = fmt.Fprintf(out, "Nothing to update: %s already has these values.\n", label(current.Key, current.Title))
		return nil
	}
	updated, err := c.UpdatePlaybook(current.ID, body)
	if err != nil {
		return explainControlRefusal(err)
	}
	_, _ = fmt.Fprintf(out, "Updated playbook %s\n", label(updated.Key, updated.Title))
	return nil
}

// storedRequest is the playbook as read, in the shape of the update request, with its controls and
// the version it was read at.
func storedRequest(p client.Playbook) client.PlaybookWriteRequest {
	ids := make([]string, len(p.Runbooks))
	for i, r := range p.Runbooks {
		ids[i] = r.RunbookID
	}
	version := p.Version
	var desc *string
	if p.Description != nil && strings.TrimSpace(*p.Description) != "" {
		value := *p.Description
		desc = &value
	}
	return client.PlaybookWriteRequest{
		Title: p.Title, Description: desc, RunbookIDs: ids, ControlIDs: storedControls(p), Version: &version,
	}
}

// sameRequest reports whether a and b would store the same playbook. The runbooks and the controls
// are sets, so they are compared with order and the case of the ids ignored.
func sameRequest(a, b client.PlaybookWriteRequest) bool {
	return reflect.DeepEqual(a.Title, b.Title) && reflect.DeepEqual(a.Description, b.Description) &&
		reflect.DeepEqual(a.Version, b.Version) && reflect.DeepEqual(idSet(a.RunbookIDs), idSet(b.RunbookIDs)) &&
		reflect.DeepEqual(idSet(a.ControlIDs), idSet(b.ControlIDs))
}

// idSet is ids in lower case and sorted, so that two lists of the same runbooks compare equal.
func idSet(ids []string) []string {
	set := make([]string, len(ids))
	for i, id := range ids {
		set[i] = strings.ToLower(id)
	}
	sort.Strings(set)
	return set
}
