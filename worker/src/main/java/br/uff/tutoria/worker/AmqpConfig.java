package br.uff.tutoria.worker;

import java.util.Map;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.DefaultJacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJavaTypeMapper;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * Topologia (declarada identica a do gateway: argumentos diferentes causam PRECONDITION_FAILED)
 * e conversor JSON. O conversor e um bean {@code MessageConverter}, entao o Spring Boot o aplica
 * automaticamente ao RabbitTemplate e ao container dos listeners.
 */
@Configuration(proxyBeanMethods = false)
public class AmqpConfig {

    @Bean
    DirectExchange perguntasExchange() {
        return ExchangeBuilder.directExchange(Topologia.PERGUNTAS_EXCHANGE).durable(true).build();
    }

    @Bean
    Queue perguntasQueue() {
        return QueueBuilder.durable(Topologia.PERGUNTAS_QUEUE)
                .deadLetterExchange(Topologia.PERGUNTAS_DLX)
                .deadLetterRoutingKey(Topologia.PERGUNTAS_DLQ)
                .build();
    }

    @Bean
    Binding perguntasBinding(Queue perguntasQueue, DirectExchange perguntasExchange) {
        return BindingBuilder.bind(perguntasQueue).to(perguntasExchange).with(Topologia.PERGUNTAS_KEY);
    }

    @Bean
    DirectExchange perguntasDlx() {
        return ExchangeBuilder.directExchange(Topologia.PERGUNTAS_DLX).durable(true).build();
    }

    @Bean
    Queue perguntasDlq() {
        return QueueBuilder.durable(Topologia.PERGUNTAS_DLQ).build();
    }

    @Bean
    Binding perguntasDlqBinding(Queue perguntasDlq, DirectExchange perguntasDlx) {
        return BindingBuilder.bind(perguntasDlq).to(perguntasDlx).with(Topologia.PERGUNTAS_DLQ);
    }

    @Bean
    DirectExchange respostasExchange() {
        return ExchangeBuilder.directExchange(Topologia.RESPOSTAS_EXCHANGE).durable(true).build();
    }

    @Bean
    Queue respostasQueue() {
        return QueueBuilder.durable(Topologia.RESPOSTAS_QUEUE).build();
    }

    @Bean
    Binding respostasBinding(Queue respostasQueue, DirectExchange respostasExchange) {
        return BindingBuilder.bind(respostasQueue).to(respostasExchange).with(Topologia.RESPOSTAS_KEY);
    }

    @Bean
    JacksonJsonMessageConverter jacksonJsonMessageConverter(JsonMapper jsonMapper) {
        JacksonJsonMessageConverter converter = new JacksonJsonMessageConverter(jsonMapper);
        converter.setJavaTypeMapper(typeMapper());
        return converter;
    }

    /** idClassMapping logico: o header __TypeId__ e "pergunta"/"resposta", nunca um nome de classe. */
    static DefaultJacksonJavaTypeMapper typeMapper() {
        DefaultJacksonJavaTypeMapper mapper = new DefaultJacksonJavaTypeMapper();
        mapper.setTypePrecedence(JacksonJavaTypeMapper.TypePrecedence.INFERRED);
        mapper.setIdClassMapping(Map.of(
                Topologia.TIPO_PERGUNTA, PerguntaMessage.class,
                Topologia.TIPO_RESPOSTA, RespostaMessage.class));
        return mapper;
    }
}
