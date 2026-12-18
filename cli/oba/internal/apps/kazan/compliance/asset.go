package compliance

import (
	"errors"
	"fmt"
	"io"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// AssetLabel names an asset in command output with its key, its name and its id. A discovered
// asset that is not in scope has no key yet, so its label starts with the name.
func AssetLabel(a client.ComplianceAsset) string {
	return Label(a.Key, a.Name, a.ID)
}

func assets(c *client.Client) keyed[client.ComplianceAsset] {
	lookup := c.Unrecorded()
	return keyed[client.ComplianceAsset]{
		kind: "asset", code: client.CodeComplianceAssetNotFound, example: "KAST-03",
		find: func(key string) ([]client.ComplianceAsset, error) {
			page, err := lookup.ListComplianceAssets(keyQuery(key))
			return page.Assets, err
		},
		get:         lookup.GetComplianceAsset,
		rowIsDetail: true,
		id:          func(a client.ComplianceAsset) string { return a.ID },
		key:         func(a client.ComplianceAsset) string { return a.Key },
		label:       AssetLabel,
	}
}

// ResolveAsset reads the asset arg names: a key, such as KAST-03, through the exact key filter of
// the asset list, or an id, read directly; a discovered asset that is not in scope has no key yet
// and is named by its id. The read stays out of --json.
func ResolveAsset(c *client.Client, arg string) (client.ComplianceAsset, error) {
	return assets(c).resolve(arg)
}

// The values of the discovery filters of the asset list, in the API's declaration order.
var (
	AssetSources           = []string{"MANUAL", "AZURE", "GITHUB"}
	AssetDiscoveryStatuses = []string{"NEW", "IN_SCOPE", "LINKED", "IGNORED"}
	AssetResourceTypes     = []string{"AZURE_SUBSCRIPTION", "AZURE_AKS_CLUSTER", "AZURE_CONTAINER_REGISTRY",
		"AZURE_KEY_VAULT", "AZURE_POSTGRESQL_SERVER", "AZURE_STORAGE_ACCOUNT", "GITHUB_ORGANIZATION",
		"GITHUB_REPOSITORY"}
)

// maxExternalIDLength is the longest provider id the API stores, such as a long Azure resource id.
const maxExternalIDLength = 1024

// The paging of the asset list: page counts from 1, and a page holds at most
// client.ComplianceAssetPageSize assets.
const (
	DefaultAssetPage   = 1
	DefaultAssetAmount = 25
)

// AssetFilter is what asset list narrows the inventory to, and the page it reads; an empty field
// filters nothing.
type AssetFilter struct {
	Search          string
	Key             string
	Category        string
	Status          string
	Source          string
	DiscoveryStatus string
	ResourceType    string
	// Inventory keeps only the inventory: assets made by hand and finds reviewed in scope.
	Inventory bool
	// Missing keeps only the finds the last complete sync of their source no longer returned.
	Missing bool
	// PartOf names the keyed asset whose linked finds are listed, by key or id.
	PartOf string
	// ExternalID is a provider id, such as an Azure resource id, matched exactly with case ignored.
	ExternalID string
	// Owner is the e-mail or the user id of the assets' owner, resolved to the user id the API
	// filters by.
	Owner string
	// Supplier is the id or the name of the assets' Otak supplier, resolved to its id, or
	// NoSupplier for the assets without one.
	Supplier        string
	SortBy, SortDir string
	Page, Amount    int
}

// Query checks the filter and the paging and returns the API's query for it, with the owner
// resolved to a user id as ResolveOwner does, the supplier as ResolveSupplier does and the asset of
// PartOf resolved exactly to its id. The resolving reads stay out of --json.
func (f AssetFilter) Query(c *client.Client) (client.ComplianceListQuery, error) {
	q, err := f.query()
	if err != nil {
		return q, err
	}
	if strings.TrimSpace(f.Owner) != "" {
		id, err := ResolveOwner(c, "--owner", f.Owner)
		if err != nil {
			return q, err
		}
		q.Filters["ownerId"] = id
	}
	switch {
	case IsNoSupplier(f.Supplier):
		q.Filters["hasSupplier"] = "false"
	case strings.TrimSpace(f.Supplier) != "":
		id, err := ResolveSupplier(c, "--supplier", f.Supplier)
		if err != nil {
			return q, err
		}
		q.Filters["supplierId"] = id
	}
	if strings.TrimSpace(f.PartOf) != "" {
		parent, err := ResolveAsset(c, f.PartOf)
		if err != nil {
			return q, err
		}
		q.Filters["partOfAssetId"] = parent.ID
	}
	return q, nil
}

// query checks every filter but PartOf and the paging before any call.
func (f AssetFilter) query() (client.ComplianceListQuery, error) {
	q := client.ComplianceListQuery{Filters: map[string]string{}, Page: f.Page, Amount: f.Amount}
	if f.Page < 1 {
		return q, fmt.Errorf("--page must be 1 or more, got %d", f.Page)
	}
	if f.Amount < 1 || f.Amount > client.ComplianceAssetPageSize {
		return q, fmt.Errorf("--amount must be from 1 to %d, got %d", client.ComplianceAssetPageSize, f.Amount)
	}
	if err := searchFilter(q.Filters, f.Search); err != nil {
		return q, err
	}
	key, err := ParseKey(f.Key)
	if err != nil {
		return q, err
	}
	q.Filters["key"] = key
	if err := enumFilter(q.Filters, "category", f.Category, AssetCategories); err != nil {
		return q, err
	}
	if err := enumFilter(q.Filters, "status", f.Status, AssetStatuses); err != nil {
		return q, err
	}
	if err := enumFilter(q.Filters, "source", f.Source, AssetSources); err != nil {
		return q, err
	}
	if err := enumFilter(q.Filters, "discoveryStatus", f.DiscoveryStatus, AssetDiscoveryStatuses); err != nil {
		return q, err
	}
	if err := enumFilter(q.Filters, "resourceType", f.ResourceType, AssetResourceTypes); err != nil {
		return q, err
	}
	if f.Inventory {
		q.Filters["inventory"] = "true"
	}
	if f.Missing {
		q.Filters["missing"] = "true"
	}
	externalID := strings.TrimSpace(f.ExternalID)
	if err := checkLength("--external-id", externalID, maxExternalIDLength); err != nil {
		return q, err
	}
	q.Filters["externalId"] = externalID
	q.SortBy, q.SortDirection, err = ParseSort(f.SortBy, f.SortDir, AssetSortFields)
	return q, err
}

// searchFilter sets the search filter after checking its length.
func searchFilter(filters map[string]string, search string) error {
	search = strings.TrimSpace(search)
	if err := checkLength("--search", search, maxSearchLen); err != nil {
		return err
	}
	filters["search"] = search
	return nil
}

// enumFilter sets filter name to the value of raw among values; empty sets nothing.
func enumFilter(filters map[string]string, name, raw string, values []string) error {
	if strings.TrimSpace(raw) == "" {
		return nil
	}
	v, err := parseEnum(name, raw, values)
	if err != nil {
		return err
	}
	filters[name] = v
	return nil
}

// ListAssets reads the page of the assets that match q.
func ListAssets(c *client.Client, q client.ComplianceListQuery) (client.ComplianceAssetPage, error) {
	return c.ListComplianceAssets(q)
}

// PrintAssets writes the page of assets as a table, or "No assets found." when there are none, and
// a footer when there are more pages. OWNER is the owner's name. A discovered asset not in scope
// yet has no key, owner, C/I/A or criticality, shown as "-"; its source and review state follow
// the status, then whether it is missing at its provider, the asset it is part of and its own
// parts.
func PrintAssets(out io.Writer, page client.ComplianceAssetPage) error {
	if len(page.Assets) == 0 {
		_, _ = fmt.Fprintln(out, "No assets found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tNAME\tCATEGORY\tOWNER\tC\tI\tA\tCRITICALITY\tSTATUS\tSOURCE\tREVIEW\tMISSING\tPART OF\tPARTS\tID")
	for _, a := range page.Assets {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n", cell(a.Key),
			guardrail.OneLine(a.Name), cell(a.Category), cell(ownerName(a.Owner)), cell(a.Confidentiality), cell(a.Integrity),
			cell(a.Availability), cell(a.Criticality), cell(a.Status), cell(a.Source), cell(deref(a.DiscoveryStatus)),
			missingCell(a.Missing), partOfCell(a.PartOf), cell(partsText(a)), a.ID)
	}
	if err := w.Flush(); err != nil {
		return err
	}
	p := page.Pagination
	if p.TotalPages > 1 {
		_, _ = fmt.Fprintf(out, "\nPage %d of %d (%d assets). Use --page for more.\n", p.CurrentPage, p.TotalPages, p.TotalElements)
	}
	return nil
}

// missingCell marks a find its provider no longer returns.
func missingCell(missing bool) string {
	if missing {
		return "yes"
	}
	return "-"
}

// partOfCell is the key of the asset a linked find is part of, or "-".
func partOfCell(parent *client.ComplianceAssetSummary) string {
	if parent == nil {
		return "-"
	}
	return cell(parent.Key)
}

// partsText counts the linked finds that are part of a, such as "3 (1 missing)", or "" for none.
func partsText(a client.ComplianceAsset) string {
	if a.PartCount == 0 {
		return ""
	}
	if a.MissingPartCount == 0 {
		return fmt.Sprintf("%d", a.PartCount)
	}
	return fmt.Sprintf("%d (%d missing)", a.PartCount, a.MissingPartCount)
}

// cell is value on one line for a table cell, or "-" when it is empty.
func cell(value string) string {
	if strings.TrimSpace(value) == "" {
		return "-"
	}
	return guardrail.OneLine(value)
}

// PrintAsset writes one asset as labelled lines with its owner and the owner's positions, its
// supplier, its risks and the controls that protect it.
func PrintAsset(out io.Writer, a client.ComplianceAsset) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-16s %s\n", label, value)
	}
	line("Key:", cell(a.Key))
	line("Name:", guardrail.OneLine(a.Name))
	line("ID:", a.ID)
	line("Category:", cell(a.Category))
	line("Owner:", cell(ownerName(a.Owner)))
	line("Position:", cell(ownerPositions(a.OwnerPositions)))
	line("Supplier:", cell(supplierName(a)))
	line("Location:", orDash(a.Location))
	line("Confidentiality:", cell(a.Confidentiality))
	line("Integrity:", cell(a.Integrity))
	line("Availability:", cell(a.Availability))
	line("Criticality:", cell(a.Criticality))
	status := guardrail.OneLine(a.Status)
	if a.RetirementReason != nil && *a.RetirementReason != "" {
		status += " (" + guardrail.OneLine(*a.RetirementReason) + ")"
	}
	line("Status:", status)
	if a.Description != nil && *a.Description != "" {
		line("Description:", guardrail.OneLine(*a.Description))
	}
	if len(a.Risks) == 0 {
		line("Risks:", "-")
	} else {
		line("Risks:", "")
		for _, r := range a.Risks {
			_, _ = fmt.Fprintf(out, "  %s  %s  %s\n", guardrail.OneLine(r.Key), guardrail.OneLine(r.Level), guardrail.OneLine(r.Title))
		}
	}
	if len(a.Controls) == 0 {
		line("Controls:", "-")
	} else {
		line("Controls:", "")
		for _, ct := range a.Controls {
			_, _ = fmt.Fprintf(out, "  %s  %s  %s\n", guardrail.OneLine(ct.Key), guardrail.OneLine(ct.Outcome), guardrail.OneLine(ct.Name))
		}
	}
	if parts := partsText(a); parts != "" {
		line("Parts:", parts)
	}
	if a.Source != "" && a.Source != "MANUAL" {
		line("Source:", guardrail.OneLine(a.Source)+" "+orDash(a.ResourceType))
		line("Resource:", orDash(a.ResourceName))
		line("External ID:", orDash(a.ExternalID))
		line("Review:", orDash(a.DiscoveryStatus))
		if a.Missing {
			line("Missing:", "yes, the last complete sync of its source no longer returned it")
		}
		if a.PartOf != nil {
			line("Part of:", Label(a.PartOf.Key, a.PartOf.Name, a.PartOf.ID))
		}
		if a.ReviewNote != nil && *a.ReviewNote != "" {
			line("Review note:", guardrail.OneLine(*a.ReviewNote))
		}
		if a.LastSeenAt != nil {
			line("Last seen:", dates.FormatInstant(*a.LastSeenAt))
		}
	}
	line("Version:", fmt.Sprintf("%d", a.Version))
	if a.UpdatedAt != "" {
		line("Updated:", dates.FormatInstant(a.UpdatedAt))
	}
}

// AssetInput is an asset as one row of an asset import file gives it. Name, Category, Owner (the
// e-mail or the user id of the user who owns the asset) and the three C/I/A values are required.
// Status is ACTIVE unless given; a RETIRED asset needs RetirementReason.
type AssetInput struct {
	Name             string
	Category         string
	Owner            string
	Location         string
	Confidentiality  string
	Integrity        string
	Availability     string
	Description      string
	Status           string
	RetirementReason string
}

// Request builds the API body without the owner's user id, which the caller resolves, and refuses
// a missing or invalid value, before any call, naming the file's column. Enum values are read with case ignored and "-" or a space read as "_".
func (in AssetInput) Request() (client.ComplianceAssetRequest, error) {
	var problems []string
	req := client.ComplianceAssetRequest{
		Name:             strings.TrimSpace(in.Name),
		Location:         optionalTrimmed(in.Location),
		Description:      optionalTrimmed(in.Description),
		RetirementReason: optionalTrimmed(in.RetirementReason),
	}
	enum := func(column, raw string, values []string) string {
		if strings.TrimSpace(raw) == "" {
			problems = append(problems, column+" is required")
			return ""
		}
		v, err := parseEnum(column, raw, values)
		if err != nil {
			problems = append(problems, err.Error())
		}
		return v
	}
	if err := checkRequiredText("name", req.Name, maxNameLength); err != nil {
		problems = append(problems, err.Error())
	}
	req.Category = enum("category", in.Category, AssetCategories)
	if strings.TrimSpace(in.Owner) == "" {
		problems = append(problems, "owner is required: the e-mail or the user id of the asset's owner")
	}
	req.Confidentiality = enum("confidentiality", in.Confidentiality, CIALevels)
	req.Integrity = enum("integrity", in.Integrity, CIALevels)
	req.Availability = enum("availability", in.Availability, CIALevels)
	status := in.Status
	if strings.TrimSpace(status) == "" {
		status = "ACTIVE"
	}
	req.Status = enum("status", status, AssetStatuses)
	if err := checkLength("location", deref(req.Location), maxLocationLength); err != nil {
		problems = append(problems, err.Error())
	}
	if err := checkLength("description", deref(req.Description), maxDescriptionLength); err != nil {
		problems = append(problems, err.Error())
	}
	if err := checkLength("retirement_reason", deref(req.RetirementReason), maxRetirementReasonLength); err != nil {
		problems = append(problems, err.Error())
	}
	switch {
	case req.Status == "RETIRED" && req.RetirementReason == nil:
		problems = append(problems, "retirement_reason is required for a RETIRED asset")
	case req.Status == "ACTIVE" && req.RetirementReason != nil:
		problems = append(problems, "retirement_reason is only for a RETIRED asset")
	}
	if len(problems) > 0 {
		return client.ComplianceAssetRequest{}, errors.New(strings.Join(problems, "; "))
	}
	return req, nil
}

// assetRequest is the stored asset as the API body, as it is: what an import compares the file
// with.
func assetRequest(a client.ComplianceAsset) client.ComplianceAssetRequest {
	return client.ComplianceAssetRequest{
		Name: a.Name, Category: a.Category, OwnerID: a.Owner.ID, Location: a.Location,
		Confidentiality: a.Confidentiality, Integrity: a.Integrity, Availability: a.Availability,
		Description: a.Description, Status: a.Status, RetirementReason: a.RetirementReason,
		SupplierID: storedSupplierID(a),
	}
}

// DeleteAsset deletes asset a, found with ResolveAsset.
func DeleteAsset(c *client.Client, a client.ComplianceAsset) error {
	return c.DeleteComplianceAsset(a.ID)
}
