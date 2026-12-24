package ticket

import (
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// runbookID resolves --runbook: an id is sent as given, and the API checks that it is a live
// runbook of the organization; a key is found through the exact key filter of the runbook list,
// so that it names exactly one runbook or exits 2.
func runbookID(c *client.Client, ref string) (string, error) {
	ref = strings.TrimSpace(ref)
	if userinput.IsID(ref) {
		return ref, nil
	}
	found, err := c.FindRunbookByKey(ref)
	if err != nil {
		return "", fmt.Errorf("--runbook: %w", err)
	}
	return found.ID, nil
}

// playbookID resolves --playbook as runbookID resolves --runbook: an id is sent as given and
// checked by the API (KAZ_VAL_095), a key is found through the exact key filter of the playbook
// list, so that it names exactly one playbook or exits 2.
func playbookID(c *client.Client, ref string) (string, error) {
	ref = strings.TrimSpace(ref)
	if userinput.IsID(ref) {
		return ref, nil
	}
	found, err := c.FindPlaybookByKey(ref)
	if err != nil {
		return "", fmt.Errorf("--playbook: %w", err)
	}
	return found.ID, nil
}
