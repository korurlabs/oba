package statusline

import (
	"os"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/machine/machinetest"
)

// TestMain runs the tests as on a laptop, also inside a cloud session; a test of a cloud run says
// so itself.
func TestMain(m *testing.M) {
	os.Exit(machinetest.AsLaptop(m.Run))
}
