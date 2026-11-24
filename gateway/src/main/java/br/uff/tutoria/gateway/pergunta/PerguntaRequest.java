package br.uff.tutoria.gateway.pergunta;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Corpo do POST /api/perguntas. O userId NUNCA vem daqui (e sim do JWT). */
public record PerguntaRequest(
        @NotBlank(message = "pergunta é obrigatória")
        @Size(max = 2000, message = "pergunta deve ter no máximo 2000 caracteres")
        String pergunta) {
}
