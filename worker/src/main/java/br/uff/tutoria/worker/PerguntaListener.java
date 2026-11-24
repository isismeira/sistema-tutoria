package br.uff.tutoria.worker;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Passos 1.1 e 1.2: consome perguntas.queue (prefetch 1, concorrencia via WORKER_CONCURRENCY) e extrai
 * pergunta/correlationId/userId. Ack automatico: se este metodo lancar, a mensagem vai para a DLQ
 * (default-requeue-rejected=false).
 */
@Component
public class PerguntaListener {

    private static final Logger log = LoggerFactory.getLogger(PerguntaListener.class);

    private final TutorService tutorService;
    private final RespostaPublisher publisher;

    public PerguntaListener(TutorService tutorService, RespostaPublisher publisher) {
        this.tutorService = tutorService;
        this.publisher = publisher;
    }

    @RabbitListener(queues = Topologia.PERGUNTAS_QUEUE, concurrency = "${tutoria.worker.concurrency:2}")
    public void receber(PerguntaMessage mensagem) {
        if (mensagem == null || vazio(mensagem.correlationId()) || vazio(mensagem.pergunta())) {
            throw new AmqpRejectAndDontRequeueException("Pergunta invalida (correlationId/pergunta ausentes)");
        }
        log.info("[{}] pergunta recebida de '{}'", mensagem.correlationId(), mensagem.userId());
        RespostaMessage resposta = tutorService.responder(mensagem);
        publisher.publicar(resposta);
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }
}
