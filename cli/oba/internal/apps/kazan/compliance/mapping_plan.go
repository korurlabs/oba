package compliance

// ControlPlan is what the import does to one control: the codes it adds, removes and keeps.
// Unnamed is true for a control the file does not name, whose links in the framework all go.
// WantedIDs are the ids of the framework's requirements the file links the control to, in the API's
// order; the links of other frameworks are added from the control's detail when the plan is applied.
type ControlPlan struct {
	ControlID   string   `json:"controlId"`
	ControlKey  string   `json:"controlKey"`
	ControlName string   `json:"controlName"`
	Added       []string `json:"added"`
	Removed     []string `json:"removed"`
	Unchanged   []string `json:"unchanged"`
	Unnamed     bool     `json:"unnamed"`
	WantedIDs   []string `json:"-"`
}

// Changed reports whether the control's links differ from the file.
func (p ControlPlan) Changed() bool {
	return len(p.Added) > 0 || len(p.Removed) > 0
}

// SkippedControl is a control the file names only on skipped rows: the import leaves its links
// alone rather than clearing them.
type SkippedControl struct {
	ControlID   string `json:"controlId"`
	ControlKey  string `json:"controlKey"`
	ControlName string `json:"controlName"`
}

// MappingPlan is the import of one file: one plan per control the file names, in the order of the
// file, then one per other control linked in the framework, which loses those links; the controls
// left alone and the rows left out. frameworkIDs holds the ids of the framework's requirements, in
// lower case, which tell the framework's links of a control from those of other frameworks.
type MappingPlan struct {
	FrameworkKey    string           `json:"frameworkKey"`
	Controls        []ControlPlan    `json:"controls"`
	SkippedControls []SkippedControl `json:"skippedControls"`
	Skipped         []SkippedRow     `json:"skipped"`
	frameworkIDs    map[string]bool
}
