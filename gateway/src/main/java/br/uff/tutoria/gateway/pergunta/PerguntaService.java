package br.uff.tutoria.gateway.pergunta;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import br.uff.tutoria.gateway.config.RateLimitConfig;
import br.uff.tutoria.gateway.messaging.PerguntaMessage;
import br.uff.tutoria.gateway.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

@Service
public class PerguntaService {

    private static final Logger log = LoggerFactory.getLogger(PerguntaService.class);

    private final PerguntaPublisher publisher;
    private final RateLimiter limitePorUsuario;
    private final RateLimiter limiteGlobal;
    private final CorrelacaoRegistry correlacoes;
    private final Clock clock;

    public PerguntaService(PerguntaPublisher publisher,
            @Qualifier(RateLimitConfig.POR_USUARIO) RateLimiter limitePorUsuario,
            @Qualifier(RateLimitConfig.GLOBAL) RateLimiter limiteGlobal,
            CorrelacaoRegistry correlacoes, Clock clock) {
        this.publisher = publisher;
        this.limitePorUsuario = limitePorUsuario;
        this.limiteGlobal = limiteGlobal;
        this.correlacoes = correlacoes;
        this.clock = clock;
    }

    /** @param userId subject do JWT (nunca o corpo da requisição). */
    public PerguntaAceita enfileirar(String userId, String texto) {
        // Primeiro o limite por usuário (quem estoura o próprio limite não consome o orçamento global).
        long espera = limitePorUsuario.tentar(userId);
        if (espera > 0) {
            log.info("Rate limit excedido para o usuário {} (retry em {}s)", userId, espera);
            throw ApiException.limiteExcedido(espera);
        }
        long esperaGlobal = limiteGlobal.tentar("global");
        if (esperaGlobal > 0) {
            log.warn("Orçamento global de perguntas esgotado (retry em {}s)", esperaGlobal);
            throw ApiException.limiteExcedido(esperaGlobal);
        }
        String correlationId = UUID.randomUUID().toString();
        Instant criadaEm = clock.instant();
        PerguntaMessage mensagem = new PerguntaMessage(correlationId, userId, texto.strip(), criadaEm);

        // Registra o dono ANTES de publicar: a resposta pode voltar antes do retorno do confirm.
        correlacoes.registrar(correlationId, userId);
        try {
            publisher.publicar(mensagem);
        } catch (RuntimeException e) {
            correlacoes.esquecer(correlationId);
            throw e;
        }
        log.info("Pergunta {} do usuário {} enfileirada", correlationId, userId);
        return new PerguntaAceita(correlationId, "ENFILEIRADA", criadaEm);
    }
}
