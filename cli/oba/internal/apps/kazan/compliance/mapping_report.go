package compliance

// MappingCounts sums a plan.
type MappingCounts struct {
	Controls        int `json:"controls"`
	ChangedControls int `json:"changedControls"`
	Added           int `json:"added"`
	Removed         int `json:"removed"`
	Unchanged       int `json:"unchanged"`
	SkippedControls int `json:"skippedControls"`
	Skipped         int `json:"skipped"`
}

// Counts sums the plan's links per kind of change.
func (p MappingPlan) Counts() MappingCounts {
	n := MappingCounts{Controls: len(p.Controls), SkippedControls: len(p.SkippedControls), Skipped: len(p.Skipped)}
	for _, c := range p.Controls {
		if c.Changed() {
			n.ChangedControls++
		}
		n.Added += len(c.Added)
		n.Removed += len(c.Removed)
		n.Unchanged += len(c.Unchanged)
	}
	return n
}

// MappingReport is the --json result of mapping import.
type MappingReport struct {
	FrameworkKey    string           `json:"frameworkKey"`
	DryRun          bool             `json:"dryRun"`
	Applied         int              `json:"applied"`
	Counts          MappingCounts    `json:"counts"`
	Controls        []ControlPlan    `json:"controls"`
	SkippedControls []SkippedControl `json:"skippedControls"`
	Skipped         []SkippedRow     `json:"skipped"`
}

// Report is the --json result of the plan; applied is the number of controls written.
func (p MappingPlan) Report(dryRun bool, applied int) MappingReport {
	return MappingReport{FrameworkKey: p.FrameworkKey, DryRun: dryRun, Applied: applied, Counts: p.Counts(),
		Controls: p.Controls, SkippedControls: p.SkippedControls, Skipped: p.Skipped}
}
