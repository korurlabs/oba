package compliance

import (
	"fmt"
	"io"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
	"github.com/korurlabs/oba-cli/internal/dojo/guardrail"
)

// GetSettings reads the compliance settings of the organization.
func GetSettings(c *client.Client) (client.ComplianceSettings, error) {
	return c.GetComplianceSettings()
}

// SetPrefix checks prefix as the API does and makes it the prefix of new control keys. Existing
// controls keep their keys.
func SetPrefix(c *client.Client, prefix string) (client.ComplianceSettings, error) {
	parsed, err := ParsePrefix(prefix)
	if err != nil {
		return client.ComplianceSettings{}, err
	}
	return c.UpdateComplianceSettings(client.ComplianceSettings{ControlKeyPrefix: parsed})
}

// PrintSettings writes the settings as labelled lines.
func PrintSettings(out io.Writer, s client.ComplianceSettings) {
	_, _ = fmt.Fprintf(out, "%-19s %s\n", "Control key prefix:", orDash(&s.ControlKeyPrefix))
	if s.ControlKeyPrefix != "" {
		_, _ = fmt.Fprintf(out, "%-19s %s-01, %s-02, ...\n", "New keys:",
			guardrail.OneLine(s.ControlKeyPrefix), guardrail.OneLine(s.ControlKeyPrefix))
	}
}
