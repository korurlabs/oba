package ticket

import (
	"cmp"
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

// DrillOutcomes are how a drill can end against its success criteria, in the API's declaration
// order.
var DrillOutcomes = []string{"PASSED", "PARTIALLY_PASSED", "FAILED"}

// typeDrill is the ticket type that carries a drill.
const typeDrill = "DRILL"

// maxDrillIntervalMonths is the longest interval the API takes; null makes a drill one-off.
const maxDrillIntervalMonths = 36

// drillLinks are the runbook and playbook a drill names, as a flag or a key; nil when neither
// gives it.
type drillLinks struct {
	Runbook  *string
	Playbook *string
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

// experimentMissing refuses a chaos experiment without some of its fields, which the API would
// refuse with KAZ_VAL_093; a blank value counts as missing.
func experimentMissing(names []string) error {
	return fmt.Errorf("a CHAOS_EXPERIMENT drill needs %s (a blank value counts as missing)", andList(names, "and"))
}

// experimentNotAllowed refuses experiment fields on a drill that is not a chaos experiment, which
// the API would refuse with KAZ_VAL_094.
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

// checkLinksOf refuses the given links and experiment fields that drill type typ does not take:
// a procedure test takes no playbook, a response exercise and a chaos experiment no runbook, and
// only a chaos experiment takes the experiment fields.
func (d drillLinks) checkLinksOf(typ string, experiment []string) error {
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
	case drillChaos:
		if d.Runbook != nil {
			return errRunbookNotAllowed
		}
	}
	return nil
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
	if drill.Outcome != nil {
		if err := keyValue("drill.outcome", *drill.Outcome, DrillOutcomes); err != nil {
			return err
		}
	}
	if runbook != nil && !userinput.IsID(strings.TrimSpace(*runbook)) {
		if _, err := client.ParseRunbookKey(*runbook); err != nil {
			return fmt.Errorf("--runbook: %w", err)
		}
	}
	links := drillLinks{Runbook: cmp.Or(runbook, drill.RunbookID), Playbook: cmp.Or(playbook, drill.PlaybookID)}
	var given, missing []string
	keys := []string{"hypothesis", "scope", "allowedFaults", "abortConditions", "rollback"}
	for i, value := range []*string{drill.Hypothesis, drill.Scope, drill.AllowedFaults, drill.AbortConditions, drill.Rollback} {
		if value != nil {
			given = append(given, "drill."+keys[i])
		}
		if value == nil || strings.TrimSpace(*value) == "" {
			missing = append(missing, "drill."+keys[i])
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
