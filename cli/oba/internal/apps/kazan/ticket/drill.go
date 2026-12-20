package ticket

import (
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// The drill types. A procedure test asks whether the team can still carry out a runbook's steps,
// so it names that runbook. A response exercise asks whether the team handles a whole situation
// end to end, so it names the playbook it rehearses. A chaos experiment asks whether the system
// survives an injected fault and follows no runbook: it states its hypothesis, scope, allowed
// faults, abort conditions and rollback instead, and may name a playbook as the response under
// test.
const (
	drillProcedureTest    = "PROCEDURE_TEST"
	drillResponseExercise = "RESPONSE_EXERCISE"
	drillChaos            = "CHAOS_EXPERIMENT"
)

// DrillTypes are the kinds of exercise a DRILL ticket runs, in the API's declaration order.
var DrillTypes = []string{drillProcedureTest, drillResponseExercise, drillChaos}

// typeDrill is the ticket type that carries a drill.
const typeDrill = "DRILL"

// maxDrillIntervalMonths is the longest interval the API takes; 0 is taken here as a one-off
// drill.
const maxDrillIntervalMonths = 36

// DrillInput is the drill flags of create or update; a nil field was not given. IntervalMonths 0
// makes the drill one-off. Runbook belongs to a procedure test only; Playbook to a response
// exercise, which needs it, and to a chaos experiment, which may name one; the five experiment
// fields (Hypothesis to Rollback) to a chaos experiment only. ClearPlaybook, on update only,
// drops the stored playbook of a chaos experiment.
type DrillInput struct {
	Type            *string
	Runbook         *string
	Playbook        *string
	ClearPlaybook   bool
	IntervalMonths  *int
	Hypothesis      *string
	ChaosScope      *string
	AllowedFaults   *string
	AbortConditions *string
	Rollback        *string
}

// errDrillOnly refuses a drill on a create type other than DRILL, which the API would refuse with
// KAZ_VAL_085.
var errDrillOnly = errors.New(`"drill" and --runbook apply only to "type": "DRILL"`)

// errDrillTypeRequired refuses a DRILL create without its drill type, which the API would refuse
// with KAZ_VAL_084.
var errDrillTypeRequired = errors.New(`a DRILL ticket needs "drill" with its "type": ` + orList(DrillTypes))

// errDrillRequired refuses a procedure test without its runbook, which the API would refuse with
// KAZ_VAL_093.
var errDrillRequired = errors.New("a PROCEDURE_TEST drill needs drill.runbookId or --runbook, the runbook whose steps it tests")

// errPlaybookRequired refuses a response exercise without its playbook, which the API would
// refuse with KAZ_VAL_093.
var errPlaybookRequired = errors.New("a RESPONSE_EXERCISE drill needs drill.playbookId or --playbook, the playbook " +
	"whose response it rehearses")

// errRunbookNotAllowed refuses a runbook on a drill other than a procedure test, which the API
// would refuse with KAZ_VAL_094.
var errRunbookNotAllowed = errors.New("drill.runbookId and --runbook apply only to a PROCEDURE_TEST drill: a " +
	"RESPONSE_EXERCISE works its playbook's runbooks and a CHAOS_EXPERIMENT follows no runbook")

// errPlaybookNotAllowed refuses a playbook on a procedure test, which the API would refuse with
// KAZ_VAL_094.
var errPlaybookNotAllowed = errors.New("drill.playbookId and --playbook do not apply to a PROCEDURE_TEST drill, " +
	"which tests one runbook: a RESPONSE_EXERCISE rehearses a playbook")

// errClearPlaybookRequired refuses --clear-playbook on a response exercise, which cannot be
// without its playbook.
var errClearPlaybookRequired = errors.New("--clear-playbook cannot be used on a RESPONSE_EXERCISE drill: it needs " +
	"its playbook; give another one with --playbook")

// errRunbookAndPlaybook refuses both links without a drill type, since no drill type takes both.
var errRunbookAndPlaybook = errors.New("--runbook and --playbook cannot be used together: a PROCEDURE_TEST " +
	"names a runbook, a RESPONSE_EXERCISE or CHAOS_EXPERIMENT a playbook")

// experimentField is one of the five fields of a chaos experiment: its --flag, the value given (nil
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
		{"--hypothesis", d.Hypothesis,
			func(s client.TicketDrill) *string { return s.Hypothesis },
			func(r *client.TicketDrillRequest, v *string) { r.Hypothesis = v }},
		{"--chaos-scope", d.ChaosScope,
			func(s client.TicketDrill) *string { return s.Scope },
			func(r *client.TicketDrillRequest, v *string) { r.Scope = v }},
		{"--allowed-faults", d.AllowedFaults,
			func(s client.TicketDrill) *string { return s.AllowedFaults },
			func(r *client.TicketDrillRequest, v *string) { r.AllowedFaults = v }},
		{"--abort-conditions", d.AbortConditions,
			func(s client.TicketDrill) *string { return s.AbortConditions },
			func(r *client.TicketDrillRequest, v *string) { r.AbortConditions = v }},
		{"--rollback", d.Rollback,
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
	return d.Type != nil || d.Runbook != nil || d.Playbook != nil || d.ClearPlaybook || d.IntervalMonths != nil ||
		len(d.experimentGiven()) > 0
}

// orList writes values as "a, b or c".
func orList(values []string) string {
	return andList(values, "or")
}

// andList writes values as "a, b <word> c".
func andList(values []string, word string) string {
	if len(values) == 1 {
		return values[0]
	}
	return strings.Join(values[:len(values)-1], ", ") + " " + word + " " + values[len(values)-1]
}

// experimentMissing refuses a chaos experiment without some of its fields, named as flags or keys,
// which the API would refuse with KAZ_VAL_093; a blank value counts as missing.
func experimentMissing(names []string) error {
	return fmt.Errorf("a CHAOS_EXPERIMENT drill needs %s (a blank value counts as missing)", andList(names, "and"))
}

// experimentNotAllowed refuses experiment fields, named as flags or keys, on a drill that is not a
// chaos experiment, which the API would refuse with KAZ_VAL_094.
func experimentNotAllowed(names []string) error {
	verb := "applies"
	if len(names) > 1 {
		verb = "apply"
	}
	return fmt.Errorf("%s %s only to a CHAOS_EXPERIMENT drill", andList(names, "and"), verb)
}

// checkPlaybookRef refuses a --playbook value that is neither an id nor a playbook key, and a
// blank one, before any call.
func checkPlaybookRef(ref string) error {
	if userinput.IsID(strings.TrimSpace(ref)) {
		return nil
	}
	if _, err := client.ParsePlaybookKey(ref); err != nil {
		return fmt.Errorf("--playbook: %w", err)
	}
	return nil
}

// check refuses a malformed drill flag before any call: an unknown drill type, an interval out of
// range, a runbook or playbook that is neither an id nor a key, a blank experiment field, and a
// link or experiment field that the given drill type does not take. Without --drill-type,
// --runbook with an experiment flag or with --playbook is refused, since no drill type takes
// both. It returns d with the drill type in the API's spelling and the experiment fields trimmed.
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
	if d.Playbook != nil {
		if d.ClearPlaybook {
			return DrillInput{}, ErrPlaybookAndClear
		}
		if err := checkPlaybookRef(*d.Playbook); err != nil {
			return DrillInput{}, err
		}
	}
	if d.IntervalMonths != nil && (*d.IntervalMonths < 0 || *d.IntervalMonths > maxDrillIntervalMonths) {
		return DrillInput{}, fmt.Errorf("--interval-months must be 1 to %d, or 0 for a one-off drill, got %d",
			maxDrillIntervalMonths, *d.IntervalMonths)
	}
	experiment := d.experimentGiven()
	if d.Type != nil {
		if err := d.checkLinksOf(*d.Type, experiment); err != nil {
			return DrillInput{}, err
		}
	} else {
		switch {
		case d.Runbook != nil && len(experiment) > 0:
			return DrillInput{}, fmt.Errorf("--runbook and %s cannot be used together: --runbook belongs to a "+
				"PROCEDURE_TEST drill, the experiment flags to a CHAOS_EXPERIMENT", andList(experiment, "and"))
		case d.Runbook != nil && d.Playbook != nil:
			return DrillInput{}, errRunbookAndPlaybook
		}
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

// checkLinksOf refuses the given links and experiment fields that drill type typ does not take:
// a procedure test takes no playbook, a response exercise no runbook and cannot drop its
// playbook, a chaos experiment no runbook, and only a chaos experiment takes the experiment
// fields.
func (d DrillInput) checkLinksOf(typ string, experiment []string) error {
	if typ != drillChaos && len(experiment) > 0 {
		return experimentNotAllowed(experiment)
	}
	switch typ {
	case drillProcedureTest:
		if d.Playbook != nil {
			return errPlaybookNotAllowed
		}
	case drillResponseExercise:
		if d.Runbook != nil {
			return errRunbookNotAllowed
		}
		if d.ClearPlaybook {
			return errClearPlaybookRequired
		}
	case drillChaos:
		if d.Runbook != nil {
			return errRunbookNotAllowed
		}
	}
	return nil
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

// checkCreateDrill refuses, before any call, a drill or --runbook on a create of another type,
// and a DRILL create without its drill or without what its drill type needs: a procedure test its
// runbook, a response exercise its playbook, a chaos experiment all five experiment fields, none
// blank. drill is the object's, sent as read; runbook and playbook are the flags that fill its
// links, which Links.Check keeps apart from its runbookId and playbookId.
func checkCreateDrill(typ string, drill *client.TicketDrillRequest, runbook, playbook *string) error {
	if typ != typeDrill {
		if drill != nil || runbook != nil {
			return errDrillOnly
		}
		return nil
	}
	if drill == nil || drill.Type == "" {
		return errDrillTypeRequired
	}
	if err := keyValue("drill.type", drill.Type, DrillTypes); err != nil {
		return err
	}
	if m := drill.IntervalMonths; m != nil && (*m < 1 || *m > maxDrillIntervalMonths) {
		return fmt.Errorf("drill.intervalMonths must be 1 to %d, or null for a one-off drill, got %d", maxDrillIntervalMonths, *m)
	}
	if runbook != nil && !userinput.IsID(strings.TrimSpace(*runbook)) {
		if _, err := client.ParseRunbookKey(*runbook); err != nil {
			return fmt.Errorf("--runbook: %w", err)
		}
	}
	links := DrillInput{Runbook: orGiven(runbook, drill.RunbookID), Playbook: orGiven(playbook, drill.PlaybookID)}
	var given, missing []string
	for _, f := range experimentKeys(*drill) {
		if f.value != nil {
			given = append(given, f.key)
		}
		if f.value == nil || strings.TrimSpace(*f.value) == "" {
			missing = append(missing, f.key)
		}
	}
	if err := links.checkLinksOf(drill.Type, given); err != nil {
		return err
	}
	switch drill.Type {
	case drillProcedureTest:
		if links.Runbook == nil {
			return errDrillRequired
		}
	case drillResponseExercise:
		if links.Playbook == nil {
			return errPlaybookRequired
		}
	case drillChaos:
		if len(missing) > 0 {
			return experimentMissing(missing)
		}
	}
	return nil
}

type experimentKey struct {
	key   string
	value *string
}

// experimentKeys is the five experiment fields of a drill object, each with its key as the
// messages name it.
func experimentKeys(d client.TicketDrillRequest) []experimentKey {
	return []experimentKey{
		{"drill.hypothesis", d.Hypothesis}, {"drill.scope", d.Scope}, {"drill.allowedFaults", d.AllowedFaults},
		{"drill.abortConditions", d.AbortConditions}, {"drill.rollback", d.Rollback},
	}
}

// orGiven is flag when it was given, else key.
func orGiven(flag, key *string) *string {
	if flag != nil {
		return flag
	}
	return key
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
	switch *d.Type {
	case drillProcedureTest:
		return d.Runbook == nil
	case drillResponseExercise:
		return d.Playbook == nil
	case drillChaos:
		return len(d.experimentGiven()) < len(d.experimentFields()) || (d.Playbook == nil && !d.ClearPlaybook)
	}
	return false
}

// mergeDrill builds the drill an update sends: the given flags over the ticket's current drill,
// read through c, an unrecorded client. The merged type decides what the drill keeps and drops
// every stored link it forbids: a procedure test keeps its runbook and drops the playbook and the
// experiment fields, a response exercise keeps its playbook and drops the runbook and the
// experiment fields, a chaos experiment keeps the five fields and its playbook, if any, and drops
// the runbook. A move to a type whose required link or experiment field is still empty is refused
// before the update is sent.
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
	if err := d.checkLinksOf(drill.Type, d.experimentGiven()); err != nil {
		return client.TicketDrillRequest{}, err
	}
	switch drill.Type {
	case drillProcedureTest:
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
	case drillResponseExercise:
		id, err := mergedPlaybook(c, d, stored)
		if err != nil {
			return client.TicketDrillRequest{}, err
		}
		if id == nil {
			return client.TicketDrillRequest{}, fmt.Errorf("%w: ticket %s has none", errPlaybookRequired, key)
		}
		drill.PlaybookID = id
	case drillChaos:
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
		id, err := mergedPlaybook(c, d, stored)
		if err != nil {
			return client.TicketDrillRequest{}, err
		}
		drill.PlaybookID = id
	}
	return drill, nil
}

// mergedPlaybook is the playbook a response exercise or chaos experiment keeps: the one --playbook
// names, none after --clear-playbook, else the stored one, whichever of the two types stored it.
func mergedPlaybook(c *client.Client, d DrillInput, stored client.TicketDrill) (*string, error) {
	switch {
	case d.Playbook != nil:
		id, err := playbookID(c, *d.Playbook)
		if err != nil {
			return nil, err
		}
		return &id, nil
	case d.ClearPlaybook:
		return nil, nil
	default:
		return stored.PlaybookID, nil
	}
}
