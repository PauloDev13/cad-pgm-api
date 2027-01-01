package br.gov.rn.natal.cadpgmapi.config;

import br.gov.rn.natal.cadpgmapi.utils.StringNormalizationUtil;
import org.jspecify.annotations.NonNull;
import org.springframework.cache.interceptor.KeyGenerator;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

@Component("normalizedCollectionKeyGenerator")
public class NormalizedCollectionKeyGenerator implements KeyGenerator {

    @NonNull
    @Override
    public Object generate(@NonNull Object target, @NonNull Method method, Object... params) {
        List<Object> keyParts = new ArrayList<>(params.length + 1);
        keyParts.add(method.getName());

        if (params.length == 0) {
            keyParts.add("todos");
            return List.copyOf(keyParts);
        }

        for (Object param : params) {
            if (param instanceof Collection<?> colecao) {
                List<String> normalizada = StringNormalizationUtil.normalizeLowerDistinctSorted(colecao);
                keyParts.add(normalizada.isEmpty() ? "todos" : normalizada);
            } else if (param instanceof String texto) {
                String limpo = StringNormalizationUtil.trimmedOrNull(texto);
                keyParts.add(limpo != null ? limpo.toLowerCase() : "");
            } else {
                keyParts.add(param != null ? param : "null");
            }
        }

        return List.copyOf(keyParts);
    }
}