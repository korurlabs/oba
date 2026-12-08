package compliance

import (
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

const (
	idMFA     = "c0000000-0000-4000-8000-000000000001"
	idMFALow  = "c0000000-0000-4000-8000-000000000002"
	idBackup  = "c0000000-0000-4000-8000-000000000003"
	idUnknown = "c0000000-0000-4000-8000-000000000009"
)

// sampleControls has two names that differ only in case, which the API's unique name allows.
func sampleControls() []client.ComplianceControlListItem {
	return []client.ComplianceControlListItem{
		{ID: idMFA, Name: "MFA enforced"},
		{ID: idMFALow, Name: "mfa enforced"},
		{ID: idBackup, Name: "Backups tested"},
	}
}

func TestMatchControlByID(t *testing.T) {
	ch, err := matchControl(sampleControls(), strings.ToUpper(idMFALow))
	if err != nil || ch.ID != idMFALow {
		t.Errorf("got %+v, %v", ch, err)
	}
}

func TestMatchControlUnknownIDExitsTwo(t *testing.T) {
	_, err := matchControl(sampleControls(), idUnknown)
	if client.ExitCode(err) != 2 || !strings.Contains(err.Error(), idUnknown) {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
}

func TestMatchControlExactNameWins(t *testing.T) {
	ch, err := matchControl(sampleControls(), "mfa enforced")
	if err != nil || ch.ID != idMFALow {
		t.Errorf("got %+v, %v", ch, err)
	}
}

func TestMatchControlNameCaseIgnored(t *testing.T) {
	ch, err := matchControl(sampleControls(), " backups TESTED ")
	if err != nil || ch.ID != idBackup {
		t.Errorf("got %+v, %v", ch, err)
	}
}

func TestMatchControlAmbiguousListsIDs(t *testing.T) {
	_, err := matchControl(sampleControls(), "MFA ENFORCED")
	if err == nil || !strings.Contains(err.Error(), `2 controls are named "MFA ENFORCED"; pass the control id instead:`) ||
		!strings.Contains(err.Error(), idMFA) || !strings.Contains(err.Error(), idMFALow) {
		t.Errorf("err = %v", err)
	}
}

func TestMatchControlNotFoundListsNames(t *testing.T) {
	_, err := matchControl(sampleControls(), "Disk encryption")
	if err == nil || err.Error() != `control "Disk encryption" not found. Available controls: MFA enforced, mfa enforced, Backups tested` {
		t.Errorf("err = %v", err)
	}
	if client.ExitCode(err) != 1 {
		t.Errorf("exit %d", client.ExitCode(err))
	}
	_, err = matchControl(nil, "Disk encryption")
	if err == nil || !strings.Contains(err.Error(), "the organization has no controls") {
		t.Errorf("err = %v", err)
	}
}

func TestMatchControlEmptyArgument(t *testing.T) {
	if _, err := matchControl(sampleControls(), "  "); err != errNoControl {
		t.Errorf("err = %v", err)
	}
}
