package compliance

import (
	"errors"
	"fmt"
	"io"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// GetSettings reads the compliance settings of the organization.
func GetSettings(c *client.Client) (client.ComplianceSettings, error) {
	return c.GetComplianceSettings()
}

// SettingsInput is what settings set changes: a nil prefix is not changed.
type SettingsInput struct {
	Control, Risk, Asset, Evidence *string
}

var errNoSetting = errors.New("name at least one of --prefix, --risk-key-prefix, --asset-key-prefix and --evidence-key-prefix")

// Check refuses an input with no prefix, or a prefix the API would refuse, before any call. A
// prefix is sent as given, never upper-cased.
func (in SettingsInput) Check() error {
	if in.Control == nil && in.Risk == nil && in.Asset == nil && in.Evidence == nil {
		return errNoSetting
	}
	for _, p := range []struct {
		flag, example string
		value         *string
	}{
		{"--prefix", "KCTL", in.Control}, {"--risk-key-prefix", "RSK", in.Risk},
		{"--asset-key-prefix", "BM", in.Asset}, {"--evidence-key-prefix", "BW", in.Evidence},
	} {
		if p.value == nil {
			continue
		}
		if strings.TrimSpace(*p.value) == "" {
			return fmt.Errorf("%s cannot be empty, such as %s", p.flag, p.example)
		}
		if _, err := ParsePrefix(*p.value); err != nil {
			return fmt.Errorf("%s: %w", p.flag, err)
		}
	}
	return nil
}

// UpdateSettings checks in and sends the prefixes it names. The API needs the control prefix in
// every update, so without --prefix the saved one is read first and sent unchanged.
func UpdateSettings(c *client.Client, in SettingsInput) (client.ComplianceSettings, error) {
	if err := in.Check(); err != nil {
		return client.ComplianceSettings{}, err
	}
	trim := func(p *string) *string {
		if p == nil {
			return nil
		}
		v := strings.TrimSpace(*p)
		return &v
	}
	var req client.ComplianceSettingsUpdate
	req.RiskKeyPrefix, req.AssetKeyPrefix, req.EvidenceKeyPrefix = trim(in.Risk), trim(in.Asset), trim(in.Evidence)
	if in.Control != nil {
		req.ControlKeyPrefix = strings.TrimSpace(*in.Control)
	} else {
		current, err := c.Unrecorded().GetComplianceSettings()
		if err != nil {
			return client.ComplianceSettings{}, err
		}
		req.ControlKeyPrefix = current.ControlKeyPrefix
	}
	return c.UpdateComplianceSettings(req)
}

// PrintSettings writes the prefix of each kind of key with the keys it hands out.
func PrintSettings(out io.Writer, s client.ComplianceSettings) {
	for _, p := range []struct{ label, prefix string }{
		{"Control key prefix:", s.ControlKeyPrefix}, {"Risk key prefix:", s.RiskKeyPrefix},
		{"Asset key prefix:", s.AssetKeyPrefix}, {"Evidence key prefix:", s.EvidenceKeyPrefix},
	} {
		line := orDash(&p.prefix)
		if p.prefix != "" {
			prefix := guardrail.OneLine(p.prefix)
			line = fmt.Sprintf("%s (%s-01, %s-02, ...)", prefix, prefix, prefix)
		}
		_, _ = fmt.Fprintf(out, "%-20s %s\n", p.label, line)
	}
}
