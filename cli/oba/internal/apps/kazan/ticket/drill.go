package ticket

import (
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/compliance"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// DrillTypes are the kinds of exercise a DRILL ticket runs, in the API's declaration order.
var DrillTypes = []string{"CHAOS_ENGINEERING", "BACKUP_RESTORE", "DISASTER_RECOVERY", "SECURITY_INCIDENT"}

// typeDrill is the ticket type that carries a drill, risks and controls.
const typeDrill = "DRILL"

// The limits the API puts on a drill: the interval in months, where 0 is taken here as a one-off
// drill, and the number of risks and of controls.
const (
	maxDrillIntervalMonths = 36
	maxDrillLinks          = 20
)

// DrillInput is the drill flags of create or update; a nil field was not given. Risks and
// Controls are comma-separated keys or ids; an empty value given on update unlinks them all.
// IntervalMonths 0 makes the drill one-off.
type DrillInput struct {
	Type           *string
	Playbook       *string
	IntervalMonths *int
	Risks          *string
	Controls       *string
}

// errDrillOnly refuses drill flags with a create type other than DRILL, which the API would
// refuse with KAZ_VAL_085.
var errDrillOnly = errors.New("--drill-type, --playbook, --interval-months, --risk and --drill-control apply only to --type DRILL")

// errDrillRequired refuses a DRILL ticket without its drill type and playbook, which the API would
// refuse with KAZ_VAL_084.
var errDrillRequired = errors.New("a DRILL ticket needs --drill-type and --playbook")

// given reports whether any drill flag was given.
func (d DrillInput) given() bool {
	return d.Type != nil || d.Playbook != nil || d.IntervalMonths != nil || d.Risks != nil || d.Controls != nil
}

// drillGiven reports whether a flag of the drill object itself was given.
func (d DrillInput) drillGiven() bool {
	return d.Type != nil || d.Playbook != nil || d.IntervalMonths != nil
}

// check refuses a malformed drill flag before any call: an unknown drill type, an interval out of
// range, a playbook that is neither an id nor a key, and more risks or controls than the API takes.
// It returns d with the drill type in the API's spelling.
func (d DrillInput) check() (DrillInput, error) {
	if d.Type != nil {
		typ, err := EnumValue("drill-type", *d.Type, DrillTypes)
		if err != nil {
			return DrillInput{}, err
		}
		d.Type = &typ
	}
	if d.Playbook != nil && !userinput.IsID(*d.Playbook) {
		if _, err := client.ParsePlaybookKey(*d.Playbook); err != nil {
			return DrillInput{}, fmt.Errorf("--playbook: %w", err)
		}
	}
	if d.IntervalMonths != nil && (*d.IntervalMonths < 0 || *d.IntervalMonths > maxDrillIntervalMonths) {
		return DrillInput{}, fmt.Errorf("--interval-months must be 1 to %d, or 0 for a one-off drill, got %d",
			maxDrillIntervalMonths, *d.IntervalMonths)
	}
	for _, list := range []struct {
		flag  string
		value *string
	}{{"risk", d.Risks}, {"drill-control", d.Controls}} {
		if list.value == nil {
			continue
		}
		if n := len(userinput.SplitCSV(*list.value)); n > maxDrillLinks {
			return DrillInput{}, fmt.Errorf("--%s takes at most %d keys, got %d", list.flag, maxDrillLinks, n)
		}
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

// playbookID resolves --playbook: an id is sent as given, and the API checks that it is a live
// playbook of the organization; a key is found through the exact key filter of the playbook list,
// so that it names exactly one playbook or exits 2.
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

// riskIDs resolves the comma-separated risk keys or ids of --risk, each to exactly one risk of the
// organization; an empty list is an empty, not a nil, slice, so that an update unlinks them all.
func riskIDs(c *client.Client, csv string) ([]string, error) {
	return linkIDs(csv, "risk", func(ref string) (string, error) {
		r, err := compliance.ResolveRiskRow(c, ref)
		return r.ID, err
	})
}

// controlIDs resolves --drill-control as riskIDs resolves --risk.
func controlIDs(c *client.Client, csv string) ([]string, error) {
	return linkIDs(csv, "drill-control", func(ref string) (string, error) {
		ch, err := compliance.ResolveControl(c, ref)
		return ch.ID, err
	})
}

// linkIDs resolves each entry of csv with resolve, in the order given; an entry named twice is
// sent once.
func linkIDs(csv, flag string, resolve func(string) (string, error)) ([]string, error) {
	ids := []string{}
	seen := map[string]bool{}
	for _, ref := range userinput.SplitCSV(csv) {
		id, err := resolve(ref)
		if err != nil {
			return nil, fmt.Errorf("--%s %s: %w", flag, ref, err)
		}
		if key := strings.ToLower(id); !seen[key] {
			seen[key] = true
			ids = append(ids, id)
		}
	}
	return ids, nil
}

// checkCreateDrill refuses drill flags on a create of another type, and a DRILL create without its
// drill type or playbook, before any call.
func checkCreateDrill(typ string, d DrillInput) error {
	if typ != typeDrill {
		if d.given() {
			return errDrillOnly
		}
		return nil
	}
	if d.Type == nil || d.Playbook == nil {
		return errDrillRequired
	}
	return nil
}

// createDrill fills the drill, risks and controls of a DRILL create, resolving every key through
// c, an unrecorded client.
func createDrill(c *client.Client, d DrillInput, req *client.TicketCreateRequest) error {
	if d.Type == nil || d.Playbook == nil {
		return nil
	}
	id, err := playbookID(c, *d.Playbook)
	if err != nil {
		return err
	}
	drill := client.TicketDrillRequest{Type: *d.Type, PlaybookID: id}
	if d.IntervalMonths != nil {
		drill.IntervalMonths = interval(*d.IntervalMonths)
	}
	req.Drill = &drill
	if d.Risks != nil {
		if req.RiskIDs, err = riskIDs(c, *d.Risks); err != nil {
			return err
		}
	}
	if d.Controls != nil {
		if req.ControlIDs, err = controlIDs(c, *d.Controls); err != nil {
			return err
		}
	}
	return nil
}

// updateDrill fills the drill, risks and controls of an update. The API replaces the stored drill
// as a whole, so a drill flag that was not given is taken from the ticket's current drill, read
// through c, an unrecorded client; a ticket without a drill needs both --drill-type and
// --playbook. Whether the type allows a drill is the API's to judge, since the update may change
// the type or keep DRILL.
func updateDrill(c *client.Client, target Target, d DrillInput, req *client.TicketUpdateRequest) error {
	if d.drillGiven() {
		drill, err := mergeDrill(c, target, d)
		if err != nil {
			return err
		}
		req.Drill = &drill
	}
	if d.Risks != nil {
		ids, err := riskIDs(c, *d.Risks)
		if err != nil {
			return err
		}
		req.RiskIDs = &ids
	}
	if d.Controls != nil {
		ids, err := controlIDs(c, *d.Controls)
		if err != nil {
			return err
		}
		req.ControlIDs = &ids
	}
	return nil
}

// mergeDrill builds the drill an update sends: the given flags over the ticket's current drill.
func mergeDrill(c *client.Client, target Target, d DrillInput) (client.TicketDrillRequest, error) {
	var drill client.TicketDrillRequest
	if d.Type == nil || d.Playbook == nil || d.IntervalMonths == nil {
		detail, err := c.GetTicket(target.BoardID, target.ID)
		if err != nil {
			return client.TicketDrillRequest{}, fmt.Errorf("failed to read the drill of the ticket: %w", err)
		}
		if detail.Drill == nil {
			if d.Type == nil || d.Playbook == nil {
				return client.TicketDrillRequest{}, fmt.Errorf("ticket %s has no drill yet: give --drill-type and --playbook",
					cell(detail.Key))
			}
		} else {
			drill = client.TicketDrillRequest{
				Type: detail.Drill.Type, PlaybookID: detail.Drill.PlaybookID, IntervalMonths: detail.Drill.IntervalMonths,
			}
		}
	}
	if d.Type != nil {
		drill.Type = *d.Type
	}
	if d.Playbook != nil {
		id, err := playbookID(c, *d.Playbook)
		if err != nil {
			return client.TicketDrillRequest{}, err
		}
		drill.PlaybookID = id
	}
	if d.IntervalMonths != nil {
		drill.IntervalMonths = interval(*d.IntervalMonths)
	}
	return drill, nil
}
