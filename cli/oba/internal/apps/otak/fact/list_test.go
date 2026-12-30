package fact

import "testing"

func TestListQueryCheckAccepts(t *testing.T) {
	today := 0
	for _, q := range []ListQuery{{}, {EndsWithinDays: &today}} {
		if err := q.Check(); err != nil {
			t.Errorf("Check(%+v) = %v", q, err)
		}
	}
}

func TestListRefusesAWrongFilterWithoutACall(t *testing.T) {
	below, above := -1, 366
	for _, tt := range []struct {
		name, want string
		query      ListQuery
	}{
		{"unknown status", `unknown status "rejected"; allowed: PROPOSED, APPROVED, RETIRED`, ListQuery{Status: " rejected "}},
		{"days below 0", "--ends-within-days must be between 0 and 365, got -1", ListQuery{EndsWithinDays: &below}},
		{"days above 365", "--ends-within-days must be between 0 and 365, got 366", ListQuery{EndsWithinDays: &above}},
		{"status is checked first", `unknown status "rejected"; allowed: PROPOSED, APPROVED, RETIRED`,
			ListQuery{Status: "rejected", EndsWithinDays: &above}},
	} {
		t.Run(tt.name, func(t *testing.T) {
			api, c := newAPI(t)
			if _, err := List(c, tt.query); err == nil || err.Error() != tt.want {
				t.Errorf("List = %v, want %q", err, tt.want)
			}
			assertCalls(t, api)
		})
	}
}
