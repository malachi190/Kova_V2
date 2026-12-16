package com.kova.shared.web;

import io.swagger.v3.oas.models.media.Schema;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.util.ClassUtils;

/**
 * Springdoc marks every property optional unless it has {@code @NotNull}/{@code @NotBlank}, so the
 * generated TypeScript would say every response field might be missing. Kova's rule is simpler:
 * a record component is <b>required</b> unless it is annotated {@code @Nullable}. This customizer
 * applies that rule to every schema that comes from a Kova record.
 */
final class OpenApiNullability implements OpenApiCustomizer {

    private final Map<String, Class<?>> recordsBySimpleName = scanRecords("com.kova");

    @Override
    public void customise(io.swagger.v3.oas.models.OpenAPI openApi) {
        if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) {
            return;
        }
        openApi.getComponents().getSchemas().forEach((name, schema) -> markRequired(schema,
                recordsBySimpleName.get(name)));
    }

    @SuppressWarnings("rawtypes")
    private static void markRequired(Schema schema, @Nullable Class<?> type) {
        if (type == null || schema.getProperties() == null) {
            return;
        }
        List<String> required = new ArrayList<>(schema.getRequired() == null ? List.of() : schema.getRequired());
        for (RecordComponent component : type.getRecordComponents()) {
            boolean nullable = component.getAnnotatedType().isAnnotationPresent(Nullable.class)
                    || component.isAnnotationPresent(Nullable.class);
            if (!nullable && schema.getProperties().containsKey(component.getName())
                    && !required.contains(component.getName())) {
                required.add(component.getName());
            }
        }
        schema.setRequired(required.isEmpty() ? null : required);
    }

    private static Map<String, Class<?>> scanRecords(String basePackage) {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(Record.class));
        Map<String, Class<?>> result = new HashMap<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents(basePackage)) {
            Class<?> type = ClassUtils.resolveClassName(candidate.getBeanClassName(), null);
            result.putIfAbsent(type.getSimpleName(), type);
        }
        return result;
    }
}
