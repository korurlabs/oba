// Package settings reads and changes the settings each Oba app keeps for the current
// organization, each app at its own endpoint and checked against the live schema of its update
// request. A later app with settings adds one entry to supportedApps.
package settings

import (
	"fmt"
	"strings"
)

// App names an app with settings: the name typed on the command line, the endpoint that reads
// and replaces its settings, and the schema of the update request body.
type App struct {
	Name         string
	Path         string
	UpdateSchema string
}

// supportedApps are the apps whose settings the CLI reads and changes, in the order help lists
// them.
var supportedApps = []App{
	{Name: "kazan", Path: "/kazan/vulnerability-settings", UpdateSchema: "VulnerabilitySettingUpdateRequest"},
}

// Apps returns the supported apps, in the order help lists them.
func Apps() []App {
	return append([]App(nil), supportedApps...)
}

// Lookup returns the supported app called name. The name is matched exactly, so that an app is
// always typed as help lists it; any other name is refused before a call is made.
func Lookup(name string) (App, error) {
	for _, app := range supportedApps {
		if app.Name == name {
			return app, nil
		}
	}
	return App{}, fmt.Errorf("unknown app %q; supported apps: %s", name, SupportedNames())
}

// SupportedNames lists the names of the supported apps, separated by commas.
func SupportedNames() string {
	names := make([]string, 0, len(supportedApps))
	for _, app := range supportedApps {
		names = append(names, app.Name)
	}
	return strings.Join(names, ", ")
}
