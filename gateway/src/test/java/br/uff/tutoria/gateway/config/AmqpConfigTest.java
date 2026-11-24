package br.uff.tutoria.gateway.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import br.uff.tutoria.gateway.messaging.PerguntaMessage;
import br.uff.tutoria.gateway.messaging.RespostaMessage;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.support.converter.MessageConverter;
import tools.jackson.databind.json.JsonMapper;

class AmqpConfigTest {

    private final AmqpConfig config = new AmqpConfig();

    @Test
    void declaraTopologiaIdenticaAoContrato() {
        Declarables d = config.topologiaRabbit();

        List<Exchange> exchanges = d.getDeclarablesByType(Exchange.class);
        assertThat(exchanges).extracting(Exchange::getName)
                .containsExactlyInAnyOrder("perguntas.exchange", "perguntas.dlx", "respostas.exchange");
        assertThat(exchanges).allMatch(e -> e.isDurable() && "direct".equals(e.getType()));

        List<Queue> filas = d.getDeclarablesByType(Queue.class);
        assertThat(filas).extracting(Queue::getName)
                .containsExactlyInAnyOrder("perguntas.queue", "perguntas.dlq", "respostas.queue");
        assertThat(filas).allMatch(Queue::isDurable);
        Queue perguntas = filas.stream().filter(q -> q.getName().equals("perguntas.queue")).findFirst().orElseThrow();
        assertThat(perguntas.getArguments())
                .containsEntry("x-dead-letter-exchange", "perguntas.dlx")
                .containsEntry("x-dead-letter-routing-key", "perguntas.dlq")
                .hasSize(2);
        assertThat(filas.stream().filter(q -> !q.getName().equals("perguntas.queue")))
                .allMatch(q -> q.getArguments().isEmpty());

        assertThat(d.getDeclarablesByType(Binding.class))
                .extracting(Binding::getExchange, Binding::getDestination, Binding::getRoutingKey)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("perguntas.exchange", "perguntas.queue", "pergunta.nova"),
                        org.assertj.core.groups.Tuple.tuple("perguntas.dlx", "perguntas.dlq", "perguntas.dlq"),
                        org.assertj.core.groups.Tuple.tuple("respostas.exchange", "respostas.queue",
                                "resposta.pronta"));
    }

    @Test
    void perguntaSerializaComTypeIdLogicoEDataIso8601() {
        MessageConverter conv = config.jsonMessageConverter(JsonMapper.builder().build());
        PerguntaMessage p = new PerguntaMessage("c-1", "aluno", "O que é escopo?",
                Instant.parse("2026-11-24T16:00:00Z"));

        Message m = conv.toMessage(p, new MessageProperties());

        assertThat(m.getMessageProperties().getHeaders()).containsEntry("__TypeId__", "pergunta");
        assertThat(m.getMessageProperties().getContentType()).isEqualTo("application/json");
        String corpo = new String(m.getBody(), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(corpo).contains("\"criadaEm\":\"2026-11-24T16:00:00Z\"").contains("\"userId\":\"aluno\"");
    }

    @Test
    void respostaDeserializaPeloIdLogicoDoWorker() {
        MessageConverter conv = config.jsonMessageConverter(JsonMapper.builder().build());
        String json = """
                {"correlationId":"c-1","userId":"aluno","pergunta":"p","resposta":"texto","status":"CONCLUIDA",
                 "erro":null,"tentativas":1,"respondidaEm":"2026-11-24T16:00:07Z","campoNovo":"ignorado"}""";
        MessageProperties props = new MessageProperties();
        props.setContentType("application/json");
        props.setHeader("__TypeId__", "resposta");

        Object obj = conv.fromMessage(new Message(json.getBytes(java.nio.charset.StandardCharsets.UTF_8), props));

        assertThat(obj).isInstanceOf(RespostaMessage.class);
        RespostaMessage r = (RespostaMessage) obj;
        assertThat(r.userId()).isEqualTo("aluno");
        assertThat(r.respondidaEm()).isEqualTo(Instant.parse("2026-11-24T16:00:07Z"));
        assertThat(r.tentativas()).isEqualTo(1);
    }
}
