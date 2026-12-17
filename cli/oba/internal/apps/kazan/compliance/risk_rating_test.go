package compliance

import "testing"

// Every step of both scales has its name, and a value outside the scale stays a bare number
// rather than borrowing a name it does not have.
func TestRatingLabel(t *testing.T) {
	for _, tc := range []struct {
		scale string
		value int
		want  string
	}{
		{likelihoodScale, 1, "1 Rare"}, {likelihoodScale, 2, "2 Unlikely"}, {likelihoodScale, 3, "3 Possible"},
		{likelihoodScale, 4, "4 Likely"}, {likelihoodScale, 5, "5 Almost certain"},
		{impactScale, 1, "1 Negligible"}, {impactScale, 2, "2 Minor"}, {impactScale, 3, "3 Moderate"},
		{impactScale, 4, "4 Major"}, {impactScale, 5, "5 Severe"},
		{likelihoodScale, 0, "0"}, {impactScale, 6, "6"}, {"urgency", 3, "3"},
	} {
		if got := ratingLabel(tc.scale, tc.value); got != tc.want {
			t.Errorf("ratingLabel(%q, %d) = %q, want %q", tc.scale, tc.value, got, tc.want)
		}
	}
}
