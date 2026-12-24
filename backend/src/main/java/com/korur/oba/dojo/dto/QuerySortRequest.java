package com.korur.oba.dojo.dto;

// 1. Framework-level
import org.springframework.data.domain.Sort;
import org.springframework.data.core.PropertyPath;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;

// 3. Java SDK
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

// 4. Internal
import com.korur.oba.dojo.constant.CommonConstant;

/**
 * Base query parameters of a sortable request: sortBy, sortDirection and the logic that turns them
 * into a Sort, so no service builds a Sort by hand. A subclass names the entity sortBy is checked
 * against and, when its list has another order, overrides defaultSort().
 *
 * The design follows the SortQueryRequest of fepatex.
 *
 * Example usage:
 * public class TicketQueryRequest extends QuerySortRequest { ... }
 */
@Schema(description = "Base query parameters for sorted requests")
public abstract class QuerySortRequest {

    /** Dotted Java property names, such as name or owner.email. */
    private static final java.util.regex.Pattern PROPERTY_PATH =
            java.util.regex.Pattern.compile("[A-Za-z][A-Za-z0-9]*(\\.[A-Za-z][A-Za-z0-9]*)*");

    @Schema(description = "Field to sort by", example = "name", nullable = true)
    private String sortBy;

    @Schema(description = "Sort direction (asc or desc)", example = "asc", nullable = true)
    @Pattern(regexp = "asc|desc", message = CommonConstant.SORT_DIRECTION_MESSAGE, flags = Pattern.Flag.CASE_INSENSITIVE)
    private String sortDirection;

    public String getSortBy() {
        return sortBy;
    }

    public void setSortBy(String sortBy) {
        this.sortBy = sortBy;
    }

    public String getSortDirection() {
        return sortDirection;
    }

    public void setSortDirection(String sortDirection) {
        this.sortDirection = sortDirection;
    }

    /**
     * The JPA entity sortBy is checked against: the entity of the repository this request queries.
     *
     * @return the non-null entity class
     */
    protected abstract Class<?> getSortEntityClass();

    /**
     * The sort applied when no valid sortBy was requested, before the tie-break is appended.
     * Defaults to id ascending; a list with another order overrides it.
     *
     * @return the non-null default sort
     */
    protected Sort defaultSort() {
        return Sort.by(Sort.Direction.ASC, CommonConstant.ID);
    }

    /**
     * Maps the API sort name to the entity property path it sorts by. Returns null when the list
     * does not offer the name, which falls back to defaultSort(). Defaults to the name itself, still
     * checked against the entity; a list that renames a field, offers only some fields or keeps one
     * fixed order overrides it.
     *
     * @param requestedSortBy the non-blank sortBy of the request
     * @return the entity property path, or null when the name is not offered
     */
    protected String toSortProperty(String requestedSortBy) {
        return requestedSortBy;
    }

    /**
     * The keys appended after the requested or default sort, so rows with equal values keep one
     * order across pages. A key already in the sort is not appended again. Defaults to id ascending.
     *
     * @return the non-null tie-break sort
     */
    protected Sort tieBreakSort() {
        return Sort.by(Sort.Direction.ASC, CommonConstant.ID);
    }

    /**
     * Builds the Sort of this request. A sortBy that maps to a real property path on the entity is
     * applied in the requested direction, ascending unless desc is given. Any other sortBy falls back
     * to defaultSort() without an exception. Either way the tie-break keys follow. The method does
     * not log; SortResolver logs a dropped sortBy through resolveDroppedSortField().
     *
     * @return the non-null Sort, ending with the tie-break
     */
    public Sort toSort() {
        return withTieBreak(resolveRequestedSort());
    }

    /**
     * Returns the sortBy that toSort() dropped in favour of defaultSort(), so SortResolver can log it.
     * Empty when no sortBy was requested or it was applied.
     *
     * @return the dropped sortBy, or empty when nothing was dropped
     */
    public Optional<String> resolveDroppedSortField() {
        if (sortBy == null || sortBy.isBlank() || resolveSortProperty() != null) {
            return Optional.empty();
        }
        return Optional.of(sortBy);
    }

    private Sort resolveRequestedSort() {
        String property = resolveSortProperty();
        if (property == null) {
            return defaultSort();
        }
        Sort.Direction direction = "desc".equalsIgnoreCase(sortDirection)
                ? Sort.Direction.DESC
                : Sort.Direction.ASC;
        return Sort.by(direction, property);
    }

    /**
     * The entity property path of sortBy, or null when sortBy is blank, not offered or not a property
     * path of the entity.
     */
    private String resolveSortProperty() {
        if (sortBy == null || sortBy.isBlank()) {
            return null;
        }
        String property = toSortProperty(sortBy);
        if (property == null || property.isBlank()) {
            return null;
        }
        return toEntityPath(property);
    }

    /**
     * The canonical dot path of a property on the entity, or null when it is not one the query can
     * sort by. The canonical form is applied rather than the requested text, since PropertyPath also
     * accepts spellings such as a capitalised name that the query itself would reject.
     *
     * PropertyPath also walks into the getters of value types, such as title.bytes on a String, and
     * through collections. Neither sorts in the query, the first is a 500 and the second repeats rows,
     * so a path through a collection or past a JDK type or an enum is not sortable either. Only plain
     * dotted names are parsed at all: PropertyPath also reads an underscore as a nested path and
     * fails with other exceptions on text such as "..".
     */
    private String toEntityPath(String property) {
        if (!PROPERTY_PATH.matcher(property).matches()) {
            return null;
        }
        PropertyPath path;
        try {
            path = PropertyPath.from(property, getSortEntityClass());
        } catch (RuntimeException ex) {
            // PropertyReferenceException for an unknown property; other parse failures alike.
            return null;
        }
        for (PropertyPath segment : path) {
            if (segment.isCollection()) {
                return null;
            }
            Class<?> type = segment.getType();
            if (segment.hasNext() && (type.isEnum() || type.getName().startsWith("java."))) {
                return null;
            }
        }
        return path.toDotPath();
    }

    private Sort withTieBreak(Sort sort) {
        Sort result = sort;
        for (Sort.Order order : tieBreakSort()) {
            if (result.getOrderFor(order.getProperty()) == null) {
                result = result.and(Sort.by(order));
            }
        }
        return result;
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        sb.append(getClass().getSimpleName()).append("{");

        List<Field> allFields = getAllFields(getClass());
        boolean first = true;

        for (Field field : allFields) {
            try {
                field.setAccessible(true);
                Object value = field.get(this);

                if (!first) {
                    sb.append(", ");
                }
                first = false;

                sb.append(field.getName()).append("=");

                if (value == null) {
                    sb.append("null");
                } else if (value instanceof String) {
                    sb.append("'").append(value).append("'");
                } else {
                    sb.append(value);
                }
            } catch (IllegalAccessException e) {
                sb.append(field.getName()).append("=<inaccessible>");
            }
        }

        sb.append("}");
        return sb.toString();
    }

    private List<Field> getAllFields(Class<?> clazz) {
        List<Field> fields = new ArrayList<>();

        while (clazz != null && clazz != Object.class) {
            Arrays.stream(clazz.getDeclaredFields())
                    .filter(field -> !Modifier.isStatic(field.getModifiers()))
                    .forEach(fields::add);
            clazz = clazz.getSuperclass();
        }

        return fields;
    }
}
