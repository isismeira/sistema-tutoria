package br.uff.tutoria.gateway.pergunta;

import java.time.Instant;

public record PerguntaAceita(String correlationId, String status, Instant criadaEm) {
}
