package machinetest

import (
	"os"
	"testing"

	"github.com/korurlabs/oba-cli/internal/apps/skills/machine"
	"github.com/korurlabs/oba-cli/internal/apps/skills/machine/internal/cloudmarker"
)

func TestAsLaptop_hidesTheVariableAndTheMarkerOfACloudSessionAndPutsThemBack(t *testing.T) {
	// A cloud session as the tests meet it: the variable set and a marker present.
	marker := Cloud(t, "0.7.0\n")
	t.Setenv(machine.EnvRemote, "true")
	if !machine.Cloud() {
		t.Fatal("Cloud() = false in the simulated cloud session")
	}

	code := AsLaptop(func() int {
		if machine.Cloud() {
			t.Error("Cloud() = true inside AsLaptop")
		}
		if value, set := os.LookupEnv(machine.EnvRemote); set {
			t.Errorf("%s = %q inside AsLaptop, want it unset", machine.EnvRemote, value)
		}
		return 3
	})

	if code != 3 {
		t.Fatalf("AsLaptop returned %d, want the exit code of run", code)
	}
	if got := os.Getenv(machine.EnvRemote); got != "true" {
		t.Errorf("%s = %q after AsLaptop, want it put back", machine.EnvRemote, got)
	}
	if got := cloudmarker.Path(); got != marker {
		t.Errorf("the marker path is %s after AsLaptop, want %s put back", got, marker)
	}
}

func TestCloud_turnsCloudModeOnByTheMarkerAlone(t *testing.T) {
	AsLaptop(func() int {
		t.Run("cloud", func(t *testing.T) {
			Cloud(t, "0.7.0\nskills_host=skills.example.com\n")
			if !machine.Cloud() {
				t.Fatal("Cloud() = false with a marker and no variable")
			}
			if got := machine.APIURL(); got != "https://skills.example.com" {
				t.Fatalf("APIURL() = %q, want the host of the marker", got)
			}
		})
		if machine.Cloud() {
			t.Error("Cloud() = true after the test that wrote the marker")
		}
		return 0
	})
}
