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

// AssetLabel names an asset in command output with its key, its name and its id.
func AssetLabel(a client.ComplianceAsset) string {
	return fmt.Sprintf("%s %q (%s)", guardrail.OneLine(a.Key), guardrail.OneLine(a.Name), a.ID)
}

func assets(c *client.Client) keyed[client.ComplianceAsset] {
	return keyed[client.ComplianceAsset]{
		kind: "asset", code: client.CodeComplianceAssetNotFound, example: "KAST-03", list: c.Unrecorded().ListComplianceAssets,
		id:    func(a client.ComplianceAsset) string { return a.ID },
		key:   func(a client.ComplianceAsset) string { return a.Key },
		label: AssetLabel,
	}
}

// ResolveAsset finds the asset arg names: a key, such as KAST-03, through the exact key filter of the
// asset list, or an id. The read stays out of --json.
func ResolveAsset(c *client.Client, arg string) (client.ComplianceAsset, error) {
	return assets(c).resolve(arg)
}

// AssetFilter is what asset list narrows the inventory to; an empty field filters nothing.
type AssetFilter struct {
	Search          string
	Key             string
	Category        string
	Status          string
	SortBy, SortDir string
}

// Query checks the filter before any call and returns the API's query for it.
func (f AssetFilter) Query() (client.ComplianceListQuery, error) {
	q := client.ComplianceListQuery{Filters: map[string]string{}}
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

// ListAssets reads the assets that match q.
func ListAssets(c *client.Client, q client.ComplianceListQuery) ([]client.ComplianceAsset, error) {
	return c.ListComplianceAssets(q)
}

// PrintAssets writes the assets as a table, or "No assets found." when there are none.
func PrintAssets(out io.Writer, list []client.ComplianceAsset) error {
	if len(list) == 0 {
		_, _ = fmt.Fprintln(out, "No assets found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tNAME\tCATEGORY\tOWNER\tC\tI\tA\tCRITICALITY\tSTATUS")
	for _, a := range list {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n", guardrail.OneLine(a.Key), guardrail.OneLine(a.Name),
			guardrail.OneLine(a.Category), guardrail.OneLine(a.OwnerRole), guardrail.OneLine(a.Confidentiality),
			guardrail.OneLine(a.Integrity), guardrail.OneLine(a.Availability), guardrail.OneLine(a.Criticality),
			guardrail.OneLine(a.Status))
	}
	return w.Flush()
}

// PrintAsset writes one asset as labelled lines with its risks and the controls that protect it.
func PrintAsset(out io.Writer, a client.ComplianceAsset) {
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-16s %s\n", label, value)
	}
	line("Key:", guardrail.OneLine(a.Key))
	line("Name:", guardrail.OneLine(a.Name))
	line("ID:", a.ID)
	line("Category:", guardrail.OneLine(a.Category))
	line("Owner:", guardrail.OneLine(a.OwnerRole))
	line("Location:", orDash(a.Location))
	line("Confidentiality:", guardrail.OneLine(a.Confidentiality))
	line("Integrity:", guardrail.OneLine(a.Integrity))
	line("Availability:", guardrail.OneLine(a.Availability))
	line("Criticality:", guardrail.OneLine(a.Criticality))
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
	if a.UpdatedAt != "" {
		line("Updated:", dates.FormatInstant(a.UpdatedAt))
	}
}

// AssetInput is an asset as one row of an asset import file gives it. Name, Category, OwnerRole
// and the three C/I/A values are required. Status is ACTIVE unless given; a RETIRED asset needs
// RetirementReason.
type AssetInput struct {
	Name             string
	Category         string
	OwnerRole        string
	Location         string
	Confidentiality  string
	Integrity        string
	Availability     string
	Description      string
	Status           string
	RetirementReason string
}

// Request builds the API body and refuses a missing or invalid value, before any call, naming the
// file's column. Enum values are read with case ignored and "-" or a space read as "_".
func (in AssetInput) Request() (client.ComplianceAssetRequest, error) {
	var problems []string
	req := client.ComplianceAssetRequest{
		Name:             strings.TrimSpace(in.Name),
		OwnerRole:        strings.TrimSpace(in.OwnerRole),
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
	if err := checkRequiredText("owner_role", req.OwnerRole, maxOwnerRoleLength); err != nil {
		problems = append(problems, err.Error())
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
		Name: a.Name, Category: a.Category, OwnerRole: a.OwnerRole, Location: a.Location,
		Confidentiality: a.Confidentiality, Integrity: a.Integrity, Availability: a.Availability,
		Description: a.Description, Status: a.Status, RetirementReason: a.RetirementReason,
	}
}

// DeleteAsset deletes asset a, found with ResolveAsset.
func DeleteAsset(c *client.Client, a client.ComplianceAsset) error {
	return c.DeleteComplianceAsset(a.ID)
}
