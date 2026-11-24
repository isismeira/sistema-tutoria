package br.uff.tutoria.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConversionException;
import tools.jackson.databind.json.JsonMapper;

/** Garante o formato do contrato: __TypeId__ logico, datas ISO-8601 e desserializacao tolerante. */
class MensagensJsonTest {

    private final JacksonJsonMessageConverter converter =
            new AmqpConfig().jacksonJsonMessageConverter(JsonMapper.builder().build());

    @Test
    void serializaRespostaComTypeIdLogicoEDataIso() {
        RespostaMessage r = new RespostaMessage("c-1", "aluno", "p?", "texto", StatusResposta.CONCLUIDA, null, 1,
                Instant.parse("2026-11-24T16:00:07Z"));

        Message msg = converter.toMessage(r, new MessageProperties());

        assertThat(msg.getMessageProperties().getHeaders()).containsEntry("__TypeId__", "resposta");
        assertThat(msg.getMessageProperties().getContentType()).isEqualTo("application/json");
        String json = new String(msg.getBody(), StandardCharsets.UTF_8);
        assertThat(json).contains("\"respondidaEm\":\"2026-11-24T16:00:07Z\"")
                .contains("\"status\":\"CONCLUIDA\"").contains("\"tentativas\":1")
                .contains("\"correlationId\":\"c-1\"");
    }

    @Test
    void desserializaPerguntaDoGatewayMesmoComTypeIdLogico() {
        String json = "{\"correlationId\":\"c-2\",\"userId\":\"aluno\",\"pergunta\":\"O que é escopo?\","
                + "\"criadaEm\":\"2026-11-24T16:00:00Z\"}";
        MessageProperties props = new MessageProperties();
        props.setContentType("application/json");
        props.setHeader("__TypeId__", "pergunta");

        Object obj = converter.fromMessage(new Message(json.getBytes(StandardCharsets.UTF_8), props));

        assertThat(obj).isEqualTo(new PerguntaMessage("c-2", "aluno", "O que é escopo?",
                Instant.parse("2026-11-24T16:00:00Z")));
    }

    @Test
    void jsonInvalidoLancaMessageConversionException() {
        MessageProperties props = new MessageProperties();
        props.setContentType("application/json");
        props.setHeader("__TypeId__", "pergunta");

        assertThatThrownBy(() -> converter.fromMessage(new Message("nao-e-json{".getBytes(StandardCharsets.UTF_8), props)))
                .isInstanceOf(MessageConversionException.class);
    }
}
