package backup

import (
	"fmt"
	"io"
	"strconv"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/dates"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// NoAsset marks a source that follows no compliance asset, so that a reader scanning the list for
// gaps finds it at once.
const NoAsset = "NO ASSET"

// assetNotFound is the asset status of a source whose asset the organization no longer has.
const assetNotFound = "NOT FOUND"

// PrintSources writes the sources as a table, one row per source with its asset, or "No backup
// sources found." when there are none.
func PrintSources(out io.Writer, rows []SourceRow) error {
	if len(rows) == 0 {
		_, _ = fmt.Fprintln(out, "No backup sources found.")
		return nil
	}
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "NAME\tSYSTEM\tSTATUS\tASSET\tASSET TYPE\tASSET STATUS\tDISCOVERY\tID")
	for _, r := range rows {
		s := r.Source
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n", cell(s.Name), cell(s.System), cell(s.Status),
			assetCell(r), cell(assetType(r)), cell(assetStatus(r)), cell(assetDiscovery(r)), s.ID)
	}
	return w.Flush()
}

// PrintSource writes one source as labelled lines: its state, its asset, where it lives in Azure,
// its protection settings and its containers. A field the API left empty reads "-".
func PrintSource(out io.Writer, r SourceRow) {
	s := r.Source
	line := func(label, value string) {
		_, _ = fmt.Fprintf(out, "%-27s %s\n", label, value)
	}
	line("Name:", cell(s.Name))
	line("ID:", s.ID)
	line("System:", cell(s.System))
	line("Resource name:", cell(s.ResourceName))
	line("Status:", cell(s.Status))
	line("Status reason:", cell(s.StatusReason))
	line("Last error:", text(s.LastError))
	line("Last backup:", instant(s.LastBackupAt))
	line("Last synced:", instant(s.LastSyncedAt))
	line("Asset:", assetCell(r))
	if r.Asset != nil || r.AssetNotFound {
		line("Asset name:", assetName(r))
		line("Asset ID:", assetID(s))
		line("Asset type:", cell(assetType(r)))
		line("Asset status:", cell(assetStatus(r)))
		line("Asset discovery status:", cell(assetDiscovery(r)))
		if s.Asset != nil {
			line("Asset criticality:", cell(s.Asset.Criticality))
		}
	}
	line("Asset missing:", yesNo(s.AssetMissing))
	line("Connection:", text(s.ConnectionName))
	line("Connection ID:", text(s.ConnectionID))
	line("Subscription:", text(s.SubscriptionName))
	line("Subscription ID:", text(s.SubscriptionID))
	line("Resource group:", text(s.ResourceGroup))
	line("Resource ID:", text(s.ResourceID))
	line("Vault:", text(s.VaultName))
	line("Vault resource group:", text(s.VaultResourceGroup))
	line("Vault last error:", text(s.VaultLastError))
	line("Backup instance ID:", text(s.BackupInstanceID))
	line("Retention days:", number(s.RetentionDays))
	line("Schedule period:", text(s.SchedulePeriod))
	line("Schedule time (UTC):", text(s.ScheduleTime))
	line("Earliest restore:", instant(s.EarliestRestoreAt))
	line("Geo-redundant:", flag(s.GeoRedundant))
	line("Vault copy:", flag(s.VaultCopyEnabled))
	line("Auto-protect containers:", flag(s.AutoProtectContainers))
	line("Point-in-time restore days:", number(s.PointInTimeRestoreDays))
	line("Versioning:", flag(s.VersioningEnabled))
	line("Blob soft delete days:", number(s.BlobSoftDeleteDays))
	line("Container soft delete days:", number(s.ContainerSoftDeleteDays))
	line("Container count:", number(s.ContainerCount))
	if len(s.Containers) == 0 {
		line("Containers:", "-")
	} else {
		line("Containers:", "")
		for _, ct := range s.Containers {
			copied := ""
			if ct.InVaultCopy {
				copied = "  in vault copy"
			}
			_, _ = fmt.Fprintf(out, "  %s%s\n", guardrail.OneLine(ct.Name), copied)
		}
	}
	line("Created by ID:", text(s.CreatedByID))
	line("Created:", instant(s.CreatedAt))
	line("Updated:", instant(s.UpdatedAt))
}

// assetCell names the asset of a source: its key, or "(find)" with its name for a discovered asset
// not in scope yet, which has no key; NoAsset when the source follows none.
func assetCell(r SourceRow) string {
	s := r.Source
	if s.Asset == nil && r.Asset == nil && !r.AssetNotFound {
		return NoAsset
	}
	key, name := "", ""
	if s.Asset != nil {
		key, name = s.Asset.Key, s.Asset.Name
	}
	if r.Asset != nil {
		if key == "" {
			key = r.Asset.Key
		}
		if name == "" {
			name = r.Asset.Name
		}
	}
	if strings.TrimSpace(key) != "" {
		return guardrail.OneLine(key)
	}
	if strings.TrimSpace(name) != "" {
		return "(find) " + guardrail.OneLine(name)
	}
	return "(find) " + assetID(s)
}

func assetName(r SourceRow) string {
	if r.Source.Asset != nil && strings.TrimSpace(r.Source.Asset.Name) != "" {
		return guardrail.OneLine(r.Source.Asset.Name)
	}
	if r.Asset != nil {
		return cell(r.Asset.Name)
	}
	return "-"
}

func assetType(r SourceRow) string {
	if r.Asset == nil || r.Asset.ResourceType == nil {
		return ""
	}
	return *r.Asset.ResourceType
}

func assetStatus(r SourceRow) string {
	if r.AssetNotFound {
		return assetNotFound
	}
	if r.Asset == nil {
		return ""
	}
	return r.Asset.Status
}

func assetDiscovery(r SourceRow) string {
	if r.Asset == nil || r.Asset.DiscoveryStatus == nil {
		return ""
	}
	return *r.Asset.DiscoveryStatus
}

// cell is value on one line, or "-" when it is empty.
func cell(value string) string {
	if strings.TrimSpace(value) == "" {
		return "-"
	}
	return guardrail.OneLine(value)
}

func text(value *string) string {
	if value == nil {
		return "-"
	}
	return cell(*value)
}

func instant(value *string) string {
	if value == nil || *value == "" {
		return "-"
	}
	return dates.FormatInstant(*value)
}

func number(value *int) string {
	if value == nil {
		return "-"
	}
	return strconv.Itoa(*value)
}

func flag(value *bool) string {
	if value == nil {
		return "-"
	}
	return yesNo(*value)
}

func yesNo(value bool) string {
	if value {
		return "yes"
	}
	return "no"
}
