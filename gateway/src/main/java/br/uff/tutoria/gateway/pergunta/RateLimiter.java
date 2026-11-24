package br.uff.tutoria.gateway.pergunta;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Janela deslizante de 60 s por chave (usuário, IP ou uma chave constante para orçamento global).
 * Todas as operações por chave são atômicas via {@code ConcurrentHashMap.compute*}, o que permite
 * remover buckets vazios em {@link #limpar()} sem corrida com {@link #tentar(String)}.
 */
public class RateLimiter {

    private static final long JANELA_MS = 60_000L;

    private final Map<String, Deque<Long>> porChave = new ConcurrentHashMap<>();
    private final int limite;
    private final Clock clock;

    public RateLimiter(int limite, Clock clock) {
        this.limite = limite;
        this.clock = clock;
    }

    /** @return 0 se permitido (e consome uma vaga); senão, segundos até liberar (>= 1). */
    public long tentar(String chave) {
        long agora = clock.millis();
        long[] resultado = {0L};
        porChave.compute(chave, (k, marcas) -> {
            Deque<Long> fila = marcas != null ? marcas : new ArrayDeque<>();
            podar(fila, agora);
            if (fila.size() >= limite) {
                long esperaMs = JANELA_MS - (agora - fila.peekFirst());
                resultado[0] = Math.max(1L, (esperaMs + 999) / 1000);
            } else {
                fila.addLast(agora);
            }
            return fila;
        });
        return resultado[0];
    }

    /** Remove buckets sem marcas dentro da janela (chamado periodicamente). */
    public void limpar() {
        long agora = clock.millis();
        for (String chave : java.util.List.copyOf(porChave.keySet())) {
            porChave.computeIfPresent(chave, (k, fila) -> {
                podar(fila, agora);
                return fila.isEmpty() ? null : fila;
            });
        }
    }

    int tamanho() {
        return porChave.size();
    }

    private static void podar(Deque<Long> fila, long agora) {
        while (!fila.isEmpty() && agora - fila.peekFirst() >= JANELA_MS) {
            fila.pollFirst();
        }
    }
}
