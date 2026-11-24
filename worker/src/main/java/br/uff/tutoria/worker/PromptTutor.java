package br.uff.tutoria.worker;

/** Enriquecimento do prompt (passo 1.3): papel de tutor academico + pergunta do aluno. */
public final class PromptTutor {

    public static final String PREFIXO =
            "Levando em conta que você é um tutor acadêmico de Ciência da Computação, "
                    + "responda de forma didática à seguinte pergunta: ";

    private PromptTutor() {
    }

    public static String montar(String pergunta) {
        return PREFIXO + pergunta;
    }
}
