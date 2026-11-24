package br.uff.tutoria.worker;

import java.io.IOException;
import java.util.concurrent.TimeoutException;

import com.openai.errors.OpenAIIoException;
import com.openai.errors.OpenAIRetryableException;
import com.openai.errors.OpenAIServiceException;

/**
 * Decide se uma falha da chamada a IA e transitoria (vale tentar de novo) ou nao.
 *
 * <p>No Spring AI 2.1 o {@code OpenAiChatModel} usa o SDK oficial openai-java e propaga as excecoes
 * {@code com.openai.errors.*} (as classes {@code TransientAiException}/{@code NonTransientAiException} do
 * modulo spring-ai-retry nao fazem parte do classpath). Por isso a classificacao e feita pelo codigo HTTP,
 * por I/O e, por nome simples, tambem para essas duas excecoes caso uma versao futura as reintroduza.
 */
public final class ClassificadorErro {

    public enum Tipo { TRANSITORIO, CREDENCIAL, REQUISICAO, QUOTA, DESCONHECIDO }

    private ClassificadorErro() {
    }

    public static boolean transitorio(Throwable erro) {
        return classificar(erro) == Tipo.TRANSITORIO;
    }

    public static Tipo classificar(Throwable erro) {
        for (Throwable t = erro, ultimo = null; t != null && t != ultimo; ultimo = t, t = t.getCause()) {
            String nome = t.getClass().getSimpleName();
            if (nome.equals("NonTransientAiException")) {
                return Tipo.DESCONHECIDO;
            }
            if (nome.equals("TransientAiException")) {
                return Tipo.TRANSITORIO;
            }
            if (t instanceof OpenAIServiceException http) {
                return porStatus(http);
            }
            if (t instanceof OpenAIIoException || t instanceof OpenAIRetryableException
                    || t instanceof IOException || t instanceof TimeoutException) {
                return Tipo.TRANSITORIO;
            }
        }
        return Tipo.DESCONHECIDO;
    }

    private static Tipo porStatus(OpenAIServiceException http) {
        int status = http.statusCode();
        // 429 por falta de credito nao se resolve esperando 2 s.
        if (status == 429 && "insufficient_quota".equals(http.code().orElse(null))) {
            return Tipo.QUOTA;
        }
        if (status == 429 || status == 408 || status == 409 || status >= 500) {
            return Tipo.TRANSITORIO;
        }
        if (status == 401 || status == 403) {
            return Tipo.CREDENCIAL;
        }
        return Tipo.REQUISICAO;
    }

    /** Mensagem amigavel (PT-BR) para o aluno; nunca expoe chave de API nem stack trace. */
    public static String mensagemAmigavel(Throwable erro, int tentativas) {
        return switch (classificar(erro)) {
            case CREDENCIAL -> "A chave da API da OpenAI não está configurada ou é inválida. "
                    + "Avise o administrador do sistema (variável OPENAI_API_KEY do worker).";
            case QUOTA -> "A conta da OpenAI utilizada pelo sistema está sem créditos ou atingiu o limite de uso. "
                    + "Avise o administrador do sistema.";
            case REQUISICAO -> "O serviço de IA recusou a requisição (pergunta ou modelo inválidos). "
                    + "Reformule a pergunta e tente novamente.";
            case TRANSITORIO -> "O serviço de IA está indisponível ou sobrecarregado no momento "
                    + "(" + tentativas + (tentativas == 1 ? " tentativa" : " tentativas") + "). "
                    + "Tente novamente em alguns instantes.";
            case DESCONHECIDO -> "Não foi possível gerar a resposta devido a um erro inesperado. "
                    + "Tente novamente em alguns instantes.";
        };
    }
}
