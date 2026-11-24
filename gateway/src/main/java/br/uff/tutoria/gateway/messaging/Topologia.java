package br.uff.tutoria.gateway.messaging;

/** Nomes da topologia RabbitMQ (idênticos aos do worker; ver contrato). */
public final class Topologia {

    public static final String PERGUNTAS_EXCHANGE = "perguntas.exchange";
    public static final String PERGUNTAS_QUEUE = "perguntas.queue";
    public static final String PERGUNTAS_KEY = "pergunta.nova";

    public static final String PERGUNTAS_DLX = "perguntas.dlx";
    public static final String PERGUNTAS_DLQ = "perguntas.dlq";
    public static final String PERGUNTAS_DLQ_KEY = "perguntas.dlq";

    public static final String RESPOSTAS_EXCHANGE = "respostas.exchange";
    public static final String RESPOSTAS_QUEUE = "respostas.queue";
    public static final String RESPOSTAS_KEY = "resposta.pronta";

    /** Ids lógicos usados no header __TypeId__ (nunca FQN). */
    public static final String TIPO_PERGUNTA = "pergunta";
    public static final String TIPO_RESPOSTA = "resposta";

    private Topologia() {
    }
}
