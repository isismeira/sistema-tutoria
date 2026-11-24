package br.uff.tutoria.worker;

import java.time.Instant;

/** Mensagem recebida do gateway (perguntas.exchange, chave pergunta.nova). */
public record PerguntaMessage(String correlationId, String userId, String pergunta, Instant criadaEm) {
}
