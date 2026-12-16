package br.com.filasaude.controllers;

import br.com.filasaude.entities.Atendimento;
import br.com.filasaude.entities.Fila;
import br.com.filasaude.entities.Usuario;
import br.com.filasaude.entities.enums.Prioridade;
import br.com.filasaude.entities.enums.TipoErro;
import br.com.filasaude.repositories.RegistroErroRepository;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.WebAttributes;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.logout;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Login, início, painel, acessibilidade, configurações, registro de erros e página de erro. */
class GeralControllerIntegrationTest extends ControllerIntegrationTest {

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RegistroErroRepository registroErroRepository;

    private long contarRegistros(TipoErro tipo) {
        return registroErroRepository.findByTipoOrderByUltimaOcorrenciaDescIdDesc(tipo, PageRequest.of(0, 1))
                .getTotalElements();
    }

    // ---------- Login e início ----------

    @Test
    @DisplayName("Landing page e tela de login são públicas")
    void paginasPublicas() throws Exception {
        mockMvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(view().name("index"));
        mockMvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(view().name("login"));
    }

    @Test
    @DisplayName("Quem já está logado e abre o login vai para o início")
    void loginComUsuarioLogadoRedirecionaParaInicio() throws Exception {
        mockMvc.perform(get("/login").with(logado(criarUsuario("Rita", "RECEPCAO"))))
                .andExpect(redirectedUrl("/inicio"));
    }

    @Test
    @DisplayName("Login com e-mail e senha corretos autentica; senha errada é recusada")
    void loginPorFormulario() throws Exception {
        Usuario usuario = new Usuario(null, "Login Teste", "login@teste.test",
                passwordEncoder.encode("senha-certa"), perfil("RECEPCAO"));
        usuarioRepository.save(usuario);

        mockMvc.perform(formLogin("/login").userParameter("email").passwordParam("senha")
                        .user(" LOGIN@teste.test ").password("senha-certa"))
                .andExpect(authenticated().withUsername("login@teste.test").withRoles("RECEPCAO"))
                .andExpect(redirectedUrl("/inicio"));

        mockMvc.perform(formLogin("/login").userParameter("email").passwordParam("senha")
                        .user("login@teste.test").password("senha-errada"))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?error"));

        mockMvc.perform(formLogin("/login").userParameter("email").passwordParam("senha")
                        .user("ninguem@teste.test").password("x"))
                .andExpect(unauthenticated());
    }

    @Test
    @DisplayName("Usuário inativo não consegue entrar")
    void usuarioInativoNaoEntra() throws Exception {
        Usuario usuario = new Usuario(null, "Inativo", "inativo@teste.test",
                passwordEncoder.encode("senha-certa"), perfil("RECEPCAO"));
        usuario.setAtivo(false);
        usuarioRepository.save(usuario);

        mockMvc.perform(formLogin("/login").userParameter("email").passwordParam("senha")
                        .user("inativo@teste.test").password("senha-certa"))
                .andExpect(unauthenticated());
    }

    @Test
    @DisplayName("Logout encerra a sessão")
    void logoutEncerraSessao() throws Exception {
        mockMvc.perform(logout("/logout"))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?logout"));
    }

    @Test
    @DisplayName("Início direciona cada perfil para a sua tela")
    void inicioConformeOPerfil() throws Exception {
        mockMvc.perform(get("/inicio").with(logado(criarUsuario("Admin", "ADMIN"))))
                .andExpect(redirectedUrl("/atendimentos/guiche"));
        mockMvc.perform(get("/inicio").with(logado(criarUsuario("Medica", "PROFISSIONAL_DE_SAUDE"))))
                .andExpect(redirectedUrl("/atendimentos/guiche"));
        mockMvc.perform(get("/inicio").with(logado(criarUsuario("Rita", "RECEPCAO"))))
                .andExpect(redirectedUrl("/atendimentos/novo"));
        mockMvc.perform(get("/inicio").with(logado(criarUsuario("Gestor", "GESTOR"))))
                .andExpect(redirectedUrl("/atendimentos"));
    }

    @Test
    @DisplayName("Acesso negado de usuário logado gera alerta de segurança para o administrador")
    void acessoNegadoGeraAlertaDeSeguranca() throws Exception {
        Usuario rita = criarUsuario("Rita", "RECEPCAO");
        long antes = contarRegistros(TipoErro.SEGURANCA);

        // O Spring Security encaminha (forward) para /acesso-negado; o MockMvc não segue forwards.
        mockMvc.perform(get("/usuarios").with(logado(rita)))
                .andExpect(status().isForbidden())
                .andExpect(forwardedUrl("/acesso-negado"));

        // Simula o forward: mesma requisição com a exceção guardada pelo Spring Security.
        mockMvc.perform(get("/acesso-negado").with(logado(rita))
                        .requestAttr(WebAttributes.ACCESS_DENIED_403, new AccessDeniedException("negado"))
                        .requestAttr(RequestDispatcher.FORWARD_REQUEST_URI, "/usuarios"))
                .andExpect(view().name("erro"));
        mockMvc.perform(post("/acesso-negado").with(logado(rita)).with(csrf())
                        .requestAttr(WebAttributes.ACCESS_DENIED_403, new InvalidCsrfTokenException(
                                new DefaultCsrfToken("X-CSRF-TOKEN", "_csrf", "esperado"), "recebido")))
                .andExpect(view().name("erro"));

        assertEquals(antes + 2, contarRegistros(TipoErro.SEGURANCA));
        assertTrue(registroErroRepository.findAll().stream()
                .anyMatch(r -> r.getMensagem().startsWith("Token CSRF inválido")));
    }

    @Test
    @DisplayName("Sem login, token inválido é só sessão expirada e não gera alerta")
    void acessoNegadoSemLoginNaoGeraAlerta() throws Exception {
        long antes = contarRegistros(TipoErro.SEGURANCA);

        mockMvc.perform(get("/acesso-negado")
                        .requestAttr(WebAttributes.ACCESS_DENIED_403, new AccessDeniedException("negado")))
                .andExpect(status().is3xxRedirection());

        assertEquals(antes, contarRegistros(TipoErro.SEGURANCA));
    }

    @Test
    @DisplayName("Acessar diretamente a página de acesso negado não gera alerta")
    void paginaDeAcessoNegadoSemNegacao() throws Exception {
        long antes = contarRegistros(TipoErro.SEGURANCA);

        mockMvc.perform(get("/acesso-negado").with(logado(criarUsuario("Rita", "RECEPCAO"))))
                .andExpect(status().isOk())
                .andExpect(view().name("erro"))
                .andExpect(model().attribute("mensagem", "Seu perfil não tem acesso a esta tela."));

        assertEquals(antes, contarRegistros(TipoErro.SEGURANCA));
    }

    // ---------- Painel ----------

    @Test
    @DisplayName("Painel mostra a chamada atual e o histórico")
    void painelEDadosEmTempoReal() throws Exception {
        Usuario medico = criarUsuario("Dra Carla", "PROFISSIONAL_DE_SAUDE");
        Fila fila = criarFila("Clínico", "C", true);
        Atendimento primeiro = criarAtendimento(criarPaciente("Ana", "11122233344", 30), fila, Prioridade.NORMAL, 1);
        Atendimento segundo = criarAtendimento(criarPaciente("Bruno", "55566677788", 82), fila, Prioridade.SUPERPREFERENCIAL, 2);
        primeiro.chamar(medico, null);
        segundo.chamar(medico, "Sala 4");
        atendimentoRepository.flush();

        mockMvc.perform(get("/painel").with(logado(medico)))
                .andExpect(status().isOk())
                .andExpect(view().name("painel"))
                .andExpect(model().attributeExists("atual"))
                .andExpect(model().attribute("historico", hasSize(1)));

        mockMvc.perform(get("/painel/dados").with(logado(medico)))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-cache, no-store, must-revalidate"))
                .andExpect(jsonPath("$.historico", hasSize(1)))
                .andExpect(jsonPath("$.atual.senha").exists())
                .andExpect(jsonPath("$.horaAtual").exists());
    }

    @Test
    @DisplayName("Painel sem chamadas no dia")
    void painelVazio() throws Exception {
        Usuario medico = criarUsuario("Dra Carla", "PROFISSIONAL_DE_SAUDE");

        mockMvc.perform(get("/painel").with(logado(medico)))
                .andExpect(status().isOk())
                .andExpect(model().attribute("historico", hasSize(0)));
        mockMvc.perform(get("/painel/dados").with(logado(medico)))
                .andExpect(jsonPath("$.atual").doesNotExist())
                .andExpect(jsonPath("$.historico", hasSize(0)));
    }

    // ---------- Acessibilidade e configurações ----------

    @Test
    @DisplayName("Preferências de acessibilidade são salvas e exibidas")
    void acessibilidade() throws Exception {
        Usuario rita = criarUsuario("Rita", "RECEPCAO");

        mockMvc.perform(post("/acessibilidade").with(logado(rita)).with(csrf())
                        .param("tamanhoFonte", "grande").param("altoContraste", "true"))
                .andExpect(redirectedUrl("/acessibilidade"))
                .andExpect(flash().attribute("mensagemSucesso", "Preferências de acessibilidade salvas."));

        mockMvc.perform(get("/acessibilidade").with(logado(rita)))
                .andExpect(status().isOk())
                .andExpect(view().name("acessibilidade"))
                .andExpect(model().attribute("tamanhoFonte", "grande"))
                .andExpect(model().attribute("altoContraste", true));
    }

    @Test
    @DisplayName("Configurações válidas são salvas com CNPJ e telefone formatados")
    void configuracoesValidas() throws Exception {
        Usuario admin = criarUsuario("Admin", "ADMIN");

        mockMvc.perform(post("/configuracoes").with(logado(admin)).with(csrf())
                        .param("nomeUnidade", " UBS Centro ")
                        .param("cnpj", "12345678000190")
                        .param("telefone", "8332214000")
                        .param("endereco", " Rua A, 10 ")
                        .param("prefixoSenha", "b")
                        .param("tempoMedioConsulta", "20")
                        .param("horarioAbertura", "08:00")
                        .param("horarioFechamento", "18:00")
                        .param("alertaSonoro", "true"))
                .andExpect(redirectedUrl("/configuracoes"))
                .andExpect(flash().attribute("mensagemSucesso", "Configurações salvas com sucesso."));

        mockMvc.perform(get("/configuracoes").with(logado(admin)))
                .andExpect(status().isOk())
                .andExpect(view().name("configuracoes"))
                .andExpect(model().attribute("nomeUnidade", "UBS Centro"))
                .andExpect(model().attribute("cnpj", "12.345.678/0001-90"))
                .andExpect(model().attribute("telefone", "(83) 3221-4000"))
                .andExpect(model().attribute("prefixoSenha", "B"));

        mockMvc.perform(post("/configuracoes").with(logado(admin)).with(csrf())
                        .param("nomeUnidade", "UBS Centro")
                        .param("cnpj", "123")
                        .param("tipoClinica", " ")
                        .param("telefone", "83988884000")
                        .param("prefixoSenha", "A")
                        .param("tempoMedioConsulta", "15")
                        .param("horarioAbertura", "07:00")
                        .param("horarioFechamento", "17:00"))
                .andExpect(redirectedUrl("/configuracoes"));

        mockMvc.perform(get("/configuracoes").with(logado(admin)))
                .andExpect(model().attribute("cnpj", "123"))
                .andExpect(model().attribute("tipoClinica", "Clínica Médica Geral"))
                .andExpect(model().attribute("telefone", "(83) 9 8888-4000"));
    }

    @Test
    @DisplayName("Configurações inválidas não são salvas")
    void configuracoesInvalidas() throws Exception {
        mockMvc.perform(post("/configuracoes").with(logado(criarUsuario("Admin", "ADMIN"))).with(csrf())
                        .param("nomeUnidade", " ")
                        .param("prefixoSenha", "A")
                        .param("tempoMedioConsulta", "0")
                        .param("horarioAbertura", "07:00")
                        .param("horarioFechamento", "17:00"))
                .andExpect(redirectedUrl("/configuracoes"))
                .andExpect(flash().attribute("mensagemErro", "Não foi possível salvar. Confira os campos em destaque."));
    }

    // ---------- Registro de erros e página de erro ----------

    @Test
    @DisplayName("Administrador consulta o registro de erros filtrando por tipo")
    void listaDeErros() throws Exception {
        Usuario admin = criarUsuario("Admin", "ADMIN");

        mockMvc.perform(get("/erros").with(logado(admin)).param("tipo", "SEGURANCA").param("pagina", "0"))
                .andExpect(status().isOk())
                .andExpect(view().name("erros/lista"))
                .andExpect(model().attribute("tipo", TipoErro.SEGURANCA))
                .andExpect(model().attributeExists("pagina", "tipos", "ultimas24h"));
    }

    @Test
    @DisplayName("Erro 500 é registrado como erro do servidor")
    void paginaDeErro500() throws Exception {
        long antes = contarRegistros(TipoErro.INESPERADO);

        mockMvc.perform(get("/error")
                        .requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 500)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/pacientes/1")
                        .requestAttr(RequestDispatcher.ERROR_EXCEPTION, new IllegalStateException("falha")))
                .andExpect(view().name("erro"))
                .andExpect(model().attribute("mensagem", "Ocorreu um erro inesperado. O administrador foi avisado."));

        assertEquals(antes + 1, contarRegistros(TipoErro.INESPERADO));
    }

    @Test
    @DisplayName("Requisição adulterada (400) é registrada; 404, 403 e outros só mostram o aviso")
    void paginaDeErroDemaisStatus() throws Exception {
        long antes = contarRegistros(TipoErro.REQUISICAO_INVALIDA);

        mockMvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 400)
                        .requestAttr(RequestDispatcher.ERROR_REQUEST_URI, "/atendimentos"))
                .andExpect(model().attribute("mensagem", "Não foi possível concluir a solicitação."));
        assertEquals(antes + 1, contarRegistros(TipoErro.REQUISICAO_INVALIDA));

        mockMvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 404))
                .andExpect(model().attribute("mensagem", "Página não encontrada."));
        mockMvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 403))
                .andExpect(model().attribute("mensagem", containsString("não tem acesso")));
        mockMvc.perform(get("/error").requestAttr(RequestDispatcher.ERROR_STATUS_CODE, 418))
                .andExpect(model().attribute("mensagem", "Não foi possível concluir a solicitação."));

        assertEquals(antes + 1, contarRegistros(TipoErro.REQUISICAO_INVALIDA));
    }
}
