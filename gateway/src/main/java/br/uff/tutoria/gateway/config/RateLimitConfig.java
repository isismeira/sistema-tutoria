package br.uff.tutoria.gateway.config;

import java.time.Clock;
import java.util.List;

import br.uff.tutoria.gateway.pergunta.RateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

/** Três limitadores independentes: por usuário, orçamento global de perguntas e login por (usuário+IP) e registro por IP. */
@Configuration(proxyBeanMethods = false)
public class RateLimitConfig {

    public static final String POR_USUARIO = "limitePorUsuario";
    public static final String GLOBAL = "limiteGlobal";
    public static final String LOGIN = "limiteLogin";
    public static final String REGISTRO_POR_IP = "limiteRegistroPorIp";

    @Bean(POR_USUARIO)
    RateLimiter limitePorUsuario(@Value("${tutoria.rate-limit.perguntas-por-minuto:5}") int limite, Clock clock) {
        return new RateLimiter(limite, clock);
    }

    @Bean(GLOBAL)
    RateLimiter limiteGlobal(@Value("${tutoria.rate-limit.global-perguntas-por-minuto:30}") int limite,
            Clock clock) {
        return new RateLimiter(limite, clock);
    }

    /** Chave: username + IP (um IP compartilhado, ex. NAT/Docker, não bloqueia usuários diferentes). */
    @Bean(LOGIN)
    RateLimiter limiteLogin(@Value("${tutoria.rate-limit.login-por-minuto:10}") int limite, Clock clock) {
        return new RateLimiter(limite, clock);
    }

    @Bean(REGISTRO_POR_IP)
    RateLimiter limiteRegistroPorIp(@Value("${tutoria.rate-limit.registro-por-minuto-ip:20}") int limite,
            Clock clock) {
        return new RateLimiter(limite, clock);
    }

    /** Faxina periódica dos buckets vazios, para os mapas não crescerem com chaves antigas. */
    @Bean
    LimpezaDeLimites limpezaDeLimites(List<RateLimiter> limitadores) {
        return new LimpezaDeLimites(limitadores);
    }

    public static class LimpezaDeLimites {
        private final List<RateLimiter> limitadores;

        LimpezaDeLimites(List<RateLimiter> limitadores) {
            this.limitadores = limitadores;
        }

        @Scheduled(fixedRate = 60_000L, initialDelay = 60_000L)
        public void limpar() {
            limitadores.forEach(RateLimiter::limpar);
        }
    }
}
