package br.uff.tutoria.gateway.stream;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import br.uff.tutoria.gateway.messaging.RespostaMessage;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Registro de streams SSE, um conjunto de emitters por usuário (várias abas por usuário).
 *
 * <p>O stream é POR USUÁRIO e multiplexa muitas respostas ao longo do tempo; por isso o emitter
 * NÃO recebe {@code complete()} após cada resposta. (O passo 3.4 da especificação mostra um
 * {@code complete()} por resposta, o que serve a streams por requisição, não ao stream por
 * usuário exigido como requisito obrigatório.) O emitter só termina por desconexão do cliente,
 * erro de escrita ou desligamento do gateway.
 *
 * <p>Respostas para um usuário sem nenhum emitter aberto ficam num buffer pendente limitado
 * (máx. 20 por usuário, TTL 10 min) e são entregues na próxima conexão. A entrega é
 * at-most-once: se a conexão cair sem o servidor perceber, a resposta pode se perder.
 */
@Component
public class SseRegistry {

    private static final Logger log = LoggerFactory.getLogger(SseRegistry.class);

    static final int MAX_PENDENTES = 20;
    static final Duration TTL_PENDENTES = Duration.ofMinutes(10);

    private record Pendente(RespostaMessage resposta, Instant recebidaEm) {
    }

    private record Conectado(String userId, Instant conectadoEm) {
    }

    private record Substituido(String motivo) {
    }

    private static final int FAIXAS_DE_LOCK = 64;

    /** Emitters por usuário em ordem de abertura (o primeiro é o mais antigo). */
    private final Map<String, List<SseEmitter>> emitters = new ConcurrentHashMap<>();
    private final Map<String, Deque<Pendente>> pendentes = new ConcurrentHashMap<>();
    /** Locks em faixas fixas (hash do userId): serializam entrega/registro por usuário sem crescer com o nº de usuários. */
    private final Object[] locks = new Object[FAIXAS_DE_LOCK];
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final int maxStreamsPorUsuario;

    @Autowired
    public SseRegistry(JsonMapper jsonMapper, Clock clock,
            @Value("${tutoria.sse.max-streams-por-usuario:5}") int maxStreamsPorUsuario) {
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.maxStreamsPorUsuario = maxStreamsPorUsuario;
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new Object();
        }
    }

    /** Fábrica do emitter (timeout em ms; 0 = sem expiração). Sobrescrevível em testes. */
    protected SseEmitter criarEmitter(long timeoutMs) {
        return new SseEmitter(timeoutMs);
    }

    /** Abre um stream sem expiração própria (só termina por desconexão/erro/desligamento). */
    public SseEmitter registrar(String userId) {
        return registrar(userId, 0L);
    }

    /**
     * Abre um stream para o usuário: envia {@code conectado} e descarrega pendências.
     *
     * @param timeoutMs duração máxima do stream (o controller passa o tempo restante do JWT, para o
     *                  stream terminar junto com o token); 0 = sem expiração.
     *                  Acima do limite de streams por usuário, o emitter MAIS ANTIGO é completado,
     *                  para que um reload da página nunca bloqueie o usuário.
     */
    public SseEmitter registrar(String userId, long timeoutMs) {
        SseEmitter emitter = criarEmitter(timeoutMs);
        Runnable remover = () -> remover(userId, emitter);
        emitter.onCompletion(remover);
        emitter.onTimeout(() -> {
            remover.run();
            emitter.complete(); // encerra o stream limpamente (sem AsyncRequestTimeoutException)
        });
        emitter.onError(t -> remover.run());

        // O emitter ainda não é visível a outras threads: o "conectado" sai sempre primeiro.
        try {
            emitter.send(SseEmitter.event().name("conectado").data(json(new Conectado(userId, clock.instant()))));
        } catch (IOException | IllegalStateException e) {
            return emitter;
        }

        // Sob o lock só mexemos em estruturas em memória; NENHUMA escrita em emitter acontece aqui dentro.
        List<SseEmitter> expulsos = new ArrayList<>();
        List<RespostaMessage> pendentesDoUsuario;
        synchronized (lock(userId)) {
            emitters.compute(userId, (k, lista) -> {
                List<SseEmitter> nova = lista != null ? lista : new CopyOnWriteArrayList<>();
                nova.add(emitter);
                while (nova.size() > maxStreamsPorUsuario) {
                    expulsos.add(nova.remove(0));
                }
                return nova;
            });
            pendentesDoUsuario = drenarPendentes(userId);
        }

        for (SseEmitter antigo : expulsos) {
            log.info("Usuário {} excedeu {} streams: encerrando o mais antigo", userId, maxStreamsPorUsuario);
            try {
                // Avisa antes de fechar: o cliente para de vez (sem reconectar) em vez de gerar ping-pong de abas.
                antigo.send(SseEmitter.event().name("substituido").data(json(new Substituido(
                        "Limite de " + maxStreamsPorUsuario + " streams por usuário excedido; "
                                + "este foi encerrado porque abriram outro."))));
            } catch (IOException | RuntimeException e) {
                log.debug("Falha ao avisar emitter substituído: {}", e.toString());
            }
            try {
                antigo.complete();
            } catch (RuntimeException e) {
                log.debug("Falha ao completar emitter antigo", e);
            }
        }

        for (int i = 0; i < pendentesDoUsuario.size(); i++) {
            if (!enviarResposta(emitter, pendentesDoUsuario.get(i))) {
                remover(userId, emitter);
                devolverPendentes(userId, pendentesDoUsuario.subList(i, pendentesDoUsuario.size()));
                break;
            }
        }
        log.info("Stream SSE aberto para {} (abertos: {})", userId, emitters.getOrDefault(userId, List.of()).size());
        return emitter;
    }

    /**
     * Entrega a resposta somente aos emitters do usuário dono; sem emitter, guarda no buffer.
     * O lock do usuário protege apenas o snapshot e o buffer; as escritas nos emitters (que podem
     * demorar com clientes lentos) acontecem fora dele.
     */
    public void entregar(RespostaMessage resposta) {
        String userId = resposta.userId();
        Set<SseEmitter> tentados = Collections.newSetFromMap(new IdentityHashMap<>());
        boolean entregue = false;
        while (true) {
            List<SseEmitter> alvo = new ArrayList<>();
            synchronized (lock(userId)) {
                for (SseEmitter e : emitters.getOrDefault(userId, List.of())) {
                    if (!tentados.contains(e)) {
                        alvo.add(e);
                    }
                }
                if (alvo.isEmpty()) {
                    if (!entregue) {
                        guardarPendente(userId, resposta); // atômico com o snapshot vazio: nenhum connect se perde
                    }
                    return;
                }
            }
            for (SseEmitter emitter : alvo) {
                tentados.add(emitter);
                if (enviarResposta(emitter, resposta)) {
                    entregue = true;
                } else {
                    remover(userId, emitter);
                }
            }
            if (entregue) {
                return;
            }
        }
    }

    /** Heartbeat {@code : ping}; remove emitters cujo cliente já foi embora. */
    @Scheduled(fixedRateString = "${tutoria.sse.heartbeat-ms:20000}",
            initialDelayString = "${tutoria.sse.heartbeat-ms:20000}")
    public void heartbeat() {
        emitters.forEach((userId, conjunto) -> {
            for (SseEmitter emitter : List.copyOf(conjunto)) {
                try {
                    emitter.send(SseEmitter.event().comment("ping"));
                } catch (IOException | IllegalStateException e) {
                    remover(userId, emitter);
                }
            }
        });
        limparPendentesExpirados();
        // Faxina: entradas de usuário sem nenhum emitter (remover() já tira as vazias; aqui por garantia).
        emitters.keySet().forEach(userId -> emitters.computeIfPresent(userId, (k, l) -> l.isEmpty() ? null : l));
    }

    /**
     * O shutdown gracioso do Tomcat espera as requisições ativas (streams SSE nunca terminam sozinhos,
     * o que travaria o desligamento por 30 s). Por isso os emitters são completados já no
     * {@link ContextClosedEvent}, antes de o servidor web parar; {@code @PreDestroy} fica como rede de segurança.
     */
    @EventListener(ContextClosedEvent.class)
    public void aoFecharContexto() {
        encerrar();
    }

    @PreDestroy
    public void encerrar() {
        List<SseEmitter> todos = new ArrayList<>();
        emitters.values().forEach(todos::addAll);
        emitters.clear();
        for (SseEmitter emitter : todos) {
            try {
                emitter.complete();
            } catch (RuntimeException e) {
                log.debug("Falha ao completar emitter no desligamento", e);
            }
        }
    }

    int totalEmitters(String userId) {
        return emitters.getOrDefault(userId, List.of()).size();
    }

    int totalPendentes(String userId) {
        synchronized (lock(userId)) {
            Deque<Pendente> fila = pendentes.get(userId);
            return fila == null ? 0 : fila.size();
        }
    }

    int totalUsuariosComEmitter() {
        return emitters.size();
    }

    // ---- internos ----

    private Object lock(String userId) {
        return locks[Math.floorMod(userId.hashCode(), locks.length)];
    }

    private void remover(String userId, SseEmitter emitter) {
        emitters.computeIfPresent(userId, (k, lista) -> {
            lista.remove(emitter);
            return lista.isEmpty() ? null : lista;
        });
    }

    private boolean enviarResposta(SseEmitter emitter, RespostaMessage resposta) {
        try {
            emitter.send(SseEmitter.event().name("resposta").id(resposta.correlationId()).data(json(resposta)));
            return true;
        } catch (IOException | IllegalStateException e) {
            log.debug("Falha ao enviar resposta {} ao emitter: {}", resposta.correlationId(), e.toString());
            return false;
        }
    }

    private void guardarPendente(String userId, RespostaMessage resposta) {
        Deque<Pendente> fila = pendentes.computeIfAbsent(userId, k -> new ArrayDeque<>());
        Instant agora = clock.instant();
        podarExpirados(fila, agora);
        while (fila.size() >= MAX_PENDENTES) {
            Pendente descartada = fila.pollFirst();
            log.warn("Buffer pendente cheio para {}: descartando resposta {}", userId,
                    descartada.resposta().correlationId());
        }
        fila.addLast(new Pendente(resposta, agora));
        log.info("Usuário {} sem stream aberto: resposta {} guardada (pendentes: {})", userId,
                resposta.correlationId(), fila.size());
    }

    /** Retira (e devolve em ordem) as pendências não expiradas do usuário. Chamar com o lock do usuário. */
    private List<RespostaMessage> drenarPendentes(String userId) {
        Deque<Pendente> fila = pendentes.remove(userId);
        if (fila == null) {
            return List.of();
        }
        podarExpirados(fila, clock.instant());
        List<RespostaMessage> lista = new ArrayList<>();
        fila.forEach(p -> lista.add(p.resposta()));
        return lista;
    }

    /** Recoloca no INÍCIO do buffer as respostas que não puderam ser enviadas (mantém a ordem). */
    private void devolverPendentes(String userId, List<RespostaMessage> restantes) {
        synchronized (lock(userId)) {
            Deque<Pendente> fila = pendentes.computeIfAbsent(userId, k -> new ArrayDeque<>());
            Instant agora = clock.instant();
            List<RespostaMessage> copia = new ArrayList<>(restantes);
            for (int i = copia.size() - 1; i >= 0; i--) {
                fila.addFirst(new Pendente(copia.get(i), agora));
            }
            while (fila.size() > MAX_PENDENTES) {
                fila.pollLast();
            }
        }
    }

    private void podarExpirados(Deque<Pendente> fila, Instant agora) {
        while (!fila.isEmpty() && fila.peekFirst().recebidaEm().plus(TTL_PENDENTES).isBefore(agora)) {
            fila.pollFirst();
        }
    }

    private void limparPendentesExpirados() {
        Instant agora = clock.instant();
        for (String userId : List.copyOf(pendentes.keySet())) {
            synchronized (lock(userId)) {
                Deque<Pendente> fila = pendentes.get(userId);
                if (fila != null) {
                    podarExpirados(fila, agora);
                    if (fila.isEmpty()) {
                        pendentes.remove(userId);
                    }
                }
            }
        }
    }

    private String json(Object valor) {
        try {
            return jsonMapper.writeValueAsString(valor);
        } catch (JacksonException e) {
            throw new IllegalStateException("Falha ao serializar evento SSE", e);
        }
    }
}
