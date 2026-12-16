package br.com.filasaude.controllers;

import br.com.filasaude.entities.Fila;
import br.com.filasaude.entities.Paciente;
import br.com.filasaude.entities.Usuario;
import br.com.filasaude.entities.enums.Prioridade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class PacienteControllerIntegrationTest extends ControllerIntegrationTest {

    private Usuario recepcao;
    private Usuario medico;

    @BeforeEach
    void prepararUsuarios() {
        recepcao = criarUsuario("Rita Recepção", "RECEPCAO");
        medico = criarUsuario("Dra Carla", "PROFISSIONAL_DE_SAUDE");
    }

    @Test
    @DisplayName("Recepção lista e busca pacientes")
    void listarComBusca() throws Exception {
        criarPaciente("Ana Souza", "11122233344", 30);
        criarPaciente("Bruno Lima", "55566677788", 40);

        mockMvc.perform(get("/pacientes").with(logado(recepcao)).param("busca", "lima"))
                .andExpect(status().isOk())
                .andExpect(view().name("pacientes/lista"))
                .andExpect(model().attribute("pacientes", hasSize(1)))
                .andExpect(model().attribute("busca", "lima"));
    }

    @Test
    @DisplayName("Profissional de saúde não acessa a lista de pacientes, mas vê a ficha")
    void profissionalVeFichaMasNaoALista() throws Exception {
        Paciente ana = criarPaciente("Ana Souza", "11122233344", 30);

        mockMvc.perform(get("/pacientes").with(logado(medico)))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/pacientes/{id}", ana.getId()).with(logado(medico)))
                .andExpect(status().isOk())
                .andExpect(view().name("pacientes/detalhes"))
                .andExpect(model().attribute("paciente", ana))
                .andExpect(model().attributeExists("atendimentos"));
    }

    @Test
    @DisplayName("Formulário de novo paciente e de edição")
    void formularios() throws Exception {
        Paciente ana = criarPaciente("Ana Souza", "11122233344", 30);

        mockMvc.perform(get("/pacientes/novo").with(logado(recepcao)))
                .andExpect(status().isOk())
                .andExpect(view().name("pacientes/form"))
                .andExpect(model().attributeExists("paciente"));

        mockMvc.perform(get("/pacientes/{id}/editar", ana.getId()).with(logado(recepcao)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("paciente", ana));
    }

    @Test
    @DisplayName("Cadastro válido salva e abre a ficha do paciente")
    void cadastraPaciente() throws Exception {
        mockMvc.perform(post("/pacientes").with(logado(recepcao)).with(csrf())
                        .param("nome", "Carlos Dias")
                        .param("cpf", "123.456.789-01")
                        .param("dataNascimento", "1985-04-20")
                        .param("telefone", "83988887777"))
                .andExpect(status().is3xxRedirection())
                .andExpect(flash().attribute("sucesso", "Paciente salvo."));

        Paciente salvo = pacienteRepository.findByCpf("12345678901").orElseThrow();
        assertEquals("Carlos Dias", salvo.getNome());
        assertEquals("(83) 9 8888-7777", salvo.getTelefone());
    }

    @Test
    @DisplayName("Cadastro com campos inválidos volta ao formulário com os erros")
    void cadastroInvalidoVoltaAoFormulario() throws Exception {
        mockMvc.perform(post("/pacientes").with(logado(recepcao)).with(csrf())
                        .param("nome", "")
                        .param("cpf", "123")
                        .param("dataNascimento", "2999-01-01"))
                .andExpect(status().isOk())
                .andExpect(view().name("pacientes/form"))
                .andExpect(model().attributeHasFieldErrors("paciente", "nome", "cpf", "dataNascimento"));

        assertTrue(pacienteRepository.findByCpf("123").isEmpty());
    }

    @Test
    @DisplayName("Cadastro com CPF repetido volta ao formulário com a mensagem da regra")
    void cadastroComCpfRepetido() throws Exception {
        criarPaciente("Ana Souza", "11122233344", 30);

        mockMvc.perform(post("/pacientes").with(logado(recepcao)).with(csrf())
                        .param("nome", "Outra Ana")
                        .param("cpf", "11122233344")
                        .param("dataNascimento", "1990-01-01"))
                .andExpect(status().isOk())
                .andExpect(view().name("pacientes/form"))
                .andExpect(model().attribute("erro", "Já existe um paciente com o CPF informado."));

        assertEquals(1, pacienteRepository.findAllByOrderByNomeAsc().size());
    }

    @Test
    @DisplayName("Exclui paciente sem histórico")
    void excluiPaciente() throws Exception {
        Paciente ana = criarPaciente("Ana Souza", "11122233344", 30);

        mockMvc.perform(post("/pacientes/{id}/excluir", ana.getId()).with(logado(recepcao)).with(csrf()))
                .andExpect(redirectedUrl("/pacientes"))
                .andExpect(flash().attribute("sucesso", "Paciente excluído."));

        assertTrue(pacienteRepository.findById(ana.getId()).isEmpty());
    }

    @Test
    @DisplayName("Paciente com histórico não é excluído")
    void naoExcluiPacienteComHistorico() throws Exception {
        Paciente ana = criarPaciente("Ana Souza", "11122233344", 30);
        Fila fila = criarFila("Clínico", "C", true);
        criarAtendimento(ana, fila, Prioridade.NORMAL, 1);

        mockMvc.perform(post("/pacientes/{id}/excluir", ana.getId()).with(logado(recepcao)).with(csrf())
                        .header("Referer", "http://localhost/pacientes/" + ana.getId()))
                .andExpect(redirectedUrl("/pacientes/" + ana.getId()))
                .andExpect(flash().attribute("erro", "O paciente possui histórico de atendimentos e não pode ser excluído."));

        assertTrue(pacienteRepository.findById(ana.getId()).isPresent());
    }

    @Test
    @DisplayName("Ficha de paciente inexistente responde 404")
    void fichaInexistente() throws Exception {
        mockMvc.perform(get("/pacientes/{id}", 999999).with(logado(recepcao)))
                .andExpect(status().isNotFound())
                .andExpect(view().name("erro"));
    }
}
