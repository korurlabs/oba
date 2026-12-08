package compliance

import (
	"errors"
	"fmt"
	"io"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// GetSettings reads the key prefixes of the organization, of every kind of key.
func GetSettings(c *client.Client) ([]client.KeyPrefix, error) {
	return c.ListKeyPrefixes()
}

// SettingsInput is what settings set changes: a nil prefix is not changed.
type SettingsInput struct {
	Control, Risk, Asset, Evidence, Policy *string
}

var errNoSetting = errors.New("name at least one of --prefix, --risk-key-prefix, --asset-key-prefix, " +
	"--evidence-key-prefix and --policy-key-prefix")

// Check refuses an input with no prefix, or a prefix the API would refuse, before any call. A
// prefix is sent as given, never upper-cased.
func (in SettingsInput) Check() error {
	if in.Control == nil && in.Risk == nil && in.Asset == nil && in.Evidence == nil && in.Policy == nil {
		return errNoSetting
	}
	for _, p := range []struct {
		flag, example string
		value         *string
	}{
		{"--prefix", "KCTL", in.Control}, {"--risk-key-prefix", "RSK", in.Risk},
		{"--asset-key-prefix", "BM", in.Asset}, {"--evidence-key-prefix", "BW", in.Evidence},
		{"--policy-key-prefix", "POL", in.Policy},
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

// UpdateSettings checks in and sends only the prefixes it names; the API keeps the others.
func UpdateSettings(c *client.Client, in SettingsInput) ([]client.KeyPrefix, error) {
	if err := in.Check(); err != nil {
		return nil, err
	}
	var prefixes []client.KeyPrefix
	for _, p := range []struct {
		kind  string
		value *string
	}{
		{client.KeyKindControl, in.Control}, {client.KeyKindRisk, in.Risk}, {client.KeyKindAsset, in.Asset},
		{client.KeyKindEvidence, in.Evidence}, {client.KeyKindPolicy, in.Policy},
	} {
		if p.value != nil {
			prefixes = append(prefixes, client.KeyPrefix{Kind: p.kind, Prefix: strings.TrimSpace(*p.value)})
		}
	}
	return c.UpdateKeyPrefixes(prefixes)
}

// PrintSettings writes the prefix of each compliance kind of key with the keys it hands out.
func PrintSettings(out io.Writer, prefixes []client.KeyPrefix) {
	for _, p := range []struct{ label, prefix string }{
		{"Control key prefix:", client.KeyPrefixOf(prefixes, client.KeyKindControl)},
		{"Risk key prefix:", client.KeyPrefixOf(prefixes, client.KeyKindRisk)},
		{"Asset key prefix:", client.KeyPrefixOf(prefixes, client.KeyKindAsset)},
		{"Evidence key prefix:", client.KeyPrefixOf(prefixes, client.KeyKindEvidence)},
		{"Policy key prefix:", client.KeyPrefixOf(prefixes, client.KeyKindPolicy)},
	} {
		line := orDash(&p.prefix)
		if p.prefix != "" {
			prefix := guardrail.OneLine(p.prefix)
			line = fmt.Sprintf("%s (%s-01, %s-02, ...)", prefix, prefix, prefix)
		}
		_, _ = fmt.Fprintf(out, "%-20s %s\n", p.label, line)
	}
}
