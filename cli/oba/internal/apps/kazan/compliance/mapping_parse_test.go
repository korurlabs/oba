package compliance

import (
	"reflect"
	"strings"
	"testing"
)

func TestParseMapping(t *testing.T) {
	rows, err := ParseMapping(strings.NewReader("\ufeffcontrol_key, iso_id ,confidence\nKCTL-01,A.8.5,high\n\n kctl-02 , a.5.16 ,\nKCTL-03,A.8.2\n"))
	if err != nil {
		t.Fatal(err)
	}
	want := []MappingRow{
		{Line: 2, ControlKey: "KCTL-01", ISOID: "A.8.5", Confidence: "high"},
		{Line: 4, ControlKey: "kctl-02", ISOID: "a.5.16"},
		{Line: 5, ControlKey: "KCTL-03", ISOID: "A.8.2"},
	}
	if !reflect.DeepEqual(rows, want) {
		t.Errorf("rows = %+v", rows)
	}
}

func TestParseMappingColumnsInAnyOrderWithoutConfidence(t *testing.T) {
	rows, err := ParseMapping(strings.NewReader("iso_id,control_key\nA.8.13,KCTL-51\n"))
	if err != nil || len(rows) != 1 || rows[0].ControlKey != "KCTL-51" || rows[0].ISOID != "A.8.13" {
		t.Fatalf("rows %+v err %v", rows, err)
	}
}

func TestParseMappingRefusesBadLayout(t *testing.T) {
	for name, tc := range map[string]struct{ in, want string }{
		"empty":          {"", "the mapping file is empty"},
		"no iso_id":      {"control_key,requirement\nKCTL-01,A.8.5\n", "the header has no column iso_id"},
		"no control_key": {"control,iso_id\nKCTL-01,A.8.5\n", "the header has no column control_key"},
		"twice":          {"control_key,iso_id,iso_id\n", "the header names column iso_id twice"},
		"bad quote":      {"control_key,iso_id\n\"KCTL-01,A.8.5\n", "failed to read the mapping file"},
	} {
		t.Run(name, func(t *testing.T) {
			_, err := ParseMapping(strings.NewReader(tc.in))
			if err == nil || !strings.Contains(err.Error(), tc.want) {
				t.Errorf("err = %v, want %q", err, tc.want)
			}
		})
	}
}
