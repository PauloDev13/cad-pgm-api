package br.gov.rn.natal.cadpgmapi.utils;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
/**
 * Normalização padronizada de strings opcionais e coleções de filtros.
 */
public final class StringNormalizationUtil {
    private StringNormalizationUtil() {
        throw new IllegalStateException("Classe utilitária não deve ser instanciada.");
    }
    public static String trimmedOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
    public static List<String> normalizeLowerDistinctSorted(Collection<?> values) {
        if (values == null || values.isEmpty()) {
            return List.of();
        }
        return values.stream()
                .filter(Objects::nonNull)
                .map(Object::toString)
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .map(String::toLowerCase)
                .distinct()
                .sorted()
                .toList();
    }
}
