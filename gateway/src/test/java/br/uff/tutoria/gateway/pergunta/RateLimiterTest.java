package br.uff.tutoria.gateway.pergunta;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

class RateLimiterTest {

    private final AtomicReference<Instant> agora = new AtomicReference<>(Instant.parse("2026-11-24T16:00:00Z"));
    private final Clock clock = new Clock() {
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(java.time.ZoneId z) {
            return this;
        }

        public Instant instant() {
            return agora.get();
        }
    };

    @Test
    void bloqueiaAposOLimiteEInformaRetryAfter() {
        RateLimiter rl = new RateLimiter(2, clock);
        assertThat(rl.tentar("a")).isZero();
        assertThat(rl.tentar("a")).isZero();
        assertThat(rl.tentar("a")).isBetween(1L, 60L);
    }

    @Test
    void limiteEPorUsuario() {
        RateLimiter rl = new RateLimiter(1, clock);
        assertThat(rl.tentar("a")).isZero();
        assertThat(rl.tentar("b")).isZero();
        assertThat(rl.tentar("a")).isPositive();
    }

    @Test
    void liberaAposAJanelaDeUmMinuto() {
        RateLimiter rl = new RateLimiter(1, clock);
        assertThat(rl.tentar("a")).isZero();
        agora.set(agora.get().plusSeconds(61));
        assertThat(rl.tentar("a")).isZero();
    }

    @Test
    void limparRemoveBucketsExpiradosEMantemOsAtivos() {
        RateLimiter rl = new RateLimiter(5, clock);
        rl.tentar("antigo");
        agora.set(agora.get().plusSeconds(61));
        rl.tentar("recente");
        assertThat(rl.tamanho()).isEqualTo(2);

        rl.limpar();

        assertThat(rl.tamanho()).isEqualTo(1);
    }
}
