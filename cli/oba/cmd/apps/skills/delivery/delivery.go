// Package delivery builds the oba skills commands that put a checkout's signed config release in
// place and keep it current: sync, refresh, status, doctor, launch and watch.
package delivery

import "github.com/spf13/cobra"

// NewCmds builds the delivery commands, which sit directly under oba skills.
func NewCmds() []*cobra.Command {
	return []*cobra.Command{newSyncCmd(), newRefreshCmd(), newStatusCmd(), newDoctorCmd(), newLaunchCmd(), newWatchCmd()}
}
