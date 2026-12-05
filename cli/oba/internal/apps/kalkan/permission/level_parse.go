package permission

import (
	"fmt"
	"slices"
	"strings"

	"github.com/korurlabs/oba-cli/internal/dojo/client"
)

// ParseLevel returns the level value names, case ignored, so that a typo fails before any call
// instead of as a 400.
func ParseLevel(value string) (string, error) {
	level := strings.ToUpper(strings.TrimSpace(value))
	if level == "" {
		return "", fmt.Errorf("--level is required: use one of %s", levelChoices())
	}
	if !slices.Contains(client.KalkanLevels, level) {
		return "", fmt.Errorf("invalid level %q: use one of %s", strings.TrimSpace(value), levelChoices())
	}
	return level, nil
}

func levelChoices() string {
	return strings.ToLower(strings.Join(client.KalkanLevels, ", "))
}
