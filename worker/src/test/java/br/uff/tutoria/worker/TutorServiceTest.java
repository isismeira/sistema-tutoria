package br.uff.tutoria.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

class TutorServiceTest {

    private static final Instant AGORA = Instant.parse("2026-11-24T16:00:07Z");
    private static final PerguntaMessage PERGUNTA = new PerguntaMessage("c-123", "aluno", "O que é escopo?",
            Instant.parse("2026-11-24T16:00:00Z"));

    private ChatModel chatModel;
    private TutorService service;

    @BeforeEach
    void setUp() {
        chatModel = modelo();
        service = new TutorService(ChatClient.create(chatModel), new RetryProperties(3, 5L),
                Clock.fixed(AGORA, ZoneOffset.UTC));
    }

    /** ChatModel mockado; o ChatClient consulta getOptions() antes de chamar call(Prompt). */
    static ChatModel modelo() {
        ChatModel model = mock(ChatModel.class);
        when(model.getOptions()).thenReturn(ChatOptions.builder().build());
        when(model.getDefaultOptions()).thenReturn(ChatOptions.builder().build());
        return model;
    }

    private static ChatResponse resposta(String texto) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(texto))));
    }

    @Test
    void sucessoNaPrimeiraTentativa() {
        when(chatModel.call(any(Prompt.class))).thenReturn(resposta("Escopo é..."));

        RespostaMessage r = service.responder(PERGUNTA);

        assertThat(r.status()).isEqualTo(StatusResposta.CONCLUIDA);
        assertThat(r.resposta()).isEqualTo("Escopo é...");
        assertThat(r.erro()).isNull();
        assertThat(r.tentativas()).isEqualTo(1);
        assertThat(r.respondidaEm()).isEqualTo(AGORA);
        verify(chatModel, times(1)).call(any(Prompt.class));
    }

    @Test
    void enviaOPromptEnriquecido() {
        when(chatModel.call(any(Prompt.class))).thenReturn(resposta("ok"));

        service.responder(PERGUNTA);

        ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(captor.capture());
        assertThat(captor.getValue().getContents()).isEqualTo(PromptTutor.montar("O que é escopo?"));
    }

    @Test
    void transitorioDuasVezesDepoisSucesso_fazTresChamadas() {
        when(chatModel.call(any(Prompt.class)))
                .thenThrow(ErrosOpenAi.http429())
                .thenThrow(ErrosOpenAi.http500())
                .thenReturn(resposta("Depois de falhar"));

        RespostaMessage r = service.responder(PERGUNTA);

        verify(chatModel, times(3)).call(any(Prompt.class));
        assertThat(r.status()).isEqualTo(StatusResposta.CONCLUIDA);
        assertThat(r.resposta()).isEqualTo("Depois de falhar");
        assertThat(r.tentativas()).isEqualTo(3);
        assertThat(r.correlationId()).isEqualTo("c-123");
        assertThat(r.userId()).isEqualTo("aluno");
    }

    @Test
    void timeoutEhTransitorio() {
        when(chatModel.call(any(Prompt.class))).thenThrow(ErrosOpenAi.timeout()).thenReturn(resposta("ok"));

        RespostaMessage r = service.responder(PERGUNTA);

        verify(chatModel, times(2)).call(any(Prompt.class));
        assertThat(r.status()).isEqualTo(StatusResposta.CONCLUIDA);
        assertThat(r.tentativas()).isEqualTo(2);
    }

    @Test
    void naoTransitorio401_umaChamadaSemRetry_erroAmigavel() {
        when(chatModel.call(any(Prompt.class))).thenThrow(ErrosOpenAi.http401());

        RespostaMessage r = service.responder(PERGUNTA);

        verify(chatModel, times(1)).call(any(Prompt.class));
        assertThat(r.status()).isEqualTo(StatusResposta.ERRO);
        assertThat(r.resposta()).isNull();
        assertThat(r.tentativas()).isEqualTo(1);
        assertThat(r.erro()).contains("chave da API da OpenAI");
        assertThat(r.correlationId()).isEqualTo("c-123");
        assertThat(r.userId()).isEqualTo("aluno");
    }

    @Test
    void naoTransitorio400_umaChamada() {
        when(chatModel.call(any(Prompt.class))).thenThrow(ErrosOpenAi.http400());

        RespostaMessage r = service.responder(PERGUNTA);

        verify(chatModel, times(1)).call(any(Prompt.class));
        assertThat(r.status()).isEqualTo(StatusResposta.ERRO);
    }

    @Test
    void transitorioEsgotado_tresChamadas_erro() {
        when(chatModel.call(any(Prompt.class))).thenThrow(ErrosOpenAi.http500());

        RespostaMessage r = service.responder(PERGUNTA);

        verify(chatModel, times(3)).call(any(Prompt.class));
        assertThat(r.status()).isEqualTo(StatusResposta.ERRO);
        assertThat(r.tentativas()).isEqualTo(3);
        assertThat(r.erro()).contains("indisponível").doesNotContain("Exception");
        assertThat(r.correlationId()).isEqualTo("c-123");
        assertThat(r.userId()).isEqualTo("aluno");
    }

    @Test
    void respeitaMaxTentativasConfigurado() {
        TutorService doisTiros = new TutorService(ChatClient.create(chatModel), new RetryProperties(2, 1L),
                Clock.fixed(AGORA, ZoneOffset.UTC));
        when(chatModel.call(any(Prompt.class))).thenThrow(ErrosOpenAi.http500());

        RespostaMessage r = doisTiros.responder(PERGUNTA);

        verify(chatModel, times(2)).call(any(Prompt.class));
        assertThat(r.tentativas()).isEqualTo(2);
    }
}
