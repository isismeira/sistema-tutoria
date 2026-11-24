package br.uff.tutoria.gateway.pergunta;

import static br.uff.tutoria.gateway.messaging.Topologia.PERGUNTAS_EXCHANGE;
import static br.uff.tutoria.gateway.messaging.Topologia.PERGUNTAS_KEY;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import br.uff.tutoria.gateway.messaging.PerguntaMessage;
import br.uff.tutoria.gateway.web.ApiException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Publica a pergunta (PERSISTENT) e espera o publisher confirm. Nack, timeout,
 * mensagem devolvida (sem rota) ou broker fora do ar resultam em 503.
 */
@Component
public class PerguntaPublisher {

    private static final Logger log = LoggerFactory.getLogger(PerguntaPublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final long timeoutMs;

    public PerguntaPublisher(RabbitTemplate rabbitTemplate,
            @Value("${tutoria.publicacao.timeout-ms:5000}") long timeoutMs) {
        this.rabbitTemplate = rabbitTemplate;
        this.timeoutMs = timeoutMs;
    }

    public void publicar(PerguntaMessage mensagem) {
        CorrelationData correlacao = new CorrelationData(mensagem.correlationId());
        try {
            rabbitTemplate.convertAndSend(PERGUNTAS_EXCHANGE, PERGUNTAS_KEY, mensagem, m -> {
                m.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
                m.getMessageProperties().setCorrelationId(mensagem.correlationId());
                return m;
            }, correlacao);

            CorrelationData.Confirm confirm = correlacao.getFuture().get(timeoutMs, TimeUnit.MILLISECONDS);
            if (!confirm.isAck()) {
                log.error("Broker recusou (nack) a pergunta {}: {}", mensagem.correlationId(), confirm.getReason());
                throw ApiException.brokerIndisponivel("Não foi possível enfileirar a pergunta. Tente novamente.",
                        null);
            }
            if (correlacao.getReturned() != null) {
                log.error("Pergunta {} devolvida pelo broker (sem rota): {}", mensagem.correlationId(),
                        correlacao.getReturned().getReplyText());
                throw ApiException.brokerIndisponivel("Não foi possível enfileirar a pergunta. Tente novamente.",
                        null);
            }
        } catch (TimeoutException e) {
            log.error("Broker não confirmou a pergunta {} em {} ms", mensagem.correlationId(), timeoutMs);
            throw ApiException.brokerIndisponivel("Não foi possível enfileirar a pergunta. Tente novamente.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.brokerIndisponivel("Publicação interrompida. Tente novamente.", e);
        } catch (ExecutionException | AmqpException e) {
            log.error("Falha ao publicar a pergunta {}", mensagem.correlationId(), e);
            throw ApiException.brokerIndisponivel("Não foi possível enfileirar a pergunta. Tente novamente.", e);
        }
    }
}
