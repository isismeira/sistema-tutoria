package br.uff.tutoria.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class RespostaPublisherTest {

    private static final RespostaMessage RESPOSTA = RespostaMessage.concluida(
            new PerguntaMessage("c-9", "aluno", "p?", Instant.parse("2026-11-24T16:00:00Z")),
            "r", 2, Instant.parse("2026-11-24T16:00:07Z"));

    private static RabbitTemplate templateQueConfirma(boolean ack) {
        RabbitTemplate template = mock(RabbitTemplate.class);
        doAnswer(inv -> {
            CorrelationData cd = inv.getArgument(4);
            cd.getFuture().complete(new CorrelationData.Confirm(ack, ack ? null : "sem espaco"));
            return null;
        }).when(template).convertAndSend(any(String.class), any(String.class), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));
        return template;
    }

    @Test
    void publicaNaExchangeDeRespostasComChaveECorrelationData() {
        RabbitTemplate template = templateQueConfirma(true);

        new RespostaPublisher(template).publicar(RESPOSTA);

        ArgumentCaptor<CorrelationData> cd = ArgumentCaptor.forClass(CorrelationData.class);
        verify(template).convertAndSend(eq("respostas.exchange"), eq("resposta.pronta"), eq(RESPOSTA),
                any(MessagePostProcessor.class), cd.capture());
        assertThat(cd.getValue().getId()).isEqualTo("c-9");
    }

    @Test
    void nackDoBrokerLancaExcecao() {
        assertThatThrownBy(() -> new RespostaPublisher(templateQueConfirma(false)).publicar(RESPOSTA))
                .isInstanceOf(AmqpException.class).hasMessageContaining("nack");
    }

    @Test
    void mensagemNaoRoteadaLancaExcecao() {
        RabbitTemplate template = mock(RabbitTemplate.class);
        doAnswer(inv -> {
            CorrelationData cd = inv.getArgument(4);
            cd.setReturned(new org.springframework.amqp.core.ReturnedMessage(
                    new org.springframework.amqp.core.Message(new byte[0]), 312, "NO_ROUTE", "respostas.exchange",
                    "resposta.pronta"));
            cd.getFuture().complete(new CorrelationData.Confirm(true, null));
            return null;
        }).when(template).convertAndSend(any(String.class), any(String.class), any(Object.class),
                any(MessagePostProcessor.class), any(CorrelationData.class));

        assertThatThrownBy(() -> new RespostaPublisher(template).publicar(RESPOSTA))
                .isInstanceOf(AmqpException.class).hasMessageContaining("nao roteada");
    }
}
