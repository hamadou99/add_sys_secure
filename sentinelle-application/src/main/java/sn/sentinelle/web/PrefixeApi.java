package sn.sentinelle.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerTypePredicate;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Préfixe {@value #PREFIXE} des routes de l'API ({@code servers} de {@code api/openapi.yaml}) : les
 * interfaces générées déclarent les chemins sans préfixe. Actuator n'est pas concerné.
 */
@Configuration(proxyBeanMethods = false)
public class PrefixeApi implements WebMvcConfigurer {

  public static final String PREFIXE = "/api/v1";

  @Override
  public void configurePathMatch(PathMatchConfigurer configurer) {
    configurer.addPathPrefix(
        PREFIXE,
        HandlerTypePredicate.forBasePackage("sn.sentinelle")
            .and(HandlerTypePredicate.forAnnotation(RestController.class)));
  }
}
