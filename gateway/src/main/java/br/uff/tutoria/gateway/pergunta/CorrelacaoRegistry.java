package br.uff.tutoria.gateway.pergunta;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

/**
 * Lembra correlationId -> userId das perguntas publicadas por este gateway, para a checagem
 * de dono ao receber a resposta. Mapa limitado (LRU de inserção): descarta as mais antigas.
 */
@Component
public class CorrelacaoRegistry {

    static final int CAPACIDADE = 10_000;

    private final Map<String, String> donos = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > CAPACIDADE;
        }
    };

    public synchronized void registrar(String correlationId, String userId) {
        donos.put(correlationId, userId);
    }

    public synchronized void esquecer(String correlationId) {
        donos.remove(correlationId);
    }

    public synchronized Optional<String> dono(String correlationId) {
        return Optional.ofNullable(donos.get(correlationId));
    }

    synchronized int tamanho() {
        return donos.size();
    }
}
