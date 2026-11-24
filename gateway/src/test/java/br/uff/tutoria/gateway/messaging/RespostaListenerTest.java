package br.uff.tutoria.gateway.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Instant;

import br.uff.tutoria.gateway.pergunta.CorrelacaoRegistry;
import br.uff.tutoria.gateway.stream.SseRegistry;
import org.junit.jupiter.api.Test;

class RespostaListenerTest {

    private final SseRegistry sse = mock(SseRegistry.class);
    private final CorrelacaoRegistry correlacoes = new CorrelacaoRegistry();
    private final RespostaListener listener = new RespostaListener(sse, correlacoes);

    private static RespostaMessage resp(String corr, String user) {
        return new RespostaMessage(corr, user, "p", "r", "CONCLUIDA", null, 1, Instant.now());
    }

    @Test
    void descartaQuandoDonoRegistradoDifereDoPayload() {
        correlacoes.registrar("c-1", "alice");
        listener.aoReceberResposta(resp("c-1", "mallory"));
        verify(sse, never()).entregar(any());
    }

    @Test
    void entregaQuandoDonoConfere() {
        correlacoes.registrar("c-1", "alice");
        RespostaMessage r = resp("c-1", "alice");
        listener.aoReceberResposta(r);
        verify(sse).entregar(r);
    }

    @Test
    void descartaQuandoCorrelacaoDesconhecida_failClosed() {
        listener.aoReceberResposta(resp("desconhecida", "alice"));
        verify(sse, never()).entregar(any());
    }

    @Test
    void esquecePerguntaDepoisDeAceitarAResposta() {
        correlacoes.registrar("c-1", "alice");
        listener.aoReceberResposta(resp("c-1", "alice"));
        assertThat(correlacoes.dono("c-1")).isEmpty();
        // reentrega duplicada do broker não é entregue de novo
        listener.aoReceberResposta(resp("c-1", "alice"));
        verify(sse, times(1)).entregar(any());
    }

    @Test
    void naoEsqueceQuandoDonoDiverge() {
        correlacoes.registrar("c-1", "alice");
        listener.aoReceberResposta(resp("c-1", "mallory"));
        assertThat(correlacoes.dono("c-1")).contains("alice");
    }
}
