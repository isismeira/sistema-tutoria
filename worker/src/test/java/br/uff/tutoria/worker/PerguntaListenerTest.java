package br.uff.tutoria.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;

class PerguntaListenerTest {

    private static final PerguntaMessage PERGUNTA = new PerguntaMessage("c-77", "maria", "O que é um grafo?",
            Instant.parse("2026-11-24T16:00:00Z"));

    private final RespostaPublisher publisher = mock(RespostaPublisher.class);

    private PerguntaListener listenerComChatModelQueFalha(RuntimeException erro) {
        ChatModel model = TutorServiceTest.modelo();
        when(model.call(any(Prompt.class))).thenThrow(erro);
        TutorService service = new TutorService(ChatClient.create(model), new RetryProperties(3, 1L),
                Clock.fixed(Instant.parse("2026-11-24T16:00:07Z"), ZoneOffset.UTC));
        return new PerguntaListener(service, publisher);
    }

    @Test
    void publicaRespostaErroMantendoCorrelationIdEUserId() {
        listenerComChatModelQueFalha(ErrosOpenAi.http401()).receber(PERGUNTA);

        ArgumentCaptor<RespostaMessage> captor = ArgumentCaptor.forClass(RespostaMessage.class);
        verify(publisher).publicar(captor.capture());
        RespostaMessage r = captor.getValue();
        assertThat(r.correlationId()).isEqualTo("c-77");
        assertThat(r.userId()).isEqualTo("maria");
        assertThat(r.pergunta()).isEqualTo("O que é um grafo?");
        assertThat(r.status()).isEqualTo(StatusResposta.ERRO);
        assertThat(r.erro()).isNotBlank();
    }

    @Test
    void falhaAoPublicarPropagaParaIrParaDlq() {
        org.mockito.Mockito.doThrow(new AmqpException("sem confirmacao")).when(publisher).publicar(any());

        assertThatThrownBy(() -> listenerComChatModelQueFalha(ErrosOpenAi.http401()).receber(PERGUNTA))
                .isInstanceOf(AmqpException.class);
    }

    @Test
    void mensagemInvalidaVaiParaDlqSemChamarAIa() {
        PerguntaListener listener = listenerComChatModelQueFalha(ErrosOpenAi.http500());
        PerguntaMessage semPergunta = new PerguntaMessage("c-1", "aluno", " ", Instant.now());

        assertThatThrownBy(() -> listener.receber(semPergunta))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verify(publisher, never()).publicar(any());
    }
}
