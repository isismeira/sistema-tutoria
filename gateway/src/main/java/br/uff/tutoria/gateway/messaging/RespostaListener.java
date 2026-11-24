package br.uff.tutoria.gateway.messaging;

import br.uff.tutoria.gateway.pergunta.CorrelacaoRegistry;
import br.uff.tutoria.gateway.stream.SseRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** Consome respostas.queue e as empurra para o SSE do usuário dono. */
@Component
public class RespostaListener {

    private static final Logger log = LoggerFactory.getLogger(RespostaListener.class);

    private final SseRegistry sse;
    private final CorrelacaoRegistry correlacoes;

    public RespostaListener(SseRegistry sse, CorrelacaoRegistry correlacoes) {
        this.sse = sse;
        this.correlacoes = correlacoes;
    }

    @RabbitListener(queues = Topologia.RESPOSTAS_QUEUE)
    public void aoReceberResposta(RespostaMessage resposta) {
        if (resposta.userId() == null || resposta.correlationId() == null) {
            log.warn("Resposta sem userId/correlationId descartada: {}", resposta.correlationId());
            return;
        }
        // Fail closed: só entrega se a pergunta é conhecida e o dono registrado é o userId do payload.
        // (Respostas a perguntas feitas antes de um reinício do gateway são descartadas de propósito:
        // senão iriam para quem quer que reutilize aquele username.)
        var dono = correlacoes.dono(resposta.correlationId());
        if (dono.isEmpty() || !dono.get().equals(resposta.userId())) {
            log.warn("Resposta {} descartada: dono desconhecido ou divergente do userId do payload",
                    resposta.correlationId());
            return;
        }
        log.info("Resposta {} ({}) recebida para o usuário {}", resposta.correlationId(), resposta.status(),
                resposta.userId());
        sse.entregar(resposta);
        correlacoes.esquecer(resposta.correlationId()); // aceita (entregue ou em buffer): libera a entrada
    }
}
