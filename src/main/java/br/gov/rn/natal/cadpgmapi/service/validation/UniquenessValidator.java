package br.gov.rn.natal.cadpgmapi.service.validation;

import br.gov.rn.natal.cadpgmapi.exception.BusinessException;

import java.util.Objects;
import java.util.function.Predicate;

/**
 * Helper DRY para validação de unicidade em cadastros auxiliares.
 * Aplica ".trim()" consistente em criação e atualização e gera mensagens limpas (sem tags HTML).
 */
public final class UniquenessValidator {

    private UniquenessValidator() {
        throw new IllegalStateException("Classe utilitária não deve ser instanciada.");
    }

    public static void ensureUniqueOnCreate(
            String entityLabel,
            String rawValue,
            Predicate<String> existsChecker
    ) {
        String normalized = rawValue == null ? "" : rawValue.trim();
        if (existsChecker.test(normalized)) {
            throw new BusinessException(
                    "Já existe um registro de " + entityLabel + " cadastrado com o valor '" + normalized + "'."
            );
        }
    }

    public static void ensureUniqueOnUpdate(
            String entityLabel,
            String currentValue,
            String newRawValue,
            Predicate<String> existsChecker
    ) {
        String normalizedNew = newRawValue == null ? "" : newRawValue.trim();
        String normalizedCurrent = currentValue == null ? "" : currentValue.trim();
        if (!normalizedCurrent.equalsIgnoreCase(normalizedNew) && existsChecker.test(normalizedNew)) {
            throw new BusinessException(
                    "Já existe outro registro de " + entityLabel + " cadastrado com o valor '" + normalizedNew + "'."
            );
        }
    }

    public static <T> void ensureUniqueValueOnCreate(
            String entityLabel,
            T value,
            Predicate<T> existsChecker
    ) {
        if (existsChecker.test(value)) {
            throw new BusinessException(
                    "Já existe um registro de " + entityLabel + " cadastrado para '" + value + "'."
            );
        }
    }

    public static <T> void ensureUniqueValueOnUpdate(
            String entityLabel,
            T currentValue,
            T newValue,
            Predicate<T> existsChecker
    ) {
        if (!Objects.equals(currentValue, newValue) && existsChecker.test(newValue)) {
            throw new BusinessException(
                    "Já existe outro registro de " + entityLabel + " cadastrado para '" + newValue + "'."
            );
        }
    }
}
