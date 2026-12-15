package com.thub.outpost.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;

/**
 * A rule for every DTO in the code base, now and later: none may carry a password hash (OP-016 "never expose it in
 * any DTO"). It scans every class in a ".dto" package, so a DTO added by a later story is checked automatically.
 *
 * (Request DTOs may have a plain "password" field: that is what a user types at sign-up. A HASH must never leave
 * the server.)
 */
class DtoContractTest {

    @Test
    void noDtoHasAPasswordHashField() throws ClassNotFoundException {
        List<Class<?>> dtos = dtoClasses();
        // Guard against a vacuous pass: if the scan found nothing, the rule below would check nothing.
        assertThat(dtos).hasSizeGreaterThan(5);

        List<String> offenders = new ArrayList<>();
        for (Class<?> dto : dtos) {
            for (Field field : dto.getDeclaredFields()) {
                if (field.getName().toLowerCase(Locale.ROOT).contains("hash")) {
                    offenders.add(dto.getSimpleName() + "." + field.getName());
                }
            }
        }
        assertThat(offenders).as("DTO fields that look like a password hash").isEmpty();
    }

    private static List<Class<?>> dtoClasses() throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter((metadataReader, factory) -> true); // every class, not only Spring components
        List<Class<?>> dtos = new ArrayList<>();
        ClassLoader loader = DtoContractTest.class.getClassLoader();
        for (BeanDefinition candidate : scanner.findCandidateComponents("com.thub.outpost")) {
            String name = candidate.getBeanClassName();
            if (!name.contains(".dto.")) {
                continue;
            }
            // initialize = false: load the class without running its static initializers (only fields are read).
            dtos.add(Class.forName(name, false, loader));
        }
        return dtos;
    }
}
