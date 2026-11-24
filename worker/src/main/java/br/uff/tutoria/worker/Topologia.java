package br.uff.tutoria.worker;

/** Nomes da topologia RabbitMQ — identicos aos do gateway (contrato). */
public final class Topologia {

    public static final String PERGUNTAS_EXCHANGE = "perguntas.exchange";
    public static final String PERGUNTAS_QUEUE = "perguntas.queue";
    public static final String PERGUNTAS_KEY = "pergunta.nova";
    public static final String PERGUNTAS_DLX = "perguntas.dlx";
    public static final String PERGUNTAS_DLQ = "perguntas.dlq";
    public static final String RESPOSTAS_EXCHANGE = "respostas.exchange";
    public static final String RESPOSTAS_QUEUE = "respostas.queue";
    public static final String RESPOSTAS_KEY = "resposta.pronta";

    /** Valores do header __TypeId__ (nunca FQN, pois os pacotes diferem entre os projetos). */
    public static final String TIPO_PERGUNTA = "pergunta";
    public static final String TIPO_RESPOSTA = "resposta";

    private Topologia() {
    }
}
