package br.uff.tutoria.worker;

import com.openai.core.http.Headers;
import com.openai.errors.BadRequestException;
import com.openai.errors.InternalServerException;
import com.openai.errors.OpenAIIoException;
import com.openai.errors.RateLimitException;
import com.openai.errors.UnauthorizedException;

/** Fabrica de excecoes reais do SDK openai-java (as mesmas que o ChatModel propaga). */
final class ErrosOpenAi {

    private ErrosOpenAi() {
    }

    static RuntimeException http429() {
        return RateLimitException.builder().headers(Headers.builder().build()).build();
    }

    static RuntimeException http500() {
        return InternalServerException.builder().statusCode(500).headers(Headers.builder().build()).build();
    }

    static RuntimeException http401() {
        return UnauthorizedException.builder().headers(Headers.builder().build()).build();
    }

    static RuntimeException http400() {
        return BadRequestException.builder().headers(Headers.builder().build()).build();
    }

    static RuntimeException timeout() {
        return new OpenAIIoException("Read timed out", new java.net.SocketTimeoutException("Read timed out"));
    }
}
