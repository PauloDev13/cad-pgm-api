package br.gov.rn.natal.cadpgmapi.config;

import org.jspecify.annotations.NonNull;
import org.springframework.cache.interceptor.KeyGenerator;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

@Component("normalizedCollectionKeyGenerator")
public class NormalizedCollectionKeyGenerator implements KeyGenerator {

    @NonNull
    @Override
    public Object generate(@NonNull Object target, @NonNull Method method, Object... params) {
        if (params.length == 0 || !(params[0] instanceof Collection<?> colecao)) {
            return "todos";
        }

        List<String> normalizada = colecao.stream()
                .filter(Objects::nonNull)
                .map(Object::toString)
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .map(String::toLowerCase)
                .distinct()
                .sorted()
                .toList();

        return normalizada.isEmpty() ? "todos" : normalizada;
    }

}