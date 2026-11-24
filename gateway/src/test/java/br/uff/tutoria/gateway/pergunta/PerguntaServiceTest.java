package br.uff.tutoria.gateway.pergunta;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Clock;

import br.uff.tutoria.gateway.web.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class PerguntaServiceTest {

    private final PerguntaPublisher publisher = mock(PerguntaPublisher.class);
    private final Clock clock = Clock.systemUTC();

    private PerguntaService service(int porUsuario, int global) {
        return new PerguntaService(publisher, new RateLimiter(porUsuario, clock), new RateLimiter(global, clock),
                new CorrelacaoRegistry(), clock);
    }

    private static void assert429(Runnable r) {
        assertThatThrownBy(r::run).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
            assertThat(e.getHeaders().getFirst("Retry-After")).isNotNull();
        });
    }

    @Test
    void orcamentoGlobalLimitaTodosOsUsuariosJuntos() {
        PerguntaService s = service(5, 3);
        s.enfileirar("a", "p1");
        s.enfileirar("b", "p2");
        s.enfileirar("c", "p3");
        assert429(() -> s.enfileirar("d", "p4"));
        verify(publisher, times(3)).publicar(any());
    }

    @Test
    void limitePorUsuarioContinuaValendoSobOGlobal() {
        PerguntaService s = service(2, 100);
        s.enfileirar("a", "p1");
        s.enfileirar("a", "p2");
        assert429(() -> s.enfileirar("a", "p3"));
        s.enfileirar("b", "p1"); // outro usuário segue
    }

    @Test
    void usuarioQueEstouraOPropriolimiteNaoConsomeOOrcamentoGlobal() {
        PerguntaService s = service(1, 3);
        s.enfileirar("abusivo", "p1");
        for (int i = 0; i < 10; i++) {
            assert429(() -> s.enfileirar("abusivo", "spam"));
        }
        s.enfileirar("b", "p"); // global: 1 (abusivo) + 1 = 2 de 3
        s.enfileirar("c", "p");
        assert429(() -> s.enfileirar("d", "p"));
    }

    @Test
    void falhaNaPublicacaoPropagaEEsqueceACorrelacao() {
        CorrelacaoRegistry reg = new CorrelacaoRegistry();
        PerguntaService s = new PerguntaService(publisher, new RateLimiter(5, clock), new RateLimiter(5, clock),
                reg, clock);
        org.mockito.Mockito.doThrow(ApiException.brokerIndisponivel("x", null)).when(publisher).publicar(any());
        assertThatThrownBy(() -> s.enfileirar("a", "p")).isInstanceOf(ApiException.class);
        assertThat(reg.tamanho()).isZero();
    }
}
