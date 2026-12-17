package sn.sentinelle.journal;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Branche {@link IntercepteurJournal} sur les routes de l'API. */
@Configuration(proxyBeanMethods = false)
public class JournalConfiguration implements WebMvcConfigurer {

  private final IntercepteurJournal intercepteur;

  public JournalConfiguration(IntercepteurJournal intercepteur) {
    this.intercepteur = intercepteur;
  }

  @Override
  public void addInterceptors(InterceptorRegistry registre) {
    registre.addInterceptor(intercepteur).addPathPatterns("/api/**");
  }
}
