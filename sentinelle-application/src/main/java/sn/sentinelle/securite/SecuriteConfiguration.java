package sn.sentinelle.securite;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * Serveur de ressources OIDC (L5.1, docs/07 §2) : jetons JWT signés par Keycloak (émetteur, clés et
 * audience configurés par {@code spring.security.oauth2.resourceserver.jwt.*}), sans session ni
 * CSRF (aucun cookie). Seul {@code /actuator/health} est public (ENF-03) ; les autres routes
 * suivent {@link MatriceAcces}, tout le reste est refusé.
 */
@Configuration(proxyBeanMethods = false)
public class SecuriteConfiguration {

  @Bean
  SecurityFilterChain chaineSecurite(
      HttpSecurity http, EtablissementAccessGuard guard, ReponsesSecurite reponses)
      throws Exception {
    http.csrf(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .requestCache(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .oauth2ResourceServer(
            o ->
                o.jwt(j -> j.jwtAuthenticationConverter(new ConvertisseurJwt()))
                    .authenticationEntryPoint(reponses)
                    .accessDeniedHandler(reponses))
        .exceptionHandling(e -> e.authenticationEntryPoint(reponses).accessDeniedHandler(reponses))
        .authorizeHttpRequests(
            a -> {
              a.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
              PathPatternRequestMatcher.Builder chemins = PathPatternRequestMatcher.withDefaults();
              a.requestMatchers(
                      chemins.matcher("/actuator/health"), chemins.matcher("/actuator/health/**"))
                  .permitAll();
              MatriceAcces.appliquer(a, guard);
              a.anyRequest().denyAll();
            });
    return http.build();
  }
}
