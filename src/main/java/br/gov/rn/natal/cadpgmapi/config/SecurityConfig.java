package br.gov.rn.natal.cadpgmapi.config;

import br.gov.rn.natal.cadpgmapi.security.CustomAccessDeniedHandler;
import br.gov.rn.natal.cadpgmapi.security.CustomAuthenticationEntryPoint;
import br.gov.rn.natal.cadpgmapi.security.SecurityFilter;
import br.gov.rn.natal.cadpgmapi.security.SecurityRoles;
import jakarta.servlet.DispatcherType;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final CustomAuthenticationEntryPoint authenticationEntryPoint;
    private final CustomAccessDeniedHandler accessDeniedHandler;
    private final SecurityFilter securityFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                // Desliga a proteção contra ataques CSRF (não precisamos disso em APIs REST com JWT)
                .csrf(csrf -> csrf.disable())
                // Define que a nossa API não vai guardar estado de usuário na memória (Stateless)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                )
                //  Handlers JSON (StandardError) para 401 e 403
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler)
                )
                .authorizeHttpRequests(authorize -> authorize
                        /**
                         * Permite despachos internos do container Servlet para requisições assíncronas
                         * (ex.: SseEmitter em /api/notifications/stream) e encaminhamentos de erro (/error).
                         * Toda requisição HTTP externa chega como DispatcherType.REQUEST e passa integralmente
                         * pela autenticação JWT e regras RBAC abaixo.
                         */
                        .dispatcherTypeMatchers(
                                DispatcherType.ASYNC,
                                DispatcherType.ERROR).permitAll()
                        // A porta de entrada: Qualquer um pode tentar fazer login (POST)
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/login",
                                "/api/v1/auth/forgot-password",
                                "/api/v1/auth/reset-password",
                                "/api/v1/auth/validate-reset-token").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/auth/validate-reset-token").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/auth/validate-reset-token").permitAll()
                        // Liberar as rotas do Swagger para podermos testar a API
                        .requestMatchers(HttpMethod.GET,
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html").permitAll()
                        // Liberar algumas rotas do Actuator para podermos testar a API
                        .requestMatchers(
                                HttpMethod.GET,
                                "/actuator/health",
                                "/actuator/health/liveness",
                                "/actuator/health/readiness"
                        ).permitAll()
                        .requestMatchers("/actuator/**").hasAuthority(SecurityRoles.ADMIN)
                        .requestMatchers("/error").permitAll()
                        // O restante das requisições só passam se o usuário estiver autenticado
                        .anyRequest().authenticated()
                )
                // Libera para que a classe EtagConfig gerencie o cache
                .headers(headers -> headers
                        .cacheControl(cache -> cache.disable()))
                // Colocamos o nosso Leão de Chácara ANTES do guarda padrão do Spring Security
                .addFilterBefore(securityFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /**
     * Exporta o Gerente de Autenticação do Spring para usarmos lá no nosso AuthService depois.
     */
    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration authenticationConfiguration
    ) throws Exception {
        return authenticationConfiguration.getAuthenticationManager();
    }

    /**
     * Ensina ao Spring qual é o algoritmo matemático que usamos para criptografar as senhas no banco.
     * Lembra daquele hash maluco do Flyway? Foi gerado por esse cara aqui!
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    // Desabilita o CORS para as URLs do frontend autorizadas
    @Value("${app.frontend.urls}")
    private List<String> frontendUrls;

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(frontendUrls);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH","DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
