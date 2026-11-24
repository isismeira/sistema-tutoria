package br.uff.tutoria.gateway.messaging;

import java.time.Instant;

/** Mensagem worker -> gateway. status = CONCLUIDA | ERRO. */
public record RespostaMessage(
        String correlationId,
        String userId,
        String pergunta,
        String resposta,
        String status,
        String erro,
        Integer tentativas,
        Instant respondidaEm) {
}
