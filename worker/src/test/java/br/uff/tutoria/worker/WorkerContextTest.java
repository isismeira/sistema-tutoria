package br.uff.tutoria.worker;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.util.ClassUtils;

/** Sobe o contexto completo (sem broker e sem chave OpenAI reais): prova que NAO ha servidor web. */
@SpringBootTest
@ActiveProfiles("test")
class WorkerContextTest {

    @Autowired
    ApplicationContext context;
    @Autowired
    Environment env;

    @Test
    void naoSobeServidorWeb() {
        assertThat(env.getProperty("spring.main.web-application-type")).isEqualTo("none");
        assertThat(context.getClass().getName()).doesNotContainIgnoringCase("web");
        assertThat(ClassUtils.isPresent("org.springframework.web.context.WebApplicationContext", null)).isFalse();
        for (String tipo : new String[] {"org.apache.catalina.startup.Tomcat", "org.eclipse.jetty.server.Server",
                "io.undertow.Undertow", "reactor.netty.http.server.HttpServer"}) {
            assertThat(ClassUtils.isPresent(tipo, null)).as(tipo).isFalse();
        }
    }

    @Test
    void beansPrincipaisExistem() {
        assertThat(context.getBean(ChatClient.class)).isNotNull();
        assertThat(context.getBean(TutorService.class)).isNotNull();
        assertThat(context.getBean(PerguntaListener.class)).isNotNull();
        assertThat(context.getBean(RabbitTemplate.class).getMessageConverter())
                .isInstanceOf(org.springframework.amqp.support.converter.JacksonJsonMessageConverter.class);
    }

    @Test
    void topologiaDeclaradaConformeContrato() {
        Queue perguntas = context.getBean("perguntasQueue", Queue.class);
        assertThat(perguntas.getName()).isEqualTo("perguntas.queue");
        assertThat(perguntas.isDurable()).isTrue();
        assertThat(perguntas.getArguments())
                .containsEntry("x-dead-letter-exchange", "perguntas.dlx")
                .containsEntry("x-dead-letter-routing-key", "perguntas.dlq")
                .hasSize(2);
        assertThat(context.getBean("perguntasDlq", Queue.class).getArguments()).isEmpty();
        assertThat(context.getBean("respostasQueue", Queue.class).getArguments()).isEmpty();
    }

    @Test
    void datasSaemEmIso8601() {
        tools.jackson.databind.json.JsonMapper mapper = context.getBean(tools.jackson.databind.json.JsonMapper.class);
        assertThat(mapper.writeValueAsString(java.util.Map.of("t", java.time.Instant.parse("2026-11-24T16:00:07Z"))))
                .isEqualTo("{\"t\":\"2026-11-24T16:00:07Z\"}");
    }

    @Test
    void propriedadesDoContrato() {
        assertThat(env.getProperty("spring.rabbitmq.listener.simple.prefetch")).isEqualTo("1");
        assertThat(env.getProperty("spring.rabbitmq.listener.simple.default-requeue-rejected")).isEqualTo("false");
        assertThat(env.getProperty("spring.rabbitmq.publisher-confirm-type")).isEqualTo("correlated");
        assertThat(env.getProperty("spring.ai.retry.max-attempts")).isEqualTo("1");
        assertThat(env.getProperty("spring.ai.openai.max-retries")).isEqualTo("0");
        assertThat(env.getProperty("spring.ai.openai.chat.model")).isEqualTo("gpt-4.1-mini");
        assertThat(env.getProperty("spring.ai.openai.chat.max-completion-tokens")).isEqualTo("1500");
        assertThat(env.getProperty("spring.ai.openai.api-key")).isEqualTo("sk-nao-configurada");
    }
}
