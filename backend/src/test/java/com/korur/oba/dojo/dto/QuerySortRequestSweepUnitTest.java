package com.korur.oba.dojo.dto;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.data.core.PropertyPath;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

// 3. Java SDK
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Convention guard, ported from the DefaultSortOverrideResolvabilityUnitTest of fepatex: every
 * query request of the code base names a sort entity, and every key of its defaultSort() and
 * tieBreakSort() resolves on that entity.
 *
 * A caller's sortBy is checked against the entity, but the keys a request returns itself go
 * straight into the query: a key naming a field somebody later renames is a 500 on every call of
 * that list, not a fallback. The requests are found by scanning the classpath, so a request added
 * later is checked without anybody extending a list.
 */
class QuerySortRequestSweepUnitTest {

    private static final String ROOT_PACKAGE = "com.korur.oba";

    @Test
    void everyRequestDefaultAndTieBreakResolveOnItsEntity() {
        List<Class<? extends QuerySortRequest>> requests = findRequests();

        for (Class<? extends QuerySortRequest> type : requests) {
            QuerySortRequest request = instantiate(type);
            Class<?> entity = request.getSortEntityClass();
            assertThat(entity).as("%s.getSortEntityClass()", type.getSimpleName()).isNotNull();
            for (Sort.Order order : request.defaultSort().and(request.tieBreakSort())) {
                assertThatCode(() -> PropertyPath.from(order.getProperty(), entity))
                        .as("%s names '%s', which is not a property of %s", type.getSimpleName(),
                                order.getProperty(), entity.getSimpleName())
                        .doesNotThrowAnyException();
            }
        }
    }

    @Test
    void sweepReachesTheRequestsOfEveryModule() {
        List<String> names = findRequests().stream().map(Class::getSimpleName).toList();

        // Named rather than counted, so a new request does not break the test, while a scan that
        // stopped reaching a module would.
        assertThat(names).contains("TicketQueryRequest", "VulnerabilityQueryRequest", "SessionQueryRequest",
                "RelationQueryRequest", "UserQueryRequest", "DocumentQueryRequest");
    }

    private List<Class<? extends QuerySortRequest>> findRequests() {
        // The default provider only accepts annotated components, and request DTOs carry no
        // stereotype annotation, so the candidate rule is widened to any concrete class.
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false) {
            @Override
            protected boolean isCandidateComponent(AnnotatedBeanDefinition beanDefinition) {
                return beanDefinition.getMetadata().isIndependent() && !beanDefinition.getMetadata().isAbstract();
            }
        };
        scanner.addIncludeFilter(new AssignableTypeFilter(QuerySortRequest.class));

        List<Class<? extends QuerySortRequest>> found = new ArrayList<>();
        for (BeanDefinition definition : scanner.findCandidateComponents(ROOT_PACKAGE)) {
            Class<?> type = load(definition.getBeanClassName());
            // Requests declared inside tests, such as the samples of QuerySortRequestUnitTest, are
            // not part of the code base.
            if (type.isMemberClass() || Modifier.isAbstract(type.getModifiers())) {
                continue;
            }
            found.add(type.asSubclass(QuerySortRequest.class));
        }
        return found;
    }

    private static Class<?> load(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException exception) {
            throw new AssertionError("The scanner named a class that does not load: " + className, exception);
        }
    }

    private static QuerySortRequest instantiate(Class<? extends QuerySortRequest> type) {
        try {
            return type.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError(type.getName() + " has no usable no-argument constructor", exception);
        }
    }
}
