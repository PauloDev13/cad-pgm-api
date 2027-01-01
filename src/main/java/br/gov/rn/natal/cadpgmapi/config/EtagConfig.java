package br.gov.rn.natal.cadpgmapi.config;

import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.NonNull;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.ShallowEtagHeaderFilter;

@Configuration
public class EtagConfig {
    @Bean
    public ShallowEtagHeaderFilter shallowEtagHeaderFilter() {
        return new ShallowEtagHeaderFilter() {
            // Aplica ShallowEtag APENAS em GETs de catálogos/enums elegíveis.
            // Elimina buffering na heap e cálculo de MD5 desperdiçado em rotas no-store (PII/paginados), fotos e SSE.
            @Override
            protected boolean shouldNotFilter(@NonNull HttpServletRequest request) {
                return !HttpCachePolicy.shouldApplyShallowEtag(request);
            }
        };
    }
}
