package kz.narxoz.carrental.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import kz.narxoz.carrental.handler.ApiSecurityErrors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    public static final String CUSTOMER = "USER";
    public static final String SENIOR = "MANAGER";
    public static final String OVERSEER = "ADMIN";

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http, ApiSecurityErrors errors) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/register").permitAll()
                        // only health and info are exposed in yaml; every other /actuator/* URL does not
                        // exist, so letting it through the chain gives an honest 404, not a 401
                        .requestMatchers(HttpMethod.GET, "/actuator/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/app.css", "/app.js").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        // the locked action: only a MANAGER approves
                        .requestMatchers(HttpMethod.POST, "/api/v1/rental-requests/*/approve").hasRole(SENIOR)
                        // access control: only a MANAGER grants roles and blocks accounts
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/users/*/role", "/api/v1/users/*/status")
                                .hasRole(SENIOR)
                        .requestMatchers(HttpMethod.GET, "/api/v1/users").hasAnyRole(SENIOR, OVERSEER)
                        .requestMatchers(HttpMethod.GET, "/api/v1/users/me")
                                .hasAnyRole(CUSTOMER, SENIOR, OVERSEER)
                        // ADMIN only watches: no POST on rental requests
                        .requestMatchers(HttpMethod.POST, "/api/v1/rental-requests")
                                .hasAnyRole(CUSTOMER, SENIOR)
                        .requestMatchers(HttpMethod.GET, "/api/v1/rental-requests", "/api/v1/rental-requests/*")
                                .hasAnyRole(CUSTOMER, SENIOR, OVERSEER)
                        .requestMatchers(HttpMethod.GET, "/api/me").hasAnyRole(CUSTOMER, SENIOR, OVERSEER)
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth -> oauth
                        .authenticationEntryPoint(errors)
                        .accessDeniedHandler(errors)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("roles");
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    @Bean
    public static PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(ObjectProvider<UserDetailsService> users,
                                                       PasswordEncoder encoder) {
        UserDetailsService service = users.getIfAvailable(() -> username -> {
            throw new UsernameNotFoundException("no users");
        });
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(service);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    public ApiSecurityErrors apiSecurityErrors(ObjectMapper mapper) {
        return new ApiSecurityErrors(mapper);
    }
}
