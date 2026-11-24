package br.uff.tutoria.gateway.config;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/** JWT HS256 com segredo simétrico (env JWT_SECRET, mínimo 32 bytes). */
@Configuration(proxyBeanMethods = false)
public class JwtConfig {

    private static final Logger log = LoggerFactory.getLogger(JwtConfig.class);

    /**
     * Sem JWT_SECRET: gera uma chave aleatória de 256 bits por boot (nenhum segredo fica no repositório).
     * Os usuários também vivem só em memória, então tokens que morrem no reinício são coerentes.
     */
    @Bean
    SecretKey jwtSecretKey(@Value("${tutoria.jwt.secret:}") String segredo) {
        return criarChave(segredo);
    }

    static SecretKey criarChave(String segredo) {
        if (segredo == null || segredo.isBlank()) {
            byte[] aleatorio = new byte[32];
            new SecureRandom().nextBytes(aleatorio);
            log.warn("JWT_SECRET não definido: usando chave aleatória gerada neste boot; "
                    + "tokens invalidam a cada reinício.");
            return new SecretKeySpec(aleatorio, "HmacSHA256");
        }
        byte[] bytes = segredo.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET (tutoria.jwt.secret) deve ter ao menos 32 bytes para HS256; atual: " + bytes.length);
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSecretKey, @Value("${tutoria.jwt.issuer:sistema-tutoria}") String issuer) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        // Sem tolerância de relógio (o padrão seria 60 s): o stream SSE termina exatamente na expiração e a
        // reconexão com o token vencido precisa receber 401 (senão o cliente entraria em loop de reconexão).
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO), new JwtIssuerValidator(issuer)));
        return decoder;
    }
}
