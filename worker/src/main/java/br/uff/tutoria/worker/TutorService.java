package br.uff.tutoria.worker;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.stereotype.Service;

/**
 * Passos 1.3 a 1.5: enriquece o prompt, chama a OpenAI pelo Spring AI {@link ChatClient} e aplica o retry
 * explicito (transitorio: espera e tenta de novo; nao transitorio: desiste de imediato).
 * Nunca lanca por falha da IA: sempre devolve uma {@link RespostaMessage} (CONCLUIDA ou ERRO).
 */
@Service
public class TutorService {

    private static final Logger log = LoggerFactory.getLogger(TutorService.class);

    private final ChatClient chatClient;
    private final RetryTemplate retryTemplate;
    private final int maxTentativas;
    private final Clock clock;

    public TutorService(ChatClient chatClient, RetryProperties props, Clock clock) {
        this.chatClient = chatClient;
        this.maxTentativas = props.maxTentativas();
        this.clock = clock;
        RetryPolicy policy = RetryPolicy.builder()
                .maxRetries(props.maxTentativas() - 1L)
                .delay(Duration.ofMillis(props.intervaloMs()))
                .multiplier(1.0)
                .jitter(Duration.ZERO)
                .predicate(ClassificadorErro::transitorio)
                .build();
        this.retryTemplate = new RetryTemplate(policy);
    }

    public RespostaMessage responder(PerguntaMessage pergunta) {
        String prompt = PromptTutor.montar(pergunta.pergunta());
        AtomicInteger tentativas = new AtomicInteger();
        try {
            String texto = retryTemplate.execute(() -> {
                int n = tentativas.incrementAndGet();
                try {
                    String conteudo = chatClient.prompt().user(prompt).call().content();
                    if (conteudo == null || conteudo.isBlank()) {
                        throw new java.io.IOException("Resposta vazia da IA");
                    }
                    return conteudo;
                }
                catch (Throwable ex) {
                    boolean transitorio = ClassificadorErro.transitorio(ex);
                    log.warn("[{}] tentativa {}/{} falhou ({}): {} - {}", pergunta.correlationId(), n, maxTentativas,
                            transitorio ? "transitorio" : "nao transitorio", ex.getClass().getSimpleName(),
                            resumo(ex));
                    throw ex;
                }
            });
            log.info("[{}] resposta gerada na tentativa {}", pergunta.correlationId(), tentativas.get());
            return RespostaMessage.concluida(pergunta, texto, tentativas.get(), clock.instant());
        }
        catch (RetryException ex) {
            Throwable causa = ex.getLastException() != null ? ex.getLastException() : ex;
            if (Thread.interrupted()) {
                Thread.currentThread().interrupt();
                throw new org.springframework.amqp.ImmediateRequeueAmqpException("Worker interrompido", ex);
            }
            log.error("[{}] sem resposta apos {} tentativa(s): {}", pergunta.correlationId(), tentativas.get(),
                    ClassificadorErro.classificar(causa));
            return RespostaMessage.erro(pergunta, ClassificadorErro.mensagemAmigavel(causa, tentativas.get()),
                    tentativas.get(), clock.instant());
        }
    }

    /** Resumo curto e seguro para log (sem stack trace, sem cabecalhos de autenticacao). */
    private static String resumo(Throwable ex) {
        String msg = ex.getMessage();
        if (msg == null) {
            return "(sem mensagem)";
        }
        msg = msg.replaceAll("sk-[A-Za-z0-9_\\-*.]+", "sk-***");
        return msg.length() > 200 ? msg.substring(0, 200) + "..." : msg;
    }
}
