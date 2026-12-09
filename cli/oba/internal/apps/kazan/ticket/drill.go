package ticket

import (
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// The drill types. A procedure test asks whether the team can still carry out a runbook's steps,
// so it names that runbook. A chaos experiment asks whether the system survives an injected fault
// and follows no runbook: it states its hypothesis, scope, allowed faults, abort conditions and
// rollback instead.
const (
	drillProcedureTest = "PROCEDURE_TEST"
	drillChaos         = "CHAOS_EXPERIMENT"
)

// DrillTypes are the kinds of exercise a DRILL ticket runs, in the API's declaration order.
var DrillTypes = []string{drillProcedureTest, drillChaos}

// typeDrill is the ticket type that carries a drill.
const typeDrill = "DRILL"

// maxDrillIntervalMonths is the longest interval the API takes; 0 is taken here as a one-off
// drill.
const maxDrillIntervalMonths = 36

// DrillInput is the drill flags of create or update; a nil field was not given. IntervalMonths 0
// makes the drill one-off. Runbook belongs to a procedure test only; the five experiment fields
// (Hypothesis to Rollback) to a chaos experiment only.
type DrillInput struct {
	Type            *string
	Runbook         *string
	IntervalMonths  *int
	Hypothesis      *string
	ChaosScope      *string
	AllowedFaults   *string
	AbortConditions *string
	Rollback        *string
}

// errDrillOnly refuses drill flags with a create type other than DRILL, which the API would
// refuse with KAZ_VAL_085.
var errDrillOnly = errors.New("--drill-type, --runbook, --interval-months, --hypothesis, --chaos-scope, " +
	"--allowed-faults, --abort-conditions and --rollback apply only to --type DRILL")

// errDrillTypeRequired refuses a DRILL create without its drill type, which the API would refuse
// with KAZ_VAL_084.
var errDrillTypeRequired = errors.New("a DRILL ticket needs --drill-type: " + strings.Join(DrillTypes, " or "))

// errDrillRequired refuses a procedure test without its runbook, which the API would refuse with
// KAZ_VAL_093.
var errDrillRequired = errors.New("a PROCEDURE_TEST drill needs --runbook, the runbook whose steps it tests")

// errRunbookNotAllowed refuses a runbook on a chaos experiment, which the API would refuse with
// KAZ_VAL_094.
var errRunbookNotAllowed = errors.New("--runbook applies only to a PROCEDURE_TEST drill: a CHAOS_EXPERIMENT follows no runbook")

// experimentField is one of the five fields of a chaos experiment: its flag, the value given (nil
// when the flag was not given), and how to read and write it on the drill objects.
type experimentField struct {
	flag   string
	given  *string
	stored func(client.TicketDrill) *string
	set    func(*client.TicketDrillRequest, *string)
}

// experimentFields lists the five fields of a chaos experiment in the API's request order.
func (d DrillInput) experimentFields() []experimentField {
	return []experimentField{
		{"hypothesis", d.Hypothesis,
			func(s client.TicketDrill) *string { return s.Hypothesis },
			func(r *client.TicketDrillRequest, v *string) { r.Hypothesis = v }},
		{"chaos-scope", d.ChaosScope,
			func(s client.TicketDrill) *string { return s.Scope },
			func(r *client.TicketDrillRequest, v *string) { r.Scope = v }},
		{"allowed-faults", d.AllowedFaults,
			func(s client.TicketDrill) *string { return s.AllowedFaults },
			func(r *client.TicketDrillRequest, v *string) { r.AllowedFaults = v }},
		{"abort-conditions", d.AbortConditions,
			func(s client.TicketDrill) *string { return s.AbortConditions },
			func(r *client.TicketDrillRequest, v *string) { r.AbortConditions = v }},
		{"rollback", d.Rollback,
			func(s client.TicketDrill) *string { return s.Rollback },
			func(r *client.TicketDrillRequest, v *string) { r.Rollback = v }},
	}
}

// experimentGiven returns the flags of the experiment fields that were given.
func (d DrillInput) experimentGiven() []string {
	var flags []string
	for _, f := range d.experimentFields() {
		if f.given != nil {
			flags = append(flags, f.flag)
		}
	}
	return flags
}

// given reports whether any drill flag was given.
func (d DrillInput) given() bool {
	return d.Type != nil || d.Runbook != nil || d.IntervalMonths != nil || len(d.experimentGiven()) > 0
}

// flagList writes flags as "--a, --b and --c".
func flagList(flags []string) string {
	dashed := make([]string, len(flags))
	for i, f := range flags {
		dashed[i] = "--" + f
	}
	if len(dashed) == 1 {
		return dashed[0]
	}
	return strings.Join(dashed[:len(dashed)-1], ", ") + " and " + dashed[len(dashed)-1]
}

// experimentMissing refuses a chaos experiment without some of its fields, which the API would
// refuse with KAZ_VAL_093; a blank value counts as missing.
func experimentMissing(flags []string) error {
	return fmt.Errorf("a CHAOS_EXPERIMENT drill needs %s (a blank value counts as missing)", flagList(flags))
}

// experimentNotAllowed refuses experiment fields on a drill that is not a chaos experiment, which
// the API would refuse with KAZ_VAL_094.
func experimentNotAllowed(flags []string) error {
	verb := "applies"
	if len(flags) > 1 {
		verb = "apply"
	}
	return fmt.Errorf("%s %s only to a CHAOS_EXPERIMENT drill", flagList(flags), verb)
}

// check refuses a malformed drill flag before any call: an unknown drill type, an interval out of
// range, a runbook that is neither an id nor a key, a blank experiment field, and a runbook or
// experiment field that the given drill type does not take. Without --drill-type, --runbook with
// an experiment flag is refused, since no drill type takes both. It returns d with the drill type
// in the API's spelling and the experiment fields trimmed.
func (d DrillInput) check() (DrillInput, error) {
	if d.Type != nil {
		typ, err := EnumValue("drill-type", *d.Type, DrillTypes)
		if err != nil {
			return DrillInput{}, err
		}
		d.Type = &typ
	}
	if d.Runbook != nil && !userinput.IsID(strings.TrimSpace(*d.Runbook)) {
		if _, err := client.ParseRunbookKey(*d.Runbook); err != nil {
			return DrillInput{}, fmt.Errorf("--runbook: %w", err)
		}
	}
	if d.IntervalMonths != nil && (*d.IntervalMonths < 0 || *d.IntervalMonths > maxDrillIntervalMonths) {
		return DrillInput{}, fmt.Errorf("--interval-months must be 1 to %d, or 0 for a one-off drill, got %d",
			maxDrillIntervalMonths, *d.IntervalMonths)
	}
	experiment := d.experimentGiven()
	switch {
	case d.Type != nil && *d.Type == drillProcedureTest && len(experiment) > 0:
		return DrillInput{}, experimentNotAllowed(experiment)
	case d.Type != nil && *d.Type == drillChaos && d.Runbook != nil:
		return DrillInput{}, errRunbookNotAllowed
	case d.Type == nil && d.Runbook != nil && len(experiment) > 0:
		return DrillInput{}, fmt.Errorf("--runbook and %s cannot be used together: --runbook belongs to a "+
			"PROCEDURE_TEST drill, the experiment flags to a CHAOS_EXPERIMENT", flagList(experiment))
	}
	var blank []string
	trimmed := []**string{&d.Hypothesis, &d.ChaosScope, &d.AllowedFaults, &d.AbortConditions, &d.Rollback}
	for i, f := range d.experimentFields() {
		if f.given == nil {
			continue
		}
		value := strings.TrimSpace(*f.given)
		if value == "" {
			blank = append(blank, f.flag)
		}
		*trimmed[i] = &value
	}
	if len(blank) > 0 {
		return DrillInput{}, experimentMissing(blank)
	}
	return d, nil
}

// interval is the interval to send: nil for a one-off drill.
func interval(months int) *int {
	if months == 0 {
		return nil
	}
	return &months
}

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

// checkCreateDrill refuses, before any call, drill flags on a create of another type, and a DRILL
// create without its drill type or without what that type needs: a procedure test its runbook, a
// chaos experiment all five experiment fields. It returns d as check returns it.
func checkCreateDrill(typ string, d DrillInput) (DrillInput, error) {
	if typ != typeDrill {
		if d.given() {
			return DrillInput{}, errDrillOnly
		}
		return d, nil
	}
	d, err := d.check()
	if err != nil {
		return DrillInput{}, err
	}
	if d.Type == nil {
		return DrillInput{}, errDrillTypeRequired
	}
	switch *d.Type {
	case drillProcedureTest:
		if d.Runbook == nil {
			return DrillInput{}, errDrillRequired
		}
	case drillChaos:
		var missing []string
		for _, f := range d.experimentFields() {
			if f.given == nil {
				missing = append(missing, f.flag)
			}
		}
		if len(missing) > 0 {
			return DrillInput{}, experimentMissing(missing)
		}
	}
	return d, nil
}

// createDrill fills the drill of a DRILL create, resolving the runbook key through c, an
// unrecorded client.
func createDrill(c *client.Client, d DrillInput, req *client.TicketCreateRequest) error {
	if d.Type == nil {
		return nil
	}
	drill := client.TicketDrillRequest{Type: *d.Type}
	if d.IntervalMonths != nil {
		drill.IntervalMonths = interval(*d.IntervalMonths)
	}
	if d.Runbook != nil {
		id, err := runbookID(c, *d.Runbook)
		if err != nil {
			return err
		}
		drill.RunbookID = &id
	}
	for _, f := range d.experimentFields() {
		f.set(&drill, f.given)
	}
	req.Drill = &drill
	return nil
}

// updateDrill fills the drill of an update when a drill flag was given. Whether the ticket type
// allows a drill is the API's to judge, since the update may change the type or keep DRILL.
func updateDrill(c *client.Client, target Target, d DrillInput, req *client.TicketUpdateRequest) error {
	if !d.given() {
		return nil
	}
	drill, err := mergeDrill(c, target, d)
	if err != nil {
		return err
	}
	req.Drill = &drill
	return nil
}

// needsStored reports whether the update must read the ticket's current drill: the API replaces
// the drill as a whole, so every field the flags do not give is taken from it.
func (d DrillInput) needsStored() bool {
	if d.Type == nil || d.IntervalMonths == nil {
		return true
	}
	if *d.Type == drillProcedureTest {
		return d.Runbook == nil
	}
	return *d.Type == drillChaos && len(d.experimentGiven()) < len(d.experimentFields())
}

// mergeDrill builds the drill an update sends: the given flags over the ticket's current drill,
// read through c, an unrecorded client. The merged type decides what the drill keeps: a procedure
// test keeps its runbook and drops the experiment fields, a chaos experiment keeps the five fields
// and drops the runbook. A move to a procedure test without a runbook, or to a chaos experiment
// with an experiment field left empty, is refused before the update is sent.
func mergeDrill(c *client.Client, target Target, d DrillInput) (client.TicketDrillRequest, error) {
	var stored client.TicketDrill
	key := target.ID
	if d.needsStored() {
		detail, err := c.GetTicket(target.BoardID, target.ID)
		if err != nil {
			return client.TicketDrillRequest{}, fmt.Errorf("failed to read the drill of the ticket: %w", err)
		}
		key = cell(detail.Key)
		if detail.Drill == nil && d.Type == nil {
			return client.TicketDrillRequest{}, fmt.Errorf("ticket %s has no drill yet: give --drill-type and "+
				"the flags of that type", key)
		}
		if detail.Drill != nil {
			stored = *detail.Drill
		}
	}
	drill := client.TicketDrillRequest{Type: stored.Type, IntervalMonths: stored.IntervalMonths}
	if d.Type != nil {
		drill.Type = *d.Type
	}
	if d.IntervalMonths != nil {
		drill.IntervalMonths = interval(*d.IntervalMonths)
	}
	switch drill.Type {
	case drillProcedureTest:
		if given := d.experimentGiven(); len(given) > 0 {
			return client.TicketDrillRequest{}, experimentNotAllowed(given)
		}
		if d.Runbook == nil {
			if stored.Type != drillProcedureTest || stored.RunbookID == nil {
				return client.TicketDrillRequest{}, fmt.Errorf("%w: ticket %s has none", errDrillRequired, key)
			}
			drill.RunbookID = stored.RunbookID
			return drill, nil
		}
		id, err := runbookID(c, *d.Runbook)
		if err != nil {
			return client.TicketDrillRequest{}, err
		}
		drill.RunbookID = &id
	case drillChaos:
		if d.Runbook != nil {
			return client.TicketDrillRequest{}, errRunbookNotAllowed
		}
		var missing []string
		for _, f := range d.experimentFields() {
			value := f.given
			if value == nil && stored.Type == drillChaos {
				value = f.stored(stored)
			}
			if value == nil || strings.TrimSpace(*value) == "" {
				missing = append(missing, f.flag)
			}
			f.set(&drill, value)
		}
		if len(missing) > 0 {
			return client.TicketDrillRequest{}, experimentMissing(missing)
		}
	}
	return drill, nil
}
