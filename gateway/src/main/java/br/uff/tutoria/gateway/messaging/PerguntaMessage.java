package br.uff.tutoria.gateway.messaging;

import java.time.Instant;

/** Mensagem gateway -> worker. {@code userId} vem SEMPRE do subject do JWT. */
public record PerguntaMessage(String correlationId, String userId, String pergunta, Instant criadaEm) {
}
