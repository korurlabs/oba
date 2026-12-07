package compliance

import (
	"slices"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// SetControlAssets makes the assets control protects exactly the ones keys name, each resolved
// through the exact key filter before any write, and returns their keys in the given order. The
// control's response carries no assets, so the current links are read from the asset list, where
// each asset names its controls; when they already are the wanted set nothing is written and the
// bool is false.
func SetControlAssets(c *client.Client, control client.ComplianceControlDetail, keys []string) ([]string, bool, error) {
	wanted, err := assets(c).resolveAll(keys)
	if err != nil {
		return nil, false, err
	}
	all, err := c.Unrecorded().ListComplianceAssets(client.ComplianceListQuery{})
	if err != nil {
		return nil, false, err
	}
	current := map[string]bool{}
	for _, a := range all {
		if slices.ContainsFunc(a.Controls, func(ct client.ComplianceRiskControl) bool { return ct.ID == control.ID }) {
			current[a.ID] = true
		}
	}
	ids := make([]string, len(wanted))
	linked := make([]string, len(wanted))
	same := len(wanted) == len(current)
	for i, a := range wanted {
		ids[i] = a.ID
		linked[i] = a.Key
		if !current[a.ID] {
			same = false
		}
	}
	if same {
		return linked, false, nil
	}
	if _, err := c.SetComplianceControlAssets(control.ID, client.ComplianceControlAssetsRequest{AssetIDs: ids}); err != nil {
		return nil, false, err
	}
	return linked, true, nil
}
