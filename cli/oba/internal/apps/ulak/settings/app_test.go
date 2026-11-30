package settings

import "testing"

func TestLookupMatchesExactly(t *testing.T) {
	app, err := Lookup("kazan")
	if err != nil || app.Path != "/kazan/vulnerability-settings" || app.UpdateSchema != "VulnerabilitySettingUpdateRequest" {
		t.Fatalf("app = %+v, err = %v", app, err)
	}
	for _, name := range []string{"KAZAN", "kaya", ""} {
		if _, err := Lookup(name); err == nil || err.Error() != `unknown app "`+name+`"; supported apps: kazan` {
			t.Errorf("Lookup(%q) err = %v", name, err)
		}
	}
}
