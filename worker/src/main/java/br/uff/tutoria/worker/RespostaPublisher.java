package br.uff.tutoria.worker;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

/**
 * Passo 1.6: publica a resposta em respostas.exchange com publisher confirms.
 * Se o broker nao confirmar (nack, timeout) ou a mensagem nao for roteada (return), lanca
 * {@link AmqpException}: o listener falha e a pergunta original vai para a DLQ.
 */
@Component
public class RespostaPublisher {

    private static final Logger log = LoggerFactory.getLogger(RespostaPublisher.class);
    static final long CONFIRM_TIMEOUT_SEGUNDOS = 5;

    private final RabbitTemplate rabbitTemplate;

    public RespostaPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publicar(RespostaMessage resposta) {
        CorrelationData correlation = new CorrelationData(resposta.correlationId());
        rabbitTemplate.convertAndSend(Topologia.RESPOSTAS_EXCHANGE, Topologia.RESPOSTAS_KEY, resposta, msg -> {
            msg.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            msg.getMessageProperties().setCorrelationId(resposta.correlationId());
            return msg;
        }, correlation);
        try {
            CorrelationData.Confirm confirm = correlation.getFuture().get(CONFIRM_TIMEOUT_SEGUNDOS, TimeUnit.SECONDS);
            if (!confirm.isAck()) {
                throw new AmqpException("Broker recusou (nack) a resposta " + resposta.correlationId()
                        + ": " + confirm.getReason());
            }
            if (correlation.getReturned() != null) {
                throw new AmqpException("Resposta " + resposta.correlationId()
                        + " nao roteada: " + correlation.getReturned().getReplyText());
            }
        }
        catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new AmqpException("Interrompido aguardando confirmacao da resposta " + resposta.correlationId(), ex);
        }
        catch (ExecutionException | TimeoutException ex) {
            throw new AmqpException("Sem confirmacao do broker para a resposta " + resposta.correlationId(), ex);
        }
        log.info("[{}] resposta {} publicada (tentativas={})", resposta.correlationId(), resposta.status(),
                resposta.tentativas());
    }
}
