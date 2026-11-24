package br.uff.tutoria.worker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Worker do sistema-tutoria: aplicacao Spring Boot SEM servidor web.
 * Consome perguntas do RabbitMQ, consulta a OpenAI via Spring AI e publica a resposta.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class WorkerApplication {

    public static void main(String[] args) {
        SpringApplication.run(WorkerApplication.class, args);
    }
}
