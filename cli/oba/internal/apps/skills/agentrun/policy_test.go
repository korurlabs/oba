package agentrun

import "testing"

// TestVersionAtLeast_takesOnly2_1_319AndLater checks the Claude Code version the cloud policy
// needs: 2.1.319 and every later version pass, compared part by part as numbers; an earlier one,
// and anything that is not three groups of digits, does not.
func TestVersionAtLeast_takesOnly2_1_319AndLater(t *testing.T) {
	for version, want := range map[string]bool{
		"2.1.319":                  true,
		"2.1.320":                  true,
		"2.1.1000":                 true,
		"2.2.0":                    true,
		"3.0.0":                    true,
		"10.0.0":                   true,
		"2.1.318":                  false,
		"2.1.59":                   false,
		"2.0.999":                  false,
		"1.99.999":                 false,
		"2.1":                      false,
		"v2.1.319":                 false,
		"2.1.319-beta":             false,
		"":                         false,
		"99999999999999999999.0.0": false,
	} {
		if got := versionAtLeast(version); got != want {
			t.Errorf("versionAtLeast(%q) = %v, want %v", version, got, want)
		}
	}
}
