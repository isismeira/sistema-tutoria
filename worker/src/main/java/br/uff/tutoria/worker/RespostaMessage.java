package br.uff.tutoria.worker;

import java.time.Instant;

/** Mensagem publicada em respostas.exchange (chave resposta.pronta). */
public record RespostaMessage(String correlationId, String userId, String pergunta, String resposta,
                              StatusResposta status, String erro, int tentativas, Instant respondidaEm) {

    public static RespostaMessage concluida(PerguntaMessage p, String texto, int tentativas, Instant quando) {
        return new RespostaMessage(p.correlationId(), p.userId(), p.pergunta(), texto,
                StatusResposta.CONCLUIDA, null, tentativas, quando);
    }

    public static RespostaMessage erro(PerguntaMessage p, String mensagemAmigavel, int tentativas, Instant quando) {
        return new RespostaMessage(p.correlationId(), p.userId(), p.pergunta(), null,
                StatusResposta.ERRO, mensagemAmigavel, tentativas, quando);
    }
}
