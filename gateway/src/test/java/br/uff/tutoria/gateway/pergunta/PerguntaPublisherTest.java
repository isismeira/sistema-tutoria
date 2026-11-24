package br.uff.tutoria.gateway.pergunta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Instant;

import br.uff.tutoria.gateway.messaging.PerguntaMessage;
import br.uff.tutoria.gateway.web.ApiException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;

class PerguntaPublisherTest {

    private final RabbitTemplate template = mock(RabbitTemplate.class);
    private final PerguntaMessage msg = new PerguntaMessage("corr-1", "aluno", "O que é escopo?",
            Instant.parse("2026-11-24T16:00:00Z"));

    private void responderCom(java.util.function.Consumer<CorrelationData> acao) {
        doAnswer(inv -> {
            acao.accept(inv.getArgument(4));
            return null;
        }).when(template).convertAndSend(any(String.class), any(String.class), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));
    }

    @Test
    void ackPublicaNoExchangeComChaveEMensagemPersistente() throws Exception {
        responderCom(cd -> cd.getFuture().complete(new CorrelationData.Confirm(true, null)));

        new PerguntaPublisher(template, 1000).publicar(msg);

        ArgumentCaptor<MessagePostProcessor> mpp = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(template).convertAndSend(eq("perguntas.exchange"), eq("pergunta.nova"), eq(msg), mpp.capture(),
                any(CorrelationData.class));
        Message m = mpp.getValue().postProcessMessage(new Message(new byte[0], new MessageProperties()));
        assertThat(m.getMessageProperties().getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(m.getMessageProperties().getCorrelationId()).isEqualTo("corr-1");
    }

    @Test
    void nackViraServicoIndisponivel() {
        responderCom(cd -> cd.getFuture().complete(new CorrelationData.Confirm(false, "motivo-interno-do-broker")));
        assertThat503();
        assertThatThrownBy(() -> new PerguntaPublisher(template, 150).publicar(msg))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getBody().getDetail()).doesNotContain("motivo-interno"));
    }

    @Test
    void timeoutDoConfirmViraServicoIndisponivel() {
        doNothing().when(template).convertAndSend(any(String.class), any(String.class), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        assertThat503(); // future nunca completa; timeout de 150 ms
    }

    @Test
    void mensagemDevolvidaViraServicoIndisponivel() {
        responderCom(cd -> {
            cd.setReturned(new ReturnedMessage(new Message(new byte[0]), 312, "NO_ROUTE", "perguntas.exchange",
                    "pergunta.nova"));
            cd.getFuture().complete(new CorrelationData.Confirm(true, null));
        });
        assertThat503();
    }

    @Test
    void brokerForaDoArViraServicoIndisponivel() {
        doAnswer(inv -> {
            throw new org.springframework.amqp.AmqpConnectException(new java.net.ConnectException("recusada"));
        }).when(template).convertAndSend(any(String.class), any(String.class), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        assertThat503();
    }

    private void assertThat503() {
        assertThatThrownBy(() -> new PerguntaPublisher(template, 150).publicar(msg))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
