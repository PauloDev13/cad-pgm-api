package br.gov.rn.natal.cadpgmapi.config;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.concurrent.TimeUnit;

/**
 * Aplica cabeçalhos Cache-Control seletivos exclusivamente em respostas 2xx de catálogos/enums sem PII:
 * - Enums estáticos: Cache-Control: max-age=86400, private
 * - Catálogos/combos/dashboards: Cache-Control: no-cache, private (habilita 304 Not Modified via ETag/If-None-Match)
 * - Erros (ProblemDetail), PII e demais rotas: não são tocados (mantêm no-store do Spring Security).
 */
@RestControllerAdvice
public class SelectiveHttpCacheAdvice implements ResponseBodyAdvice<Object> {

    private static final CacheControl STATIC_ENUM_CACHE =
            CacheControl.maxAge(1, TimeUnit.DAYS).cachePrivate();

    private static final CacheControl REVALIDATABLE_CATALOG_CACHE =
            CacheControl.noCache().cachePrivate();

    @Override
    public boolean supports(
            @NonNull MethodParameter returnType,
            @NonNull Class<? extends HttpMessageConverter<?>> converterType
    ) {
        Class<?> paramType = returnType.getParameterType();
        return !InputStreamResource.class.isAssignableFrom(paramType)
                && !SseEmitter.class.isAssignableFrom(paramType);
    }

    @Override
    public @Nullable Object beforeBodyWrite(
            @Nullable Object body,
            @NonNull MethodParameter returnType,
            @NonNull MediaType selectedContentType,
            @NonNull Class<? extends HttpMessageConverter<?>> selectedConverterType,
            @NonNull ServerHttpRequest request,
            @NonNull ServerHttpResponse response
    ) {
        if (body == null || body instanceof ProblemDetail) {
            return body;
        }
        if (response.getHeaders().containsHeader(HttpHeaders.CACHE_CONTROL)) {
            return body;
        }
        if (!(request instanceof ServletServerHttpRequest servletRequest)) {
            return body;
        }

        HttpServletRequest httpRequest = servletRequest.getServletRequest();
        if (HttpCachePolicy.isStaticEnumGet(httpRequest)) {
            response.getHeaders().setCacheControl(STATIC_ENUM_CACHE);
        } else if (HttpCachePolicy.isRevalidatableCatalogGet(httpRequest)) {
            response.getHeaders().setCacheControl(REVALIDATABLE_CATALOG_CACHE);
        }

        return body;
    }
}
