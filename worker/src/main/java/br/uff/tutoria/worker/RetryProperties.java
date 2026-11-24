package br.uff.tutoria.worker;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Politica de retry explicita do worker.
 *
 * @param maxTentativas total de tentativas (inclui a primeira); padrao 3
 * @param intervaloMs   espera entre tentativas em ms; padrao 2000
 */
@ConfigurationProperties("tutoria.retry")
public record RetryProperties(Integer maxTentativas, Long intervaloMs) {

    public RetryProperties {
        maxTentativas = (maxTentativas == null || maxTentativas < 1) ? 3 : maxTentativas;
        intervaloMs = (intervaloMs == null || intervaloMs < 0) ? 2000L : intervaloMs;
    }
}
