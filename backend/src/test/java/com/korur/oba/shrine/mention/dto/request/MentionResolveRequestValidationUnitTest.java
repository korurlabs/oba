package com.korur.oba.shrine.mention.dto.request;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Pins the shape a mention resolve request must have: between one and one hundred items, none of them empty, each
 * with a type and an id.
 *
 * Bigger picture:
 * The bound on the items keeps one request from asking for an unbounded number of lookups, and it is enforced on
 * {@link MentionResolveRequest} only. Each refusal is checked by field and message, because both tell the caller
 * what to correct.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@DisplayName("Shape of a mention resolve request")
class MentionResolveRequestValidationUnitTest {

    // Builds the validator once for the class.
    private static ValidatorFactory factory;

    // Checks the request the way a controller's @Valid does.
    private static Validator validator;

    @BeforeAll
    static void startValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void stopValidator() {
        factory.close();
    }

    private static MentionResolveRequest aRequestWithItemCount(int count) {
        List<MentionKeyRequest> items = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            items.add(new MentionKeyRequest(MentionEntityType.TICKET, UUID.randomUUID()));
        }
        return new MentionResolveRequest(items);
    }

    private static MentionResolveRequest aRequestWithOnly(MentionKeyRequest item) {
        List<MentionKeyRequest> items = new ArrayList<>();
        items.add(item);
        return new MentionResolveRequest(items);
    }

    // Lists every refusal as "field: message", so a test sees both and any refusal it did not expect.
    private static List<String> findRefusals(MentionResolveRequest request) {
        Set<ConstraintViolation<MentionResolveRequest>> violations = validator.validate(request);
        List<String> refusals = new ArrayList<>();
        for (ConstraintViolation<MentionResolveRequest> violation : violations) {
            refusals.add(violation.getPropertyPath() + ": " + violation.getMessage());
        }
        return refusals;
    }

    @Test
    @DisplayName("A request with one item is accepted")
    void oneItem_isAccepted() {
        // Arrange: the smallest request allowed.
        MentionResolveRequest request = aRequestWithItemCount(1);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: nothing is refused.
        assertThat(refusals).isEmpty();
    }

    @Test
    @DisplayName("A request with one hundred items is accepted")
    void oneHundredItems_isAccepted() {
        // Arrange: the largest request allowed.
        MentionResolveRequest request = aRequestWithItemCount(100);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: nothing is refused.
        assertThat(refusals).isEmpty();
    }

    @Test
    @DisplayName("A request without items is refused")
    void noItems_isRefused() {
        // Arrange: an empty item list.
        MentionResolveRequest request = aRequestWithItemCount(0);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: only the number of items is refused.
        assertThat(refusals).containsExactly("items: " + MentionConstant.ITEMS_SIZE_MESSAGE);
    }

    @Test
    @DisplayName("A request with one hundred and one items is refused")
    void oneHundredAndOneItems_isRefused() {
        // Arrange: one item past the limit.
        MentionResolveRequest request = aRequestWithItemCount(101);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: only the number of items is refused.
        assertThat(refusals).containsExactly("items: " + MentionConstant.ITEMS_SIZE_MESSAGE);
    }

    @Test
    @DisplayName("A missing item list is refused")
    void missingItems_isRefused() {
        // Arrange: the items are not sent.
        MentionResolveRequest request = new MentionResolveRequest(null);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: only the missing list is refused.
        assertThat(refusals).containsExactly("items: " + MentionConstant.ITEMS_REQUIRED_MESSAGE);
    }

    @Test
    @DisplayName("A null entry in the items is refused")
    void nullItem_isRefused() {
        // Arrange: the item list holds a null.
        MentionResolveRequest request = aRequestWithOnly(null);

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: only the entry is refused.
        assertThat(refusals).containsExactly("items[0].<list element>: " + MentionConstant.ITEM_REQUIRED_MESSAGE);
    }

    @Test
    @DisplayName("An item without a type is refused")
    void missingType_isRefused() {
        // Arrange: the only item has an id but no type.
        MentionResolveRequest request = aRequestWithOnly(new MentionKeyRequest(null, UUID.randomUUID()));

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: only the type of the item is refused.
        assertThat(refusals).containsExactly("items[0].type: " + MentionConstant.TYPE_REQUIRED_MESSAGE);
    }

    @Test
    @DisplayName("An item without an id is refused")
    void missingId_isRefused() {
        // Arrange: the only item has a type but no id.
        MentionResolveRequest request = aRequestWithOnly(new MentionKeyRequest(MentionEntityType.TICKET, null));

        // Act: the request is checked.
        List<String> refusals = findRefusals(request);

        // Assert: only the id of the item is refused.
        assertThat(refusals).containsExactly("items[0].id: " + MentionConstant.ID_REQUIRED_MESSAGE);
    }
}
