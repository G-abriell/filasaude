package br.com.filasaude.controllers;

import br.com.filasaude.entities.Atendimento;
import br.com.filasaude.entities.Fila;
import br.com.filasaude.entities.Paciente;
import br.com.filasaude.entities.Usuario;
import br.com.filasaude.entities.enums.Prioridade;
import br.com.filasaude.entities.enums.StatusAtendimento;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AtendimentoControllerIntegrationTest extends ControllerIntegrationTest {

    private static final String ORIGEM_GUICHE = "http://localhost/atendimentos/guiche";

    private Usuario recepcao;
    private Usuario medico;
    private Usuario outroMedico;
    private Fila clinico;
    private Paciente ana;

    @BeforeEach
    void prepararDados() {
        recepcao = criarUsuario("Rita Recepção", "RECEPCAO");
        medico = criarUsuario("Dra Carla", "PROFISSIONAL_DE_SAUDE");
        outroMedico = criarUsuario("Dr Paulo", "PROFISSIONAL_DE_SAUDE");
        clinico = criarFila("Clínico Geral", "C", true);
        ana = criarPaciente("Ana Souza", "11122233344", 30);
    }

    private Atendimento recarregar(Atendimento atendimento) {
        return atendimentoRepository.findById(atendimento.getId()).orElseThrow();
    }

    // ---------- Segurança ----------

    @Test
    @DisplayName("Sem login, o sistema redireciona para a tela de login")
    void semLoginRedirecionaParaLogin() throws Exception {
        mockMvc.perform(get("/atendimentos"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    @DisplayName("POST sem token CSRF é recusado")
    void emitirSenhaSemCsrfERecusado() throws Exception {
        mockMvc.perform(post("/atendimentos").with(logado(recepcao))
                        .param("pacienteId", ana.getId().toString())
                        .param("filaId", clinico.getId().toString()))
                .andExpect(status().isForbidden());

        assertFalse(atendimentoRepository.existsByPacienteId(ana.getId()));
    }

    @Test
    @DisplayName("Profissional de saúde não emite senha (função da recepção)")
    void profissionalNaoEmiteSenha() throws Exception {
        mockMvc.perform(post("/atendimentos").with(logado(medico)).with(csrf())
                        .param("pacienteId", ana.getId().toString())
                        .param("filaId", clinico.getId().toString()))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/acesso-negado"));

        assertFalse(atendimentoRepository.existsByPacienteId(ana.getId()));
    }

    @Test
    @DisplayName("Recepção não acessa o prontuário (resumo clínico)")
    void recepcaoNaoAcessaResumoClinico() throws Exception {
        Atendimento atendimento = criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);

        mockMvc.perform(get("/atendimentos/{id}/resumo", atendimento.getId()).with(logado(recepcao)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Recepção não acessa o guichê do profissional")
    void recepcaoNaoAcessaGuiche() throws Exception {
        mockMvc.perform(get("/atendimentos/guiche").with(logado(recepcao)))
                .andExpect(status().isForbidden());
    }

    // ---------- Recepção ----------

    @Test
    @DisplayName("Recepção abre a tela de emissão de senha")
    void recepcaoAbreFormularioDeEmissao() throws Exception {
        mockMvc.perform(get("/atendimentos/novo").with(logado(recepcao)).param("pacienteId", ana.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("atendimentos/form"))
                .andExpect(model().attribute("pacienteId", ana.getId()))
                .andExpect(model().attributeExists("pacientes", "filas", "prioridades"));
    }

    @Test
    @DisplayName("Recepção emite senha e o paciente entra na fila")
    void recepcaoEmiteSenha() throws Exception {
        mockMvc.perform(post("/atendimentos").with(logado(recepcao)).with(csrf())
                        .param("pacienteId", ana.getId().toString())
                        .param("filaId", clinico.getId().toString())
                        .param("prioridade", "GESTANTE"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/atendimentos/novo"))
                .andExpect(flash().attribute("senhaGerada", "C001"))
                .andExpect(flash().attribute("senhaPaciente", "Ana Souza"))
                .andExpect(flash().attribute("senhaPrioridade", Prioridade.GESTANTE.getDescricao()));

        assertTrue(atendimentoRepository.existsByPacienteIdAndStatusIn(ana.getId(), StatusAtendimento.ATIVOS));
    }

    @Test
    @DisplayName("Emitir senha em fila inativa volta para a origem com a mensagem de erro")
    void emitirSenhaEmFilaInativaVoltaComErro() throws Exception {
        Fila inativa = criarFila("Exames", "E", false);

        mockMvc.perform(post("/atendimentos").with(logado(recepcao)).with(csrf())
                        .header("Referer", "http://localhost/atendimentos/novo?pacienteId=" + ana.getId())
                        .param("pacienteId", ana.getId().toString())
                        .param("filaId", inativa.getId().toString()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/atendimentos/novo?pacienteId=" + ana.getId()))
                .andExpect(flash().attribute("erro", "A fila Exames está inativa."));

        assertFalse(atendimentoRepository.existsByPacienteId(ana.getId()));
    }

    @Test
    @DisplayName("Paciente que já está na fila não recebe segunda senha")
    void naoEmiteSegundaSenhaParaPacienteNaFila() throws Exception {
        criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);

        mockMvc.perform(post("/atendimentos").with(logado(recepcao)).with(csrf())
                        .param("pacienteId", ana.getId().toString())
                        .param("filaId", clinico.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("erro"))
                .andExpect(model().attribute("mensagem", containsString("já possui um atendimento em andamento")));
    }

    @Test
    @DisplayName("Emitir senha para paciente inexistente responde 404")
    void emitirSenhaParaPacienteInexistente() throws Exception {
        mockMvc.perform(post("/atendimentos").with(logado(recepcao)).with(csrf())
                        .param("pacienteId", "999999")
                        .param("filaId", clinico.getId().toString()))
                .andExpect(status().isNotFound())
                .andExpect(view().name("erro"));
    }

    @Test
    @DisplayName("Lista do dia filtra por fila")
    void listaDoDiaFiltraPorFila() throws Exception {
        criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);
        Fila exames = criarFila("Exames", "E", true);
        criarAtendimento(criarPaciente("Bruno", "55566677788", 40), exames, Prioridade.NORMAL, 1);

        mockMvc.perform(get("/atendimentos").with(logado(recepcao)).param("filaId", clinico.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("atendimentos/lista"))
                .andExpect(model().attribute("atendimentos", hasSize(1)))
                .andExpect(model().attributeExists("filas", "filasAtivas", "profissionais"));
    }

    @Test
    @DisplayName("Recepção cancela senha aguardando")
    void recepcaoCancelaSenha() throws Exception {
        Atendimento atendimento = criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);

        mockMvc.perform(post("/atendimentos/{id}/cancelar", atendimento.getId()).with(logado(recepcao)).with(csrf()))
                .andExpect(redirectedUrl("/atendimentos"))
                .andExpect(flash().attribute("sucesso", "Atendimento cancelado."));

        assertEquals(StatusAtendimento.CANCELADO, recarregar(atendimento).getStatus());
    }

    @Test
    @DisplayName("Recepção chama em contingência em nome de um profissional")
    void recepcaoChamaEmNomeDeProfissional() throws Exception {
        Atendimento atendimento = criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);

        mockMvc.perform(post("/atendimentos/chamar-em-nome-de").with(logado(recepcao)).with(csrf())
                        .param("profissionalId", medico.getId().toString())
                        .param("guiche", "Sala 3"))
                .andExpect(redirectedUrl("/atendimentos"))
                .andExpect(flash().attribute("sucesso", containsString("chamada em nome de Dra Carla")));

        Atendimento chamado = recarregar(atendimento);
        assertEquals(StatusAtendimento.CHAMADO, chamado.getStatus());
        assertEquals(medico.getId(), chamado.getAtendente().getId());
        assertEquals(recepcao.getId(), chamado.getChamadoPor().getId());
    }

    @Test
    @DisplayName("Contingência em nome de quem não é profissional de saúde é recusada")
    void contingenciaEmNomeDeRecepcionistaERecusada() throws Exception {
        criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);
        Usuario outraRecepcao = criarUsuario("Outra Recepção", "RECEPCAO");

        mockMvc.perform(post("/atendimentos/chamar-em-nome-de").with(logado(recepcao)).with(csrf())
                        .header("Referer", "http://localhost/atendimentos")
                        .param("profissionalId", outraRecepcao.getId().toString()))
                .andExpect(redirectedUrl("/atendimentos"))
                .andExpect(flash().attribute("erro", containsString("não é um profissional de saúde")));
    }

    // ---------- Profissional de saúde ----------

    @Test
    @DisplayName("Guichê mostra a fila e o guichê guardado na sessão")
    void guicheMostraFila() throws Exception {
        criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);

        mockMvc.perform(get("/atendimentos/guiche").with(logado(medico))
                        .sessionAttr("guicheAtendimento", "Sala 9")
                        .param("filaId", clinico.getId().toString()))
                .andExpect(status().isOk())
                .andExpect(view().name("atendimentos/guiche"))
                .andExpect(model().attribute("aguardando", hasSize(1)))
                .andExpect(model().attribute("totalAguardando", 1))
                .andExpect(model().attribute("guicheAtual", "Sala 9"))
                .andExpect(model().attribute("usuarioLogadoId", medico.getId()))
                .andExpect(model().attribute("isAdmin", false));
    }

    @Test
    @DisplayName("Fluxo completo: chamar, rechamar, iniciar e finalizar")
    void fluxoCompletoDoAtendimento() throws Exception {
        Atendimento atendimento = criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);
        String id = atendimento.getId().toString();

        mockMvc.perform(post("/atendimentos/chamar").with(logado(medico)).with(csrf())
                        .param("filaId", clinico.getId().toString()).param("guiche", " Sala 1 "))
                .andExpect(redirectedUrl("/atendimentos/guiche?filaId=" + clinico.getId()))
                .andExpect(flash().attribute("sucesso", "Senha C001 (Ana Souza) chamada."))
                .andExpect(request().sessionAttribute("guicheAtendimento", "Sala 1"));
        assertEquals(StatusAtendimento.CHAMADO, recarregar(atendimento).getStatus());

        mockMvc.perform(post("/atendimentos/{id}/rechamar", id).with(logado(medico)).with(csrf()).param("guiche", "Sala 2"))
                .andExpect(redirectedUrl("/atendimentos/guiche"))
                .andExpect(flash().attribute("sucesso", "Senha C001 chamada novamente no painel."));
        assertEquals("Sala 2", recarregar(atendimento).getGuiche());

        mockMvc.perform(post("/atendimentos/{id}/iniciar", id).with(logado(medico)).with(csrf()))
                .andExpect(redirectedUrl("/atendimentos/guiche"));
        assertEquals(StatusAtendimento.EM_ATENDIMENTO, recarregar(atendimento).getStatus());

        mockMvc.perform(post("/atendimentos/{id}/finalizar", id).with(logado(medico)).with(csrf())
                        .param("observacao", "Quadro estável")
                        .param("prescricao", "Dipirona 500mg")
                        .param("encaminhamento", "Alta liberada"))
                .andExpect(redirectedUrl("/atendimentos/guiche"));

        Atendimento finalizado = recarregar(atendimento);
        assertEquals(StatusAtendimento.FINALIZADO, finalizado.getStatus());
        assertEquals("Dipirona 500mg", finalizado.getPrescricao());

        mockMvc.perform(get("/atendimentos/{id}/resumo", id).with(logado(medico)))
                .andExpect(status().isOk())
                .andExpect(view().name("atendimentos/resumo"))
                .andExpect(model().attributeExists("atendimento"));
    }

    @Test
    @DisplayName("Chamar paciente específico da lista de espera")
    void chamarPorId() throws Exception {
        Atendimento atendimento = criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);

        mockMvc.perform(post("/atendimentos/{id}/chamar", atendimento.getId()).with(logado(medico)).with(csrf())
                        .param("guiche", "Sala 5"))
                .andExpect(redirectedUrl("/atendimentos/guiche"));

        assertEquals("Sala 5", recarregar(atendimento).getGuiche());
    }

    @Test
    @DisplayName("Chamar próximo sem pacientes aguardando mostra o aviso")
    void chamarProximoSemPacientes() throws Exception {
        mockMvc.perform(post("/atendimentos/chamar").with(logado(medico)).with(csrf())
                        .header("Referer", ORIGEM_GUICHE))
                .andExpect(redirectedUrl("/atendimentos/guiche"))
                .andExpect(flash().attribute("erro", "Nenhum paciente aguardando na fila no momento."));
    }

    @Test
    @DisplayName("Outro profissional não pode iniciar o atendimento chamado por um colega")
    void outroProfissionalNaoIniciaAtendimento() throws Exception {
        Atendimento atendimento = criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);
        atendimento.chamar(medico, "Sala 1");

        mockMvc.perform(post("/atendimentos/{id}/iniciar", atendimento.getId()).with(logado(outroMedico)).with(csrf())
                        .header("Referer", ORIGEM_GUICHE))
                .andExpect(redirectedUrl("/atendimentos/guiche"))
                .andExpect(flash().attribute("erro", containsString("Apenas o profissional responsável")));

        assertEquals(StatusAtendimento.CHAMADO, recarregar(atendimento).getStatus());
    }

    @Test
    @DisplayName("Não comparecimento registrado pela lista do dia volta para a lista")
    void naoComparecimentoVoltaParaALista() throws Exception {
        Atendimento atendimento = criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);
        atendimento.chamar(medico, null);

        mockMvc.perform(post("/atendimentos/{id}/nao-compareceu", atendimento.getId()).with(logado(recepcao)).with(csrf())
                        .param("retorno", "lista"))
                .andExpect(redirectedUrl("/atendimentos"));

        assertEquals(StatusAtendimento.NAO_COMPARECEU, recarregar(atendimento).getStatus());
    }

    @Test
    @DisplayName("Não comparecimento de quem ainda aguarda é recusado")
    void naoComparecimentoDeQuemAguarda() throws Exception {
        Atendimento atendimento = criarAtendimento(ana, clinico, Prioridade.NORMAL, 1);

        mockMvc.perform(post("/atendimentos/{id}/nao-compareceu", atendimento.getId()).with(logado(medico)).with(csrf())
                        .param("filaId", clinico.getId().toString())
                        .header("Referer", ORIGEM_GUICHE))
                .andExpect(redirectedUrl("/atendimentos/guiche"))
                .andExpect(flash().attributeExists("erro"));

        assertEquals(StatusAtendimento.AGUARDANDO, recarregar(atendimento).getStatus());
    }

    @Test
    @DisplayName("Resumo de atendimento inexistente responde 404")
    void resumoInexistente() throws Exception {
        mockMvc.perform(get("/atendimentos/{id}/resumo", 999999).with(logado(medico)))
                .andExpect(status().isNotFound())
                .andExpect(view().name("erro"))
                .andExpect(model().attribute("mensagem", "Atendimento não encontrado(a) para o id 999999"));
    }
}
