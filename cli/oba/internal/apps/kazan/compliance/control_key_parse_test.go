package compliance

import (
	"strings"
	"testing"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

func TestControlKeyShape(t *testing.T) {
	for arg, want := range map[string]bool{
		"KCTL-07": true, " kctl-07 ": true, "ISO27-100": true, "AB-1": true,
		"A-07": false, "ABCDEFGHIJK-07": false, "KCTL07": false, "KCTL-": false, "MFA enforced": false,
		"1KCTL-07": false, idMFA: false, "KCTL-07 backups": false,
	} {
		if _, got := controlKey(arg); got != want {
			t.Errorf("controlKey(%q) = %v, want %v", arg, got, want)
		}
	}
}

func TestParseKey(t *testing.T) {
	if key, err := ParseKey(" kctl-07 "); err != nil || key != "KCTL-07" {
		t.Errorf("got %q, %v", key, err)
	}
	if key, err := ParseKey("  "); err != nil || key != "" {
		t.Errorf("got %q, %v", key, err)
	}
	if _, err := ParseKey("007"); err == nil || err.Error() != `"007" is a number, not a key: pass the whole key, such as KCTL-07` {
		t.Errorf("err = %v", err)
	}
	if _, err := ParseKey(strings.Repeat("K", 33)); err == nil {
		t.Error("a key of 33 characters was accepted")
	}
}

func TestParsePrefix(t *testing.T) {
	for _, ok := range []string{"KCTL", "AB", "ISO27001", "ABCDEFGHIJ", " KCTL "} {
		if _, err := ParsePrefix(ok); err != nil {
			t.Errorf("%q: %v", ok, err)
		}
	}
	for _, bad := range []string{"kctl", "A", "ABCDEFGHIJK", "1AB", "KC-TL", "KC TL"} {
		if _, err := ParsePrefix(bad); err == nil {
			t.Errorf("%q was accepted", bad)
		}
	}
	if _, err := ParsePrefix(""); err != errNoPrefix {
		t.Errorf("err = %v", err)
	}
}

// Only a control whose key equals the key counts, so an API that ignored the filter and sent every
// control still finds the one wanted, or none.
func TestMatchKeyIgnoresOtherKeys(t *testing.T) {
	controls := []client.ComplianceControlListItem{{ID: idMFA, Key: "KCTL-20"}, {ID: idBackup, Key: "KCTL-200"}}
	ch, err := matchKey(controls, "KCTL-20")
	if err != nil || ch.ID != idMFA {
		t.Errorf("got %+v, %v", ch, err)
	}
	if _, err := matchKey(controls, "KCTL-2"); client.ExitCode(err) != 2 {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
}

func TestMatchKeyAmbiguous(t *testing.T) {
	controls := []client.ComplianceControlListItem{{ID: idMFA, Key: "KCTL-20"}, {ID: idBackup, Key: "kctl-20"}}
	if _, err := matchKey(controls, "KCTL-20"); err == nil || !strings.Contains(err.Error(), "ambiguous") ||
		client.ExitCode(err) != 1 {
		t.Errorf("err %v exit %d", err, client.ExitCode(err))
	}
}
