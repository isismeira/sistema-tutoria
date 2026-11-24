package br.uff.tutoria.gateway.stream;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** SseEmitter de teste: grava o texto de cada evento (formato SSE) em vez de escrever numa resposta HTTP. */
class GravadorSseEmitter extends SseEmitter {

    final List<String> eventos = new ArrayList<>();
    boolean falhar;
    boolean completo;
    /** Se definido, send() bloqueia até a liberação (simula cliente lento). */
    volatile java.util.concurrent.CountDownLatch bloqueio;
    final java.util.concurrent.CountDownLatch emEnvio = new java.util.concurrent.CountDownLatch(1);
    /** Ordem observada entre eventos e complete(). */
    final List<String> linhaDoTempo = new java.util.concurrent.CopyOnWriteArrayList<>();

    final long timeoutMs;

    GravadorSseEmitter(long timeoutMs) {
        super(timeoutMs);
        this.timeoutMs = timeoutMs;
    }

    @Override
    public void send(SseEventBuilder builder) throws IOException {
        if (bloqueio != null) {
            emEnvio.countDown();
            try {
                bloqueio.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        if (falhar) {
            throw new IOException("cliente desconectado");
        }
        StringBuilder sb = new StringBuilder();
        for (ResponseBodyEmitter.DataWithMediaType d : builder.build()) {
            sb.append(d.getData());
        }
        eventos.add(sb.toString());
        linhaDoTempo.add("evento:" + sb.toString().lines().findFirst().orElse(""));
    }

    @Override
    public void complete() {
        completo = true;
        linhaDoTempo.add("complete");
        super.complete();
    }

    boolean recebeu(String trecho) {
        return eventos.stream().anyMatch(e -> e.contains(trecho));
    }
}
