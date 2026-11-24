package br.uff.tutoria.gateway.stream;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;

import br.uff.tutoria.gateway.messaging.RespostaMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.json.JsonMapper;

class SseRegistryTest {

    /** Relógio controlável para testar o TTL do buffer pendente. */
    static class RelogioMutavel extends Clock {
        Instant agora = Instant.parse("2026-11-24T16:00:00Z");

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return agora;
        }
    }

    private final ArrayDeque<GravadorSseEmitter> fila = new ArrayDeque<>();
    private RelogioMutavel clock;
    private SseRegistry registry;

    @BeforeEach
    void setUp() {
        clock = new RelogioMutavel();
        registry = novoRegistry(3);
    }

    private SseRegistry novoRegistry(int maxStreams) {
        return new SseRegistry(JsonMapper.builder().build(), clock, maxStreams) {
            @Override
            protected SseEmitter criarEmitter(long timeoutMs) {
                GravadorSseEmitter g = new GravadorSseEmitter(timeoutMs);
                fila.add(g);
                return g;
            }
        };
    }

    private GravadorSseEmitter conectar(String userId) {
        registry.registrar(userId);
        return fila.peekLast();
    }

    private static RespostaMessage resposta(String corr, String userId) {
        return new RespostaMessage(corr, userId, "O que é escopo?", "texto", "CONCLUIDA", null, 1,
                Instant.parse("2026-11-24T16:00:07Z"));
    }

    @Test
    void enviaEventoConectadoAoAbrir() {
        GravadorSseEmitter a = conectar("alice");
        assertThat(a.eventos).hasSize(1);
        assertThat(a.eventos.get(0)).contains("event:conectado").contains("\"userId\":\"alice\"");
    }

    @Test
    void respostaDoUsuarioBNuncaVaiParaEmitterDoUsuarioA() {
        GravadorSseEmitter a = conectar("alice");
        GravadorSseEmitter b = conectar("bob");

        registry.entregar(resposta("c-1", "bob"));

        assertThat(b.recebeu("event:resposta")).isTrue();
        assertThat(b.recebeu("id:c-1")).isTrue();
        assertThat(a.recebeu("resposta")).isFalse();
        assertThat(a.recebeu("c-1")).isFalse();
    }

    @Test
    void respostaVaiParaTodasAsAbasDoMesmoUsuarioSemCompletarOEmitter() {
        GravadorSseEmitter aba1 = conectar("alice");
        GravadorSseEmitter aba2 = conectar("alice");

        registry.entregar(resposta("c-1", "alice"));
        registry.entregar(resposta("c-2", "alice"));

        assertThat(aba1.recebeu("id:c-1")).isTrue();
        assertThat(aba1.recebeu("id:c-2")).isTrue();
        assertThat(aba2.recebeu("id:c-1")).isTrue();
        assertThat(aba1.completo).isFalse();
        assertThat(aba2.completo).isFalse();
    }

    @Test
    void semEmitterGuardaPendenteEDescarregaNaProximaConexao() {
        registry.entregar(resposta("c-1", "alice"));
        registry.entregar(resposta("c-2", "alice"));
        assertThat(registry.totalPendentes("alice")).isEqualTo(2);

        GravadorSseEmitter a = conectar("alice");

        assertThat(a.eventos.get(0)).contains("event:conectado");
        assertThat(a.eventos.get(1)).contains("id:c-1");
        assertThat(a.eventos.get(2)).contains("id:c-2");
        assertThat(registry.totalPendentes("alice")).isZero();
    }

    @Test
    void pendenteDeUmUsuarioNaoVazaParaOutro() {
        registry.entregar(resposta("c-1", "alice"));
        GravadorSseEmitter b = conectar("bob");
        assertThat(b.recebeu("c-1")).isFalse();
        assertThat(registry.totalPendentes("alice")).isEqualTo(1);
    }

    @Test
    void bufferPendenteEhLimitadoEmVinteDescartandoAsMaisAntigas() {
        for (int i = 1; i <= 25; i++) {
            registry.entregar(resposta("c-" + i, "alice"));
        }
        assertThat(registry.totalPendentes("alice")).isEqualTo(SseRegistry.MAX_PENDENTES);

        GravadorSseEmitter a = conectar("alice");
        assertThat(a.recebeu("id:c-5\n")).isFalse();
        assertThat(a.recebeu("id:c-6\n")).isTrue();
        assertThat(a.recebeu("id:c-25\n")).isTrue();
    }

    @Test
    void pendentesExpiramAposTtl() {
        registry.entregar(resposta("velha", "alice"));
        clock.agora = clock.agora.plus(SseRegistry.TTL_PENDENTES).plusSeconds(1);
        registry.entregar(resposta("nova", "alice"));

        GravadorSseEmitter a = conectar("alice");
        assertThat(a.recebeu("id:velha")).isFalse();
        assertThat(a.recebeu("id:nova")).isTrue();
    }

    @Test
    void emitterComFalhaEhRemovidoERespostaVaiParaOBuffer() {
        GravadorSseEmitter a = conectar("alice");
        a.falhar = true;

        registry.entregar(resposta("c-1", "alice"));

        assertThat(registry.totalEmitters("alice")).isZero();
        assertThat(registry.totalPendentes("alice")).isEqualTo(1);
    }

    @Test
    void heartbeatEnviaPingERemoveEmittersMortos() {
        GravadorSseEmitter viva = conectar("alice");
        GravadorSseEmitter morta = conectar("alice");
        morta.falhar = true;

        registry.heartbeat();

        assertThat(viva.recebeu(":ping")).isTrue();
        assertThat(registry.totalEmitters("alice")).isEqualTo(1);
    }

    @Test
    void desligamentoCompletaTodosOsEmitters() {
        GravadorSseEmitter a = conectar("alice");
        GravadorSseEmitter b = conectar("bob");

        registry.encerrar();

        assertThat(a.completo).isTrue();
        assertThat(b.completo).isTrue();
        assertThat(registry.totalEmitters("alice")).isZero();
    }

    @Test
    void ttlPadraoEDeDezMinutos() {
        assertThat(SseRegistry.TTL_PENDENTES).isEqualTo(Duration.ofMinutes(10));
    }

    @Test
    void acimaDoLimiteDeStreamsCompletaOMaisAntigoEMantemOsNovos() {
        GravadorSseEmitter e1 = conectar("alice");
        GravadorSseEmitter e2 = conectar("alice");
        GravadorSseEmitter e3 = conectar("alice");
        assertThat(registry.totalEmitters("alice")).isEqualTo(3);

        GravadorSseEmitter e4 = conectar("alice");

        assertThat(e1.completo).isTrue();
        // aviso ANTES do complete(), para o cliente parar de vez em vez de reconectar
        assertThat(e1.recebeu("event:substituido")).isTrue();
        assertThat(e1.recebeu("\"motivo\"")).isTrue();
        assertThat(e1.linhaDoTempo).containsSequence("evento:event:substituido", "complete");
        assertThat(e4.recebeu("substituido")).isFalse();
        assertThat(e2.completo || e3.completo || e4.completo).isFalse();
        assertThat(registry.totalEmitters("alice")).isEqualTo(3);

        registry.entregar(resposta("c-1", "alice"));
        assertThat(e1.recebeu("id:c-1")).isFalse();
        assertThat(e4.recebeu("id:c-1")).isTrue();
    }

    @Test
    void limiteDeStreamsEPorUsuario() {
        conectar("alice");
        conectar("alice");
        conectar("alice");
        GravadorSseEmitter bob = conectar("bob");
        assertThat(bob.completo).isFalse();
        assertThat(registry.totalEmitters("alice")).isEqualTo(3);
    }

    @Test
    void timeoutInformadoEPassadoAoEmitter() {
        registry.registrar("alice", 12_345L);
        assertThat(fila.peekLast().timeoutMs).isEqualTo(12_345L);
        registry.registrar("alice");
        assertThat(fila.peekLast().timeoutMs).isZero();
    }

    @Test
    void heartbeatNaoDeixaEntradasVaziasDeUsuarios() {
        GravadorSseEmitter morta = conectar("alice");
        morta.falhar = true;
        registry.heartbeat();
        assertThat(registry.totalUsuariosComEmitter()).isZero();
    }

    @Test
    void clienteLentoNaoSegura_oLockDoUsuario() throws Exception {
        GravadorSseEmitter lento = conectar("alice");
        lento.bloqueio = new java.util.concurrent.CountDownLatch(1);

        Thread entrega = new Thread(() -> registry.entregar(resposta("c-1", "alice")));
        entrega.start();
        assertThat(lento.emEnvio.await(2, java.util.concurrent.TimeUnit.SECONDS)).isTrue();

        // Enquanto o envio ao cliente lento está travado, mesma faixa de lock: registrar/entregar/consultar não esperam.
        java.util.concurrent.CompletableFuture<Void> outras = java.util.concurrent.CompletableFuture.runAsync(() -> {
            registry.registrar("alice");
            registry.totalPendentes("alice");
            registry.entregar(resposta("c-2", "bob")); // sem emitter: vai ao buffer sem esperar o cliente lento
        });
        outras.get(2, java.util.concurrent.TimeUnit.SECONDS); // estoura se o lock estiver preso durante o envio

        lento.bloqueio.countDown();
        entrega.join(2000);
        assertThat(lento.recebeu("id:c-1")).isTrue();
    }

    @Test
    void falhaNoEnvioForaDoLockAindaRemoveOEmitterEGuardaPendente() {
        GravadorSseEmitter a = conectar("alice");
        a.falhar = true;
        registry.entregar(resposta("c-1", "alice"));
        assertThat(registry.totalEmitters("alice")).isZero();
        assertThat(registry.totalPendentes("alice")).isEqualTo(1);
    }
}
