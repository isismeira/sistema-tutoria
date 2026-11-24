package br.uff.tutoria.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Gateway do sistema-tutoria: autenticação JWT, publicação de perguntas no RabbitMQ
 * e entrega das respostas ao front-end via SSE. Este módulo NUNCA chama um LLM.
 */
@SpringBootApplication
@EnableScheduling
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
