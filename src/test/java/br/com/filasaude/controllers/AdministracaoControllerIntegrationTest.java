package br.com.filasaude.controllers;

import br.com.filasaude.entities.Fila;
import br.com.filasaude.entities.Perfil;
import br.com.filasaude.entities.Usuario;
import br.com.filasaude.entities.enums.Prioridade;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Telas de administração: filas, perfis e usuários (restritas ao perfil ADMIN). */
class AdministracaoControllerIntegrationTest extends ControllerIntegrationTest {

    private Usuario admin;
    private Usuario recepcao;

    @BeforeEach
    void prepararUsuarios() {
        admin = criarUsuario("Admin Teste", "ADMIN");
        recepcao = criarUsuario("Rita Recepção", "RECEPCAO");
    }

    @Test
    @DisplayName("Somente o administrador acessa filas, perfis e usuários")
    void somenteAdministradorAcessaCadastros() throws Exception {
        for (String url : new String[]{"/filas", "/perfis", "/usuarios", "/erros", "/configuracoes"}) {
            mockMvc.perform(get(url).with(logado(recepcao)))
                    .andExpect(status().isForbidden());
        }
    }

    // ---------- Filas ----------

    @Test
    @DisplayName("Administrador lista, abre e edita filas")
    void telasDeFila() throws Exception {
        Fila triagem = criarFila("Triagem", "T", true);

        mockMvc.perform(get("/filas").with(logado(admin)))
                .andExpect(status().isOk())
                .andExpect(view().name("filas/lista"))
                .andExpect(model().attributeExists("filas"));
        mockMvc.perform(get("/filas/novo").with(logado(admin)))
                .andExpect(view().name("filas/form"));
        mockMvc.perform(get("/filas/{id}/editar", triagem.getId()).with(logado(admin)))
                .andExpect(model().attribute("fila", triagem));
    }

    @Test
    @DisplayName("Cadastra fila válida")
    void cadastraFila() throws Exception {
        mockMvc.perform(post("/filas").with(logado(admin)).with(csrf())
                        .param("nome", " Exames ").param("sigla", "e"))
                .andExpect(redirectedUrl("/filas"))
                .andExpect(flash().attribute("sucesso", "Fila salva."));

        assertEquals("E", filaRepository.findByNomeIgnoreCase("Exames").orElseThrow().getSigla());
    }

    @Test
    @DisplayName("Fila com sigla inválida ou repetida volta ao formulário")
    void filaInvalidaOuRepetida() throws Exception {
        criarFila("Triagem", "T", true);

        mockMvc.perform(post("/filas").with(logado(admin)).with(csrf())
                        .param("nome", "Exames").param("sigla", "EX"))
                .andExpect(view().name("filas/form"))
                .andExpect(model().attributeHasFieldErrors("fila", "sigla"));

        mockMvc.perform(post("/filas").with(logado(admin)).with(csrf())
                        .param("nome", "Exames").param("sigla", "T"))
                .andExpect(view().name("filas/form"))
                .andExpect(model().attribute("erro", "A sigla T já está em uso pela fila Triagem."));

        assertTrue(filaRepository.findByNomeIgnoreCase("Exames").isEmpty());
    }

    @Test
    @DisplayName("Alterna situação e exclui fila sem atendimentos")
    void alternaEExcluiFila() throws Exception {
        Fila triagem = criarFila("Triagem", "T", true);

        mockMvc.perform(post("/filas/{id}/alternar-ativa", triagem.getId()).with(logado(admin)).with(csrf()))
                .andExpect(redirectedUrl("/filas"));
        assertFalse(filaRepository.findById(triagem.getId()).orElseThrow().isAtiva());

        mockMvc.perform(post("/filas/{id}/excluir", triagem.getId()).with(logado(admin)).with(csrf()))
                .andExpect(redirectedUrl("/filas"))
                .andExpect(flash().attribute("sucesso", "Fila excluída."));
        assertTrue(filaRepository.findById(triagem.getId()).isEmpty());
    }

    @Test
    @DisplayName("Fila com atendimentos não é excluída")
    void naoExcluiFilaComAtendimentos() throws Exception {
        Fila triagem = criarFila("Triagem", "T", true);
        criarAtendimento(criarPaciente("Ana", "11122233344", 30), triagem, Prioridade.NORMAL, 1);

        mockMvc.perform(post("/filas/{id}/excluir", triagem.getId()).with(logado(admin)).with(csrf())
                        .header("Referer", "http://localhost/filas"))
                .andExpect(redirectedUrl("/filas"))
                .andExpect(flash().attribute("erro", "A fila tem atendimentos registrados. Desative a fila em vez de excluir."));

        assertTrue(filaRepository.findById(triagem.getId()).isPresent());
    }

    @Test
    @DisplayName("Editar fila inexistente responde 404")
    void editarFilaInexistente() throws Exception {
        mockMvc.perform(get("/filas/{id}/editar", 999999).with(logado(admin)))
                .andExpect(status().isNotFound());
    }

    // ---------- Perfis ----------

    @Test
    @DisplayName("Administrador lista, cadastra e exclui perfil")
    void telasDePerfil() throws Exception {
        mockMvc.perform(get("/perfis").with(logado(admin)))
                .andExpect(view().name("perfis/lista"))
                .andExpect(model().attributeExists("perfis"));
        mockMvc.perform(get("/perfis/novo").with(logado(admin)))
                .andExpect(view().name("perfis/form"));

        mockMvc.perform(post("/perfis").with(logado(admin)).with(csrf())
                        .param("nome", " gestor ").param("descricao", "Gestão"))
                .andExpect(redirectedUrl("/perfis"));
        Perfil gestor = perfilRepository.findByNomeIgnoreCase("GESTOR").orElseThrow();

        mockMvc.perform(get("/perfis/{id}/editar", gestor.getId()).with(logado(admin)))
                .andExpect(model().attribute("perfil", gestor));

        mockMvc.perform(post("/perfis/{id}/excluir", gestor.getId()).with(logado(admin)).with(csrf()))
                .andExpect(redirectedUrl("/perfis"))
                .andExpect(flash().attribute("sucesso", "Perfil excluído."));
        assertTrue(perfilRepository.findByNomeIgnoreCase("GESTOR").isEmpty());
    }

    @Test
    @DisplayName("Perfil sem nome, repetido ou essencial não é alterado")
    void perfilInvalidoRepetidoOuEssencial() throws Exception {
        mockMvc.perform(post("/perfis").with(logado(admin)).with(csrf()).param("nome", ""))
                .andExpect(view().name("perfis/form"))
                .andExpect(model().attributeHasFieldErrors("perfil", "nome"));

        mockMvc.perform(post("/perfis").with(logado(admin)).with(csrf()).param("nome", "recepcao"))
                .andExpect(view().name("perfis/form"))
                .andExpect(model().attribute("erro", "Já existe um perfil com o nome RECEPCAO."));

        Perfil adminPerfil = perfil("ADMIN");
        mockMvc.perform(post("/perfis/{id}/excluir", adminPerfil.getId()).with(logado(admin)).with(csrf())
                        .header("Referer", "http://localhost/perfis"))
                .andExpect(redirectedUrl("/perfis"))
                .andExpect(flash().attribute("erro", "Não é possível excluir um perfil essencial do sistema."));
        assertTrue(perfilRepository.findById(adminPerfil.getId()).isPresent());
    }

    // ---------- Usuários ----------

    @Test
    @DisplayName("Formulário de edição nunca devolve a senha para a tela")
    void edicaoDeUsuarioNaoExibeSenha() throws Exception {
        mockMvc.perform(get("/usuarios").with(logado(admin)))
                .andExpect(view().name("usuarios/lista"))
                .andExpect(model().attributeExists("usuarios"));
        mockMvc.perform(get("/usuarios/novo").with(logado(admin)))
                .andExpect(view().name("usuarios/form"))
                .andExpect(model().attributeExists("usuario", "perfis"));

        mockMvc.perform(get("/usuarios/{id}/editar", recepcao.getId()).with(logado(admin)))
                .andExpect(view().name("usuarios/form"))
                .andExpect(model().attribute("usuario", org.hamcrest.Matchers.hasProperty("senha", nullValue())));
    }

    @Test
    @DisplayName("Cadastra usuário com senha criptografada")
    void cadastraUsuario() throws Exception {
        mockMvc.perform(post("/usuarios").with(logado(admin)).with(csrf())
                        .param("nome", "Novo Profissional")
                        .param("email", "NOVO@teste.test")
                        .param("senha", "segredo123")
                        .param("ativo", "true")
                        .param("perfil.id", perfil("PROFISSIONAL_DE_SAUDE").getId().toString()))
                .andExpect(redirectedUrl("/usuarios"))
                .andExpect(flash().attribute("sucesso", "Usuário salvo."));

        Usuario salvo = usuarioRepository.findByEmailIgnoreCase("novo@teste.test").orElseThrow();
        assertNotEquals("segredo123", salvo.getSenha());
        assertTrue(salvo.getSenha().startsWith("$2"));
    }

    @Test
    @DisplayName("Usuário com e-mail inválido, senha curta ou e-mail repetido volta ao formulário")
    void usuarioInvalido() throws Exception {
        String perfilId = perfil("RECEPCAO").getId().toString();

        mockMvc.perform(post("/usuarios").with(logado(admin)).with(csrf())
                        .param("nome", "Fulano").param("email", "invalido").param("senha", "segredo123")
                        .param("perfil.id", perfilId))
                .andExpect(view().name("usuarios/form"))
                .andExpect(model().attributeHasFieldErrors("usuario", "email"));

        mockMvc.perform(post("/usuarios").with(logado(admin)).with(csrf())
                        .param("nome", "Fulano").param("email", "fulano@teste.test").param("senha", "123")
                        .param("perfil.id", perfilId))
                .andExpect(view().name("usuarios/form"))
                .andExpect(model().attribute("erro", "A senha deve ter ao menos 6 caracteres."));

        mockMvc.perform(post("/usuarios").with(logado(admin)).with(csrf())
                        .param("nome", "Fulano").param("email", recepcao.getEmail()).param("senha", "segredo123")
                        .param("perfil.id", perfilId))
                .andExpect(view().name("usuarios/form"))
                .andExpect(model().attribute("erro", "Já existe um usuário com o e-mail " + recepcao.getEmail() + "."));

        assertTrue(usuarioRepository.findByEmailIgnoreCase("fulano@teste.test").isEmpty());
    }

    @Test
    @DisplayName("Alterna situação e exclui usuário sem atendimentos")
    void alternaEExcluiUsuario() throws Exception {
        mockMvc.perform(post("/usuarios/{id}/alternar-ativo", recepcao.getId()).with(logado(admin)).with(csrf()))
                .andExpect(redirectedUrl("/usuarios"));
        assertFalse(usuarioRepository.findById(recepcao.getId()).orElseThrow().isAtivo());

        mockMvc.perform(post("/usuarios/{id}/excluir", recepcao.getId()).with(logado(admin)).with(csrf()))
                .andExpect(redirectedUrl("/usuarios"))
                .andExpect(flash().attribute("sucesso", "Usuário excluído."));
        assertTrue(usuarioRepository.findById(recepcao.getId()).isEmpty());
    }

    @Test
    @DisplayName("Administrador não exclui a própria conta")
    void naoExcluiAPropriaConta() throws Exception {
        mockMvc.perform(post("/usuarios/{id}/excluir", admin.getId()).with(logado(admin)).with(csrf())
                        .header("Referer", "http://localhost/usuarios"))
                .andExpect(redirectedUrl("/usuarios"))
                .andExpect(flash().attribute("erro", "Não é possível excluir a própria conta."));

        assertTrue(usuarioRepository.findById(admin.getId()).isPresent());
    }
}
