package br.uff.tutoria.gateway.web;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Erro de API que vira ProblemDetail (RFC 9457) com {@code detail} em PT-BR. */
public class ApiException extends ErrorResponseException {

    private final HttpHeaders headers = new HttpHeaders();

    private ApiException(HttpStatus status, String titulo, String detalhe, Throwable causa) {
        super(status, ProblemDetail.forStatusAndDetail(status, detalhe), causa);
        setTitle(titulo);
    }

    public static ApiException conflito(String detalhe) {
        return new ApiException(HttpStatus.CONFLICT, "Conflito", detalhe, null);
    }

    public static ApiException naoAutorizado(String detalhe) {
        return new ApiException(HttpStatus.UNAUTHORIZED, "Não autorizado", detalhe, null);
    }

    public static ApiException limiteExcedido(long retryAfterSegundos) {
        ApiException e = new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Limite de perguntas excedido",
                "Você enviou perguntas demais em pouco tempo. Tente novamente em " + retryAfterSegundos + " segundo(s).", null);
        e.headers.set(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSegundos));
        return e;
    }

    public static ApiException brokerIndisponivel(String detalhe, Throwable causa) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Serviço indisponível", detalhe, causa);
    }

    @Override
    public HttpHeaders getHeaders() {
        return headers;
    }
}
