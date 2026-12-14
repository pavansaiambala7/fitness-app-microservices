package com.fitness.activityservice.web;

import org.springframework.core.convert.converter.Converter;
import org.springframework.core.convert.converter.ConverterFactory;

import java.util.Locale;

/**
 * Lets query and path parameters name enum constants in any case: {@code ?type=running}.
 *
 * <p>A {@link ConverterFactory} produces converters for a whole type hierarchy - here every
 * enum - instead of one class per enum. Registered after Spring's own String-to-Enum factory,
 * it takes precedence for the same source/target pair. (JSON bodies are converted by Jackson,
 * not by this; the Jackson equivalent is a configuration property.)
 *
 * <p>The raw {@code Enum} type is unavoidable: {@code Enum<E extends Enum<E>>} is
 * self-referential, and {@link Enum#valueOf} needs a concrete class at runtime anyway.
 */
@SuppressWarnings({"rawtypes", "unchecked"})
final class CaseInsensitiveEnumConverterFactory implements ConverterFactory<String, Enum> {

    @Override
    public <T extends Enum> Converter<String, T> getConverter(Class<T> targetType) {
        return source -> source.isBlank()
                ? null
                : (T) Enum.valueOf(targetType, source.trim().toUpperCase(Locale.ROOT));
    }
}
