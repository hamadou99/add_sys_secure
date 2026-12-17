package sn.sentinelle.securite;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Identité par défaut des requêtes {@code MockMvc} d'une classe de test d'intégration (CLAUDE.md
 * §3, règle 7) : un jeton Keycloak simulé, converti par le vrai {@link ConvertisseurJwt}. La chaîne
 * de sécurité reste entière ; une requête peut prendre une autre identité avec {@code
 * .with(Jetons.jeton(...))}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@Documented
public @interface WithMockJwt {

  String nom() default "testeur";

  Role[] roles();

  String[] etablissements() default {};

  String personneId() default "";
}
