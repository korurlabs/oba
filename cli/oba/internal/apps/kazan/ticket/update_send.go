package ticket

import (
	"cmp"
	"encoding/json"
	"errors"
	"fmt"
	"net/http"
	"reflect"
	"strings"

	"github.com/korurlabs/oba-cli/internal/apps/kazan/milestone"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/terminal"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// ErrPlaybookType refuses --playbook on a ticket type that takes none, which the API would refuse
// with KAZ_VAL_096 or KAZ_VAL_085.
var ErrPlaybookType = errors.New("--playbook applies only to an INCIDENT or a DRILL ticket")

// codeTicketVersionOutdated is the API's refusal of an update based on another version than the
// stored one: someone saved the ticket between the read and the write.
const codeTicketVersionOutdated = "KAZ_STA_043"

// Update changes the ticket ref names. A status alone goes to the status endpoint. Any other
// change reads the ticket, lays the given keys and the resolved link flags over it and sends the
// whole ticket with the version read, since the API replaces every field; when that changes
// nothing, nothing is sent. c records the updated ticket for --json; r makes the lookups.
func Update(c *client.Client, r *Resolver, ref string, p PreparedUpdate) (client.Ticket, error) {
	target, err := r.Ticket(ref)
	if err != nil {
		return client.Ticket{}, err
	}
	if p.statusOnly() {
		status := *p.checked.Status
		if target.Found != nil && target.Found.Status == status {
			return client.Ticket{}, terminal.ErrNothingToUpdate
		}
		updated, err := c.UpdateTicketStatus(target.BoardID, target.ID, status)
		if err != nil {
			return client.Ticket{}, fmt.Errorf("failed to update ticket: %w", err)
		}
		return updated, nil
	}
	detail, err := r.Client().GetTicket(target.BoardID, target.ID)
	if err != nil {
		return client.Ticket{}, fmt.Errorf("failed to read the ticket: %w", err)
	}
	given, err := p.resolveLinks(r, target, detail.Type)
	if err != nil {
		return client.Ticket{}, err
	}
	utcExpiresAt(given)
	body, err := updateBody(detail, given, p.fields)
	if err != nil {
		return client.Ticket{}, err
	}
	if err := fitDrill(body, given); err != nil {
		return client.Ticket{}, err
	}
	if err := checkUpdateExpiration(body, detail.Type); err != nil {
		return client.Ticket{}, err
	}
	read, err := updateBody(detail, nil, p.fields)
	if err != nil {
		return client.Ticket{}, err
	}
	if sameJSON(rawJSON(body), rawJSON(read)) {
		return client.Ticket{}, terminal.ErrNothingToUpdate
	}
	updated, err := c.UpdateTicket(target.BoardID, target.ID, body)
	if err != nil {
		var apiErr *client.APIError
		if errors.As(err, &apiErr) && apiErr.Status == http.StatusConflict && apiErr.Code == codeTicketVersionOutdated {
			return client.Ticket{}, fmt.Errorf("ticket %s was changed by someone else since it was read, so nothing "+
				"was written; run the command again: %w", target.Label(), err)
		}
		return client.Ticket{}, fmt.Errorf("failed to update ticket: %w", explainAgentReviewer(err))
	}
	return updated, nil
}

// resolveLinks returns the given object with the ids the link flags name filled in. The
// --playbook of an INCIDENT is its own playbookId, that of a DRILL its drill.playbookId: the
// given type decides, else a given drill, else the stored type.
func (p PreparedUpdate) resolveLinks(r *Resolver, target Target, storedType string) (map[string]json.RawMessage, error) {
	links := p.in.Links
	given := make(map[string]json.RawMessage, len(p.in.Object)+len(links.targets()))
	for key, value := range p.in.Object {
		given[key] = value
	}
	drill, _ := nestedObject(given, keyDrill)
	if drill == nil {
		drill = map[string]json.RawMessage{}
	}
	var err error
	var ids []string
	if links.Assignee != nil {
		if ids, err = assigneeIDs(r.Client(), target.BoardID, *links.Assignee); err != nil {
			return nil, err
		}
		given["assigneeIds"] = rawJSON(append([]string{}, ids...))
	}
	if links.Reviewer != nil {
		if ids, err = peopleIDs(r.Client(), "reviewer", *links.Reviewer); err != nil {
			return nil, err
		}
		given["reviewerIds"] = rawJSON(append([]string{}, ids...))
	}
	if links.Milestone != nil {
		m, err := milestone.Resolve(r.Client(), target.BoardID, *links.Milestone)
		if err != nil {
			return nil, err
		}
		given["milestoneId"] = rawJSON(m.ID)
	}
	if links.Control != nil {
		id, err := controlID(r, *links.Control)
		if err != nil {
			return nil, err
		}
		given["controlId"] = rawJSON(id)
	}
	if links.Vulnerability != nil {
		fixes, err := resolveVulnerability(r, *links.Vulnerability)
		if err != nil {
			return nil, err
		}
		given["vulnerabilityId"] = rawJSON(fixes.ID)
	}
	if links.Parent != nil {
		id, err := updateParent(r, strings.TrimSpace(*links.Parent), target)
		if err != nil {
			return nil, err
		}
		given["parentTicketId"] = rawJSON(id)
	}
	if links.Runbook != nil {
		id, err := runbookID(r.Client(), *links.Runbook)
		if err != nil {
			return nil, err
		}
		drill["runbookId"] = rawJSON(id)
		given[keyDrill] = rawJSON(drill)
	}
	if links.Playbook != nil {
		typ := storedType
		if p.checked.Type != nil {
			typ = *p.checked.Type
		} else if _, ok := nestedObject(p.in.Object, keyDrill); ok {
			typ = typeDrill
		}
		if typ != typeIncident && typ != typeDrill {
			return nil, fmt.Errorf("ticket %s is a %s: %w", target.Label(), cell(typ), ErrPlaybookType)
		}
		id, err := playbookID(r.Client(), *links.Playbook)
		if err != nil {
			return nil, err
		}
		if typ == typeIncident {
			given["playbookId"] = rawJSON(id)
		} else {
			drill["playbookId"] = rawJSON(id)
			given[keyDrill] = rawJSON(drill)
		}
	}
	if links.Asset != nil {
		if typ := cmp.Or(p.checked.Type, &storedType); *typ != typeExpiration {
			return nil, fmt.Errorf("ticket %s is a %s: %w", target.Label(), cell(*typ), errExpirationOnly)
		}
		id, err := assetID(r, *links.Asset)
		if err != nil {
			return nil, err
		}
		expiration, _ := nestedObject(given, keyExpiration)
		if expiration == nil {
			expiration = map[string]json.RawMessage{}
		}
		expiration["assetId"] = rawJSON(id)
		given[keyExpiration] = rawJSON(expiration)
	}
	return given, nil
}

// droppedByDrillType names, per drill type, the stored drill fields it does not take: a
// procedure test tests one runbook, a response exercise rehearses a playbook, and only a chaos
// experiment states the five experiment fields.
var droppedByDrillType = map[string][]string{
	drillProcedureTest:    {"playbookId", "hypothesis", "scope", "allowedFaults", "abortConditions", "rollback"},
	drillResponseExercise: {"runbookId", "hypothesis", "scope", "allowedFaults", "abortConditions", "rollback"},
	drillChaos:            {"runbookId"},
}

// fitDrill makes the drill of body follow its drill type and checks it before the write. A
// stored field the drill type does not take is cleared, so that a change of drill type drops
// the old type's links and fields; a given one is kept and refused by the drill rules, which
// also refuse a drill missing what its type needs and a drill on a ticket of another type.
func fitDrill(body, given map[string]json.RawMessage) error {
	drill, ok := nestedObject(body, keyDrill)
	if ok {
		givenDrill, _ := nestedObject(given, keyDrill)
		var drillType string
		_ = json.Unmarshal(drill["type"], &drillType) // a drill type of another JSON type stays and is refused below
		for _, name := range droppedByDrillType[drillType] {
			if _, kept := givenDrill[name]; !kept {
				drill[name] = json.RawMessage("null")
			}
		}
		body[keyDrill] = rawJSON(drill)
	}
	merged, err := DecodeChecked(body)
	if err != nil {
		return err
	}
	var typ string
	if merged.Type != nil {
		typ = *merged.Type
	}
	return checkCreateDrill(typ, merged.Drill, nil, nil)
}

// sameJSON reports whether a and b hold the same JSON value, whatever their spacing and key
// order.
func sameJSON(a, b json.RawMessage) bool {
	var left, right any
	return json.Unmarshal(a, &left) == nil && json.Unmarshal(b, &right) == nil && reflect.DeepEqual(left, right)
}

// updateParent resolves the --parent of an update to a ticket id. The API looks the parent up on
// the ticket's own board, so a key of another board is refused here with a clear message rather
// than as "ticket not found" from the API. An id carries no board and is sent as given.
func updateParent(r *Resolver, ref string, child Target) (string, error) {
	parentID := ref
	if !userinput.IsID(ref) {
		parent, err := r.Ticket(ref)
		if err != nil {
			return "", fmt.Errorf("failed to resolve --parent: %w", err)
		}
		if !strings.EqualFold(parent.BoardID, child.BoardID) {
			return "", fmt.Errorf("parent %s is on another board than the ticket; a sub-ticket must be on its parent's board", ref)
		}
		parentID = parent.ID
	}
	if strings.EqualFold(parentID, child.ID) {
		return "", errors.New("a ticket cannot be its own parent")
	}
	return parentID, nil
}
