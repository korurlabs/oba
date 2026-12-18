package compliance

import (
	"errors"
	"fmt"
	"io"
	"strings"
	"text/tabwriter"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// maxReviewAssets is the most assets the API takes in one review.
const maxReviewAssets = 200

// AssetReview is the decision a review applies to every asset it names. Exactly one of InScope,
// LinkTo, Ignore and New is set. An asset taken in scope gets its key from the API and needs an
// owner and its C/I/A levels, the owner and levels it already has counting; Owner is the e-mail or
// the user id of that owner. A linked asset becomes part of the keyed asset LinkTo names; an ignored one keeps Ignore as the reason; New puts it back
// among the finds to review.
type AssetReview struct {
	InScope         bool
	Owner           string
	Confidentiality string
	Integrity       string
	Availability    string
	LinkTo          string
	Ignore          string
	IgnoreGiven     bool
	New             bool
}

// Check refuses a review without exactly one decision, with values that belong to another
// decision, or with an invalid level, before any call, and returns the body without its assets.
func (r AssetReview) Check() (client.ComplianceAssetReviewRequest, error) {
	var req client.ComplianceAssetReviewRequest
	var decisions []string
	if r.InScope {
		decisions = append(decisions, "--in-scope")
	}
	if strings.TrimSpace(r.LinkTo) != "" {
		decisions = append(decisions, "--link")
	}
	if r.IgnoreGiven {
		decisions = append(decisions, "--ignore")
	}
	if r.New {
		decisions = append(decisions, "--new")
	}
	if len(decisions) != 1 {
		if len(decisions) == 0 {
			return req, errors.New("give one of --in-scope, --link, --ignore or --new")
		}
		return req, fmt.Errorf("give only one of --in-scope, --link, --ignore or --new, not %s",
			strings.Join(decisions, " and "))
	}
	scopeValues := strings.TrimSpace(r.Owner + r.Confidentiality + r.Integrity + r.Availability)
	if !r.InScope && scopeValues != "" {
		return req, errors.New("--owner, --c, --i and --a go only with --in-scope")
	}
	switch {
	case r.InScope:
		req.DiscoveryStatus = "IN_SCOPE"
		levels := []struct {
			flag, raw string
			target    **string
		}{
			{"c", r.Confidentiality, &req.Confidentiality},
			{"i", r.Integrity, &req.Integrity},
			{"a", r.Availability, &req.Availability},
		}
		for _, l := range levels {
			if strings.TrimSpace(l.raw) == "" {
				continue
			}
			v, err := parseEnum("--"+l.flag, l.raw, CIALevels)
			if err != nil {
				return req, err
			}
			*l.target = &v
		}
	case r.IgnoreGiven:
		req.DiscoveryStatus = "IGNORED"
		req.ReviewNote = optionalTrimmed(r.Ignore)
		if req.ReviewNote == nil {
			return req, errors.New("--ignore needs the reason, such as --ignore \"test subscription\"")
		}
	case r.New:
		req.DiscoveryStatus = "NEW"
	default:
		req.DiscoveryStatus = "LINKED"
	}
	return req, nil
}

// LoadAssetReview checks the review and resolves its assets, the owner of assets taken in scope as
// ResolveOwner does and, for a link, the asset they become part of, each exactly; an asset named
// twice counts once. Every asset goes with the version just read, so a change made between this
// read and the review refuses it. The reads stay out of --json.
func LoadAssetReview(c *client.Client, args []string, r AssetReview) (client.ComplianceAssetReviewRequest,
	[]client.ComplianceAsset, error) {
	req, err := r.Check()
	if err != nil {
		return req, nil, err
	}
	if strings.TrimSpace(r.Owner) != "" {
		id, err := ResolveOwner(c, "--owner", r.Owner)
		if err != nil {
			return req, nil, err
		}
		req.OwnerID = &id
	}
	found, err := assets(c).resolveAll(args)
	if err != nil {
		return req, nil, err
	}
	if len(found) > maxReviewAssets {
		return req, nil, fmt.Errorf("a review takes at most %d assets, got %d", maxReviewAssets, len(found))
	}
	if req.DiscoveryStatus == "LINKED" {
		parent, err := ResolveAsset(c, r.LinkTo)
		if err != nil {
			return req, nil, err
		}
		req.PartOfAssetID = &parent.ID
	}
	req.Assets = make([]client.ComplianceAssetReviewItem, len(found))
	for i, a := range found {
		req.Assets[i] = client.ComplianceAssetReviewItem{AssetID: a.ID, Version: a.Version}
	}
	return req, found, nil
}

// ReviewAssets sends the review, all or nothing, and returns the assets as the API answers them.
// When one of them changed since it was read, the error names that asset.
func ReviewAssets(c *client.Client, req client.ComplianceAssetReviewRequest, found []client.ComplianceAsset) (
	[]client.ComplianceAsset, error) {
	reviewed, err := c.ReviewComplianceAssets(req)
	if err != nil {
		return nil, explainStale(err, staleAssetLabel(err, found))
	}
	return reviewed, nil
}

// staleAssetLabel names the asset the API's stale-version refusal points at through its assetId,
// or every asset of the review when the refusal names none of them.
func staleAssetLabel(err error, found []client.ComplianceAsset) string {
	var apiErr *client.APIError
	if errors.As(err, &apiErr) {
		id := strings.TrimSpace(apiErr.Fields["assetId"])
		for _, a := range found {
			if strings.EqualFold(a.ID, id) {
				return AssetLabel(a)
			}
		}
	}
	labels := make([]string, len(found))
	for i, a := range found {
		labels[i] = AssetLabel(a)
	}
	return strings.Join(labels, ", ")
}

// PrintReviewedAssets writes the reviewed assets with their review state and the key an asset
// taken in scope got.
func PrintReviewedAssets(out io.Writer, reviewed []client.ComplianceAsset) error {
	w := tabwriter.NewWriter(out, 0, 0, 2, ' ', 0)
	_, _ = fmt.Fprintln(w, "KEY\tNAME\tREVIEW\tPART OF\tID")
	for _, a := range reviewed {
		_, _ = fmt.Fprintf(w, "%s\t%s\t%s\t%s\t%s\n", cell(a.Key), guardrail.OneLine(a.Name),
			cell(deref(a.DiscoveryStatus)), partOfCell(a.PartOf), a.ID)
	}
	return w.Flush()
}
