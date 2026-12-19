package compliance

import (
	"encoding/json"
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// policyBodyField holds the text of a policy, in Markdown.
const policyBodyField = "body"

// errPolicyNeedsOwner refuses a policy without an owner before any write: every policy is owned by
// a member of the organization, who answers for it and reviews it.
var errPolicyNeedsOwner = errors.New("a policy needs an owner: give --owner with an e-mail or a user id, or ownerId in the object")

// PolicyExtras are what the create and update flags add to the JSON object: Body, when set, is the
// text of a file and replaces the object's body; Controls are control keys, ids or names whose ids
// replace its controlIds; Owner is an e-mail or a user id, resolved as ResolveOwner does, whose user
// id replaces its ownerId.
type PolicyExtras struct {
	Body     *string
	Controls []string
	Owner    string
}

// hasOwner reports whether --owner names the policy's owner.
func (e PolicyExtras) hasOwner() bool {
	return strings.TrimSpace(e.Owner) != ""
}

// CreatePolicy checks the keys of obj against the request fields and creates the policy. A policy
// needs an owner, from --owner or ownerId. Without extras it sends body, the text obj was parsed
// from, as it is, so that the API alone judges the values. With a body file, --control or --owner,
// the body, the ids of the controls, each resolved exactly, and the owner's user id replace those
// of obj, and the object is sent re-encoded.
func CreatePolicy(c *client.Client, fields []apidocs.Field, body json.RawMessage, obj map[string]json.RawMessage,
	extras PolicyExtras) (client.CompliancePolicy, error) {
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.CompliancePolicy{}, err
	}
	if _, ok := obj[ownerIDField]; !ok && !extras.hasOwner() {
		return client.CompliancePolicy{}, errPolicyNeedsOwner
	}
	if extras.Body == nil && len(extras.Controls) == 0 && !extras.hasOwner() {
		return c.CreateCompliancePolicy(body)
	}
	if err := extras.apply(c, obj); err != nil {
		return client.CompliancePolicy{}, err
	}
	return c.CreateCompliancePolicy(obj)
}

// apply lays the body file over obj first, then the owner's user id and the resolved control ids.
func (e PolicyExtras) apply(c *client.Client, obj map[string]json.RawMessage) error {
	if err := e.applyBody(obj); err != nil {
		return err
	}
	if err := setOwnerID(c, obj, e.Owner); err != nil {
		return err
	}
	if len(e.Controls) == 0 {
		return nil
	}
	ids, err := controlIDsValue(c, e.Controls)
	if err != nil {
		return err
	}
	obj[controlIDsField] = ids
	return nil
}

// applyBody sets the body of obj to the text of the body file, when one was given.
func (e PolicyExtras) applyBody(obj map[string]json.RawMessage) error {
	if e.Body == nil {
		return nil
	}
	value, err := json.Marshal(*e.Body)
	if err != nil {
		return fmt.Errorf("failed to encode the policy text: %w", err)
	}
	obj[policyBodyField] = value
	return nil
}

// controlIDsValue resolves control keys, ids or names exactly, each to one control, and returns
// their ids as the JSON array the request takes; a control named twice is sent once.
func controlIDsValue(c *client.Client, args []string) (json.RawMessage, error) {
	var ids []string
	seen := map[string]bool{}
	for _, arg := range args {
		ch, err := ResolveControl(c, arg)
		if err != nil {
			return nil, err
		}
		if seen[ch.ID] {
			continue
		}
		seen[ch.ID] = true
		ids = append(ids, ch.ID)
	}
	return encodeIDs(ids)
}
