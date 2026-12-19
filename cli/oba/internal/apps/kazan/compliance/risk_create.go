package compliance

import (
	"encoding/json"
	"errors"
	"fmt"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/apidocs"
	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// errRiskNeedsAsset refuses a risk without an asset before any write: every risk is a scenario on
// at least one asset.
var errRiskNeedsAsset = errors.New("a risk needs at least one asset: give --asset KAST-03, or assetIds in the object")

// errRiskNeedsOwner refuses a risk without an owner before any write: every risk is owned by a
// user of the organization, the one person who approves it.
var errRiskNeedsOwner = errors.New("a risk needs an owner: give --owner with an e-mail or a user id, or ownerId in the object")

// approvalKeys are the keys a risk object once used to state its approval.
var approvalKeys = []string{"approval", "approvedOn", "approvedBy"}

// errApprovalKeys refuses a risk object that states its approval. ISO/IEC 27001 6.1.3 f) gives the
// approval to the risk's owner, so the API takes none in a create or an update: a new risk is a
// DRAFT, and a change to its rating, treatment, residual level or owner sends an approved risk back
// to IN_REVIEW.
var errApprovalKeys = errors.New("approval, approvedOn and approvedBy are no longer sent: a new risk is a DRAFT " +
	"and only its owner approves it, with 'oba kazan compliance risk approve'; remove those keys")

// refuseApprovalKeys refuses obj before any call when it has one of approvalKeys, so that the user
// learns how a risk is approved now instead of reading an unknown-key refusal.
func refuseApprovalKeys(obj map[string]json.RawMessage) error {
	for _, key := range approvalKeys {
		if _, ok := obj[key]; ok {
			return errApprovalKeys
		}
	}
	return nil
}

// ownerIDField is the request key of the user who owns a risk, an asset or a policy.
const ownerIDField = "ownerId"

// CreateRisk checks the keys of obj against the request fields and creates the risk. Without
// assetKeys and owner it sends body, the text obj was parsed from, as it is, so that the API alone
// judges the values. With assetKeys, each is resolved through the exact key filter of the asset
// list and their ids replace any assetIds of obj; with owner, an e-mail or a user id resolved as
// ResolveOwner does, its user id replaces any ownerId of obj; the object is then sent
// re-encoded.
func CreateRisk(c *client.Client, fields []apidocs.Field, body json.RawMessage, obj map[string]json.RawMessage,
	assetKeys []string, owner string) (client.ComplianceRisk, error) {
	if err := refuseApprovalKeys(obj); err != nil {
		return client.ComplianceRisk{}, err
	}
	if err := apidocs.CheckKeys(obj, fields); err != nil {
		return client.ComplianceRisk{}, err
	}
	if _, ok := obj[assetIDsField]; !ok && len(assetKeys) == 0 {
		return client.ComplianceRisk{}, errRiskNeedsAsset
	}
	if _, ok := obj[ownerIDField]; !ok && strings.TrimSpace(owner) == "" {
		return client.ComplianceRisk{}, errRiskNeedsOwner
	}
	if len(assetKeys) == 0 && strings.TrimSpace(owner) == "" {
		return c.CreateComplianceRisk(body)
	}
	if err := setRiskRefs(c, obj, assetKeys, owner); err != nil {
		return client.ComplianceRisk{}, err
	}
	return c.CreateComplianceRisk(obj)
}

// setRiskRefs resolves the asset keys and the owner given by flag, when any, and sets their ids
// in obj, replacing the assetIds and the ownerId it has.
func setRiskRefs(c *client.Client, obj map[string]json.RawMessage, assetKeys []string, owner string) error {
	if err := setOwnerID(c, obj, owner); err != nil {
		return err
	}
	if len(assetKeys) > 0 {
		ids, err := assetIDsValue(c, assetKeys)
		if err != nil {
			return err
		}
		obj[assetIDsField] = ids
	}
	return nil
}

// setOwnerID resolves owner, an e-mail or a user id given by --owner, as ResolveOwner does and
// sets its user id in obj, replacing the ownerId it has. An empty owner leaves obj as it is.
func setOwnerID(c *client.Client, obj map[string]json.RawMessage, owner string) error {
	if strings.TrimSpace(owner) == "" {
		return nil
	}
	id, err := ResolveOwner(c, "--owner", owner)
	if err != nil {
		return err
	}
	value, err := json.Marshal(id)
	if err != nil {
		return fmt.Errorf("failed to encode the owner id: %w", err)
	}
	obj[ownerIDField] = value
	return nil
}

// assetIDsValue resolves asset keys to their ids, as the JSON array the request takes.
func assetIDsValue(c *client.Client, keys []string) (json.RawMessage, error) {
	ids, err := resolveAssetIDs(c, keys)
	if err != nil {
		return nil, err
	}
	return encodeIDs(ids)
}
