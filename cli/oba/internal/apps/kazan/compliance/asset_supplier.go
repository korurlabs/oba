package compliance

import (
	"encoding/json"
	"fmt"
	"net/http"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
	"github.com/korurlabs/oba-cli/internal/dojo/userinput"
)

// NoSupplier is the --supplier value that names no supplier: on update it clears the stored one,
// on list it keeps the assets without one. A supplier really named "none" is named by its id.
const NoSupplier = "none"

// supplierIDField is the request key of the Otak supplier that provides an asset.
const supplierIDField = "supplierId"

// IsNoSupplier reports whether ref is NoSupplier, case ignored.
func IsNoSupplier(ref string) bool {
	return strings.EqualFold(strings.TrimSpace(ref), NoSupplier)
}

// ResolveSupplier resolves ref, the relation id or the name of an Otak supplier, to the supplier's
// id. The organization's suppliers are read once, out of --json, and matched exactly: the id, then
// the name as written, then the name with case ignored. A partial name never matches, because the
// result is written to the asset. flag names the input in the error.
func ResolveSupplier(c *client.Client, flag, ref string) (string, error) {
	ref = strings.TrimSpace(ref)
	if ref == "" {
		return "", fmt.Errorf("%s cannot be empty", flag)
	}
	candidates, err := c.Unrecorded().ListComplianceAssetSupplierCandidates()
	if err != nil {
		return "", err
	}
	supplier, err := matchSupplier(candidates, ref)
	if err != nil {
		return "", fmt.Errorf("%s: %w", flag, err)
	}
	return supplier.ID, nil
}

// matchSupplier picks the supplier ref names among candidates. An id that is not listed is no
// supplier of this organization and exits 2, as the API's 404 would. Otak relation names are not
// unique, so several suppliers with the same name, exact or case ignored, are refused with their
// ids, since only the id tells them apart. The name with case ignored is tried only when no name
// matches as written.
func matchSupplier(candidates []client.ComplianceAssetSupplier, ref string) (client.ComplianceAssetSupplier, error) {
	if userinput.IsID(ref) {
		for _, s := range candidates {
			if strings.EqualFold(s.ID, ref) {
				return s, nil
			}
		}
		return client.ComplianceAssetSupplier{}, supplierNotFound(ref)
	}
	var exact, folded []client.ComplianceAssetSupplier
	for _, s := range candidates {
		if s.Name == ref {
			exact = append(exact, s)
		}
		if strings.EqualFold(s.Name, ref) {
			folded = append(folded, s)
		}
	}
	matches := exact
	if len(matches) == 0 {
		matches = folded
	}
	switch len(matches) {
	case 1:
		return matches[0], nil
	case 0:
		return client.ComplianceAssetSupplier{}, supplierNotFound(ref)
	default:
		return client.ComplianceAssetSupplier{}, severalSuppliers(ref, matches)
	}
}

// severalSuppliers refuses a supplier name that several suppliers share and lists their ids, so
// the caller can name the one meant.
func severalSuppliers(ref string, matches []client.ComplianceAssetSupplier) error {
	lines := make([]string, len(matches))
	for i, s := range matches {
		lines[i] = fmt.Sprintf("  %s  %s", s.ID, guardrail.OneLine(s.Name))
	}
	return fmt.Errorf("%d suppliers are named %q; pass the supplier id instead:\n%s",
		len(matches), guardrail.OneLine(ref), strings.Join(lines, "\n"))
}

// supplierNotFound is the 404 of a supplier ref that names no supplier of the organization.
func supplierNotFound(ref string) error {
	return &client.APIError{
		Status: http.StatusNotFound,
		Message: fmt.Sprintf("supplier %q not found in this organization; suppliers are the Otak relations of type SUPPLIER",
			guardrail.OneLine(ref)),
	}
}

// setSupplierID resolves supplier, given by --supplier, as ResolveSupplier does and sets its id in
// obj, replacing the supplierId it has; NoSupplier sets null. An empty supplier leaves obj as it is.
func setSupplierID(c *client.Client, obj map[string]json.RawMessage, supplier string) error {
	if strings.TrimSpace(supplier) == "" {
		return nil
	}
	if IsNoSupplier(supplier) {
		obj[supplierIDField] = jsonNull
		return nil
	}
	id, err := ResolveSupplier(c, "--supplier", supplier)
	if err != nil {
		return err
	}
	value, err := json.Marshal(id)
	if err != nil {
		return fmt.Errorf("failed to encode the supplier id: %w", err)
	}
	obj[supplierIDField] = value
	return nil
}

// withStoredSupplierID is raw, the detail of an asset as read, with supplierId set to the stored
// supplier's id, or null without one: the detail names the supplier as an object, while the update
// request takes the id, and the API replaces every field, so an update that does not change the
// supplier must send the stored one back.
func withStoredSupplierID(raw json.RawMessage, supplier *client.ComplianceAssetSupplier) (json.RawMessage, error) {
	values, err := storedValues("asset", raw)
	if err != nil {
		return nil, err
	}
	if _, ok := values[supplierIDField]; ok {
		return raw, nil
	}
	values[supplierIDField] = jsonNull
	if supplier != nil {
		id, err := json.Marshal(supplier.ID)
		if err != nil {
			return nil, fmt.Errorf("failed to encode the supplier id: %w", err)
		}
		values[supplierIDField] = id
	}
	merged, err := json.Marshal(values)
	if err != nil {
		return nil, fmt.Errorf("failed to encode the stored asset: %w", err)
	}
	return merged, nil
}

// storedSupplierID is the id of the asset's stored supplier, or nil without one.
func storedSupplierID(a client.ComplianceAsset) *string {
	if a.Supplier == nil {
		return nil
	}
	id := a.Supplier.ID
	return &id
}

// supplierName is the name of the asset's supplier, or "" without one.
func supplierName(a client.ComplianceAsset) string {
	if a.Supplier == nil {
		return ""
	}
	return a.Supplier.Name
}
