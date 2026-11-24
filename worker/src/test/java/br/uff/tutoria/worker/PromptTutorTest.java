package br.uff.tutoria.worker;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PromptTutorTest {

    @Test
    void usaOTemplateLiteralDaEspecificacao() {
        assertThat(PromptTutor.montar("O que é escopo?")).isEqualTo(
                "Levando em conta que você é um tutor acadêmico de Ciência da Computação, "
                        + "responda de forma didática à seguinte pergunta: O que é escopo?");
    }

    @Test
    void naoAlteraAPerguntaDoAluno() {
        String pergunta = "  Explique {recursão} \n com \"aspas\" e %s  ";
        assertThat(PromptTutor.montar(pergunta)).endsWith(pergunta);
    }
}
