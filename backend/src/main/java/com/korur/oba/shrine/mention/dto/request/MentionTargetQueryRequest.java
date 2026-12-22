package com.korur.oba.shrine.mention.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.util.Set;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.entity.EntityMention;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * The text, the types and the number of results per type of a search for items that can be mentioned.
 *
 * Bigger picture:
 * Not paged, and the order is fixed, so page, sortBy and sortDirection are ignored. The base class still
 * validates them. The amount counts per type and has its own bounds, so this request keeps its own amount.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Schema(description = "Search for items that can be mentioned; page, sortBy and sortDirection are ignored, "
        + "but an invalid value is still refused")
@Getter
@Setter
@NoArgsConstructor
public class MentionTargetQueryRequest extends QueryRequest {

    @Schema(description = "Text to find, 2 to 100 characters without control characters; spaces around it do not count",
            requiredMode = Schema.RequiredMode.REQUIRED, example = "onboarding")
    @NotBlank(message = MentionConstant.TARGETS_SEARCH_REQUIRED_MESSAGE)
    @Size(min = MentionConstant.TARGETS_SEARCH_MIN_LENGTH, max = MentionConstant.TARGETS_SEARCH_MAX_LENGTH,
            message = MentionConstant.TARGETS_SEARCH_SIZE_MESSAGE)
    @Pattern(regexp = MentionConstant.TARGETS_SEARCH_REGEX,
            message = MentionConstant.TARGETS_SEARCH_CONTROL_CHARACTER_MESSAGE)
    private String search;

    /**
     * Purpose:
     * The types to search. A set and not a list, because every empty entry of a comma-separated value binds to
     * null and each null in a list is a violation of its own. In a set the nulls become one before validation,
     * so they cost one violation.
     *
     * Bigger picture:
     * Keeps one request with thousands of commas from holding a processor busy for seconds. A size limit on a
     * list does not help, since each element is still validated.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Schema(description = "Only these types; left out or empty means every type, and a repeated type counts once",
            nullable = true, example = "[\"USER\", \"TICKET\"]")
    private Set<@NotNull(message = MentionConstant.TARGETS_TYPE_EMPTY_MESSAGE) MentionEntityType> types;

    @Schema(description = "Most results per type, 1 to 20", example = "10", nullable = true)
    @Min(value = 1, message = CommonConstant.AMOUNT_MIN_MESSAGE)
    @Max(value = MentionConstant.TARGETS_MAX_AMOUNT, message = MentionConstant.TARGETS_AMOUNT_MAX_MESSAGE)
    private int amount = MentionConstant.TARGETS_DEFAULT_AMOUNT;

    /**
     * Purpose:
     * Removes the spaces around the text, so validation and the search see the same text.
     *
     * Bigger picture:
     * It uses {@link String#strip()} and not {@link String#trim()}, which keeps Unicode spaces: a text of only
     * those is blank to the search, which would then drop its filter and match everything.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param search the text as sent, or null when it was left out
     */
    public void setSearch(String search) {
        if (search == null) {
            this.search = null;
            return;
        }
        this.search = search.strip();
    }

    @Override
    public int getAmount() {
        return amount;
    }

    @Override
    public void setAmount(int amount) {
        this.amount = amount;
    }

    @Override
    protected Class<?> getSortEntityClass() {
        return EntityMention.class;
    }

    /**
     * Purpose:
     * Accepts no sortBy, so every value falls back to {@link #defaultSort()}.
     *
     * Bigger picture:
     * The results keep one fixed order, whatever the caller asks for.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    @Override
    protected String toSortProperty(String requestedSortBy) {
        return null;
    }
}
