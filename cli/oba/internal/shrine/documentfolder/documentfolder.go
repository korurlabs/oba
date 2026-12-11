// Package documentfolder lists the folders of the current organization's document library: nested
// folders in which each document sits in one folder or at the root. Folders inherit Otak access;
// there are no grants per folder.
package documentfolder

import "github.com/korurlabs/oba-cli/internal/dojo/guardrail"

// orDash is a value on one terminal-safe line, or "-" when it is empty.
func orDash(value string) string {
	value = guardrail.OneLine(value)
	if value == "" {
		return "-"
	}
	return value
}
