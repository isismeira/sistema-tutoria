package br.uff.tutoria.gateway.config;

import static br.uff.tutoria.gateway.messaging.Topologia.*;

import java.util.Map;

import br.uff.tutoria.gateway.messaging.PerguntaMessage;
import br.uff.tutoria.gateway.messaging.RespostaMessage;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Topologia completa (gateway e worker declaram tudo de forma idêntica, senão
 * o broker responde PRECONDITION_FAILED) e conversor JSON com ids lógicos.
 */
@Configuration(proxyBeanMethods = false)
public class AmqpConfig {

    @Bean
    Declarables topologiaRabbit() {
        DirectExchange perguntasEx = new DirectExchange(PERGUNTAS_EXCHANGE, true, false);
        Queue perguntasQ = QueueBuilder.durable(PERGUNTAS_QUEUE)
                .deadLetterExchange(PERGUNTAS_DLX)
                .deadLetterRoutingKey(PERGUNTAS_DLQ_KEY)
                .build();
        Binding perguntasBinding = BindingBuilder.bind(perguntasQ).to(perguntasEx).with(PERGUNTAS_KEY);

        DirectExchange dlx = new DirectExchange(PERGUNTAS_DLX, true, false);
        Queue dlq = QueueBuilder.durable(PERGUNTAS_DLQ).build();
        Binding dlqBinding = BindingBuilder.bind(dlq).to(dlx).with(PERGUNTAS_DLQ_KEY);

        DirectExchange respostasEx = new DirectExchange(RESPOSTAS_EXCHANGE, true, false);
        Queue respostasQ = QueueBuilder.durable(RESPOSTAS_QUEUE).build();
        Binding respostasBinding = BindingBuilder.bind(respostasQ).to(respostasEx).with(RESPOSTAS_KEY);

        return new Declarables(perguntasEx, perguntasQ, perguntasBinding,
                dlx, dlq, dlqBinding,
                respostasEx, respostasQ, respostasBinding);
    }

    /**
     * Conversor Jackson 3 construído com o JsonMapper do Spring (datas em ISO-8601).
     * O header __TypeId__ usa os ids lógicos "pergunta"/"resposta", nunca o FQN.
     * O Spring Boot aplica este bean ao RabbitTemplate e aos listeners.
     */
    @Bean
    MessageConverter jsonMessageConverter(JsonMapper jsonMapper) {
        JacksonJsonMessageConverter conversor = new JacksonJsonMessageConverter(jsonMapper);
        DefaultJacksonJavaTypeMapper tipos = new DefaultJacksonJavaTypeMapper();
        tipos.setIdClassMapping(Map.of(
                TIPO_PERGUNTA, PerguntaMessage.class,
                TIPO_RESPOSTA, RespostaMessage.class));
        conversor.setJavaTypeMapper(tipos);
        return conversor;
    }
}
