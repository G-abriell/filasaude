package br.com.filasaude.services;

import br.com.filasaude.entities.Perfil;
import br.com.filasaude.entities.Usuario;
import br.com.filasaude.exceptions.RecursoNaoEncontradoException;
import br.com.filasaude.exceptions.RegraNegocioException;
import br.com.filasaude.repositories.AtendimentoRepository;
import br.com.filasaude.repositories.UsuarioRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UsuarioServiceTest {
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final AtendimentoRepository atendimentos = mock(AtendimentoRepository.class);
    private final PerfilService perfis = mock(PerfilService.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final UsuarioService service = new UsuarioService(usuarios, atendimentos, perfis, passwordEncoder);

    @AfterEach
    void limparContexto() { SecurityContextHolder.clearContext(); }

    @Test
    void impedeAutoDesativacao() {
        Usuario admin = usuario(1L, "admin@exemplo.com", "ADMIN");
        when(usuarios.findById(1L)).thenReturn(Optional.of(admin));
        logadoComo("admin@exemplo.com");

        assertThrows(RegraNegocioException.class, () -> service.alternarAtivo(1L));
        assertTrue(admin.isAtivo());
    }

    @Test
    void impedeDesativarUltimoAdministradorAtivo() {
        Usuario admin = usuario(1L, "admin@exemplo.com", "ADMIN");
        when(usuarios.findById(1L)).thenReturn(Optional.of(admin));
        when(usuarios.findAdministradoresAtivosComLock()).thenReturn(List.of(admin));

        assertThrows(RegraNegocioException.class, () -> service.alternarAtivo(1L));
        assertTrue(admin.isAtivo());
    }

    @Test
    void impedeExcluirAPropriaConta() {
        Usuario admin = usuario(1L, "admin@exemplo.com", "ADMIN");
        when(usuarios.findById(1L)).thenReturn(Optional.of(admin));
        logadoComo("ADMIN@exemplo.com");

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.excluir(1L));
        assertEquals("Não é possível excluir a própria conta.", erro.getMessage());
        verify(usuarios, never()).delete(any());
    }

    @Test
    void impedeExcluirUltimoAdministradorAtivo() {
        Usuario admin = usuario(1L, "admin@exemplo.com", "ADMIN");
        when(usuarios.findById(1L)).thenReturn(Optional.of(admin));
        when(usuarios.findAdministradoresAtivosComLock()).thenReturn(List.of(admin));
        logadoComo("outro@exemplo.com");

        assertThrows(RegraNegocioException.class, () -> service.excluir(1L));
        verify(usuarios, never()).delete(any());
    }

    @Test
    void permiteExcluirAdministradorQuandoHaOutroAtivo() {
        Usuario admin1 = usuario(1L, "admin1@exemplo.com", "ADMIN");
        Usuario admin2 = usuario(2L, "admin2@exemplo.com", "ADMIN");
        when(usuarios.findById(2L)).thenReturn(Optional.of(admin2));
        when(usuarios.findAdministradoresAtivosComLock()).thenReturn(List.of(admin1, admin2));
        logadoComo("admin1@exemplo.com");

        service.excluir(2L);

        verify(usuarios).delete(admin2);
    }

    @Test
    void naoExigeOutroAdministradorParaExcluirUsuarioComum() {
        Usuario recepcao = usuario(3L, "recepcao@exemplo.com", "RECEPCAO");
        when(usuarios.findById(3L)).thenReturn(Optional.of(recepcao));

        service.excluir(3L);

        verify(usuarios).delete(recepcao);
        verify(usuarios, never()).findAdministradoresAtivosComLock();
    }

    @Test
    void impedeRebaixarOUltimoAdministradorAtivoPelaEdicao() {
        Usuario atual = usuario(1L, "admin@exemplo.com", "ADMIN");
        when(usuarios.findById(1L)).thenReturn(Optional.of(atual));
        when(usuarios.findAdministradoresAtivosComLock()).thenReturn(List.of(atual));
        Perfil recepcao = new Perfil(2L, "RECEPCAO", "");
        when(perfis.buscarPorId(2L)).thenReturn(recepcao);

        Usuario formulario = usuario(1L, "admin@exemplo.com", "RECEPCAO");
        formulario.getPerfil().setId(2L);

        assertThrows(RegraNegocioException.class, () -> service.salvar(formulario));
        verify(usuarios, never()).save(any());
    }

    @Test
    void impedeDesativarOUltimoAdministradorPelaEdicao() {
        Usuario atual = usuario(1L, "admin@exemplo.com", "ADMIN");
        when(usuarios.findById(1L)).thenReturn(Optional.of(atual));
        when(usuarios.findAdministradoresAtivosComLock()).thenReturn(List.of(atual));
        when(perfis.buscarPorId(1L)).thenReturn(new Perfil(1L, "ADMIN", ""));

        Usuario formulario = usuario(1L, "admin@exemplo.com", "ADMIN");
        formulario.setAtivo(false);

        assertThrows(RegraNegocioException.class, () -> service.salvar(formulario));
        verify(usuarios, never()).save(any());
    }

    @Test
    void buscarUsuarioInexistenteLancaRecursoNaoEncontrado() {
        when(usuarios.findById(404L)).thenReturn(Optional.empty());

        RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                () -> service.buscarPorId(404L));

        assertEquals("Usuário não encontrado(a) para o id 404", erro.getMessage());
    }

    @Test
    void impedeCadastrarEmailDuplicado() {
        when(usuarios.findByEmailIgnoreCase("ana@exemplo.com"))
                .thenReturn(Optional.of(usuario(2L, "ana@exemplo.com", "RECEPCAO")));
        Usuario novo = novoUsuario(" ANA@exemplo.com ", "segredo1");

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.salvar(novo));

        assertEquals("Já existe um usuário com o e-mail ana@exemplo.com.", erro.getMessage());
        verify(usuarios, never()).save(any());
    }

    @Test
    void exigePerfilSelecionado() {
        Usuario novo = novoUsuario("ana@exemplo.com", "segredo1");
        novo.setPerfil(null);
        when(usuarios.findByEmailIgnoreCase("ana@exemplo.com")).thenReturn(Optional.empty());

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.salvar(novo));

        assertEquals("Selecione um perfil.", erro.getMessage());
        verifyNoInteractions(perfis);
        verify(usuarios, never()).save(any());
    }

    @Test
    void exigeSenhaNoCadastro() {
        Usuario novo = novoUsuario("ana@exemplo.com", "   ");
        when(usuarios.findByEmailIgnoreCase("ana@exemplo.com")).thenReturn(Optional.empty());
        when(perfis.buscarPorId(2L)).thenReturn(new Perfil(2L, "RECEPCAO", ""));

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.salvar(novo));

        assertEquals("A senha é obrigatória no cadastro.", erro.getMessage());
        verify(usuarios, never()).save(any());
    }

    @Test
    void recusaSenhaCurta() {
        Usuario novo = novoUsuario("ana@exemplo.com", "12345");
        when(usuarios.findByEmailIgnoreCase("ana@exemplo.com")).thenReturn(Optional.empty());
        when(perfis.buscarPorId(2L)).thenReturn(new Perfil(2L, "RECEPCAO", ""));

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.salvar(novo));

        assertEquals("A senha deve ter ao menos 6 caracteres.", erro.getMessage());
        verify(passwordEncoder, never()).encode(any());
        verify(usuarios, never()).save(any());
    }

    @Test
    void cadastroCriptografaASenhaENormalizaOEmail() {
        Usuario novo = novoUsuario(" Ana@Exemplo.com ", "segredo1");
        when(usuarios.findByEmailIgnoreCase("ana@exemplo.com")).thenReturn(Optional.empty());
        when(perfis.buscarPorId(2L)).thenReturn(new Perfil(2L, "RECEPCAO", ""));
        when(passwordEncoder.encode("segredo1")).thenReturn("hash");
        when(usuarios.save(novo)).thenReturn(novo);

        service.salvar(novo);

        assertEquals("ana@exemplo.com", novo.getEmail());
        assertEquals("hash", novo.getSenha());
        verify(passwordEncoder).encode("segredo1");
        verify(usuarios).save(novo);
    }

    @Test
    void edicaoSemSenhaMantemASenhaAtual() {
        Usuario atual = usuario(3L, "ana@exemplo.com", "RECEPCAO");
        atual.setSenha("hash-atual");
        when(usuarios.findById(3L)).thenReturn(Optional.of(atual));
        when(usuarios.findByEmailIgnoreCase("ana@exemplo.com")).thenReturn(Optional.of(atual));
        when(perfis.buscarPorId(1L)).thenReturn(new Perfil(1L, "RECEPCAO", ""));

        Usuario formulario = usuario(3L, "ana@exemplo.com", "RECEPCAO");
        formulario.setSenha("");
        when(usuarios.save(formulario)).thenReturn(formulario);

        service.salvar(formulario);

        assertEquals("hash-atual", formulario.getSenha());
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    void impedeExcluirUsuarioComAtendimentos() {
        Usuario profissional = usuario(4L, "medico@exemplo.com", "PROFISSIONAL_DE_SAUDE");
        when(usuarios.findById(4L)).thenReturn(Optional.of(profissional));
        when(atendimentos.existsByAtendenteId(4L)).thenReturn(true);

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.excluir(4L));

        assertEquals("Este usuário tem atendimentos registrados. Desative o usuário em vez de excluir.",
                erro.getMessage());
        verify(usuarios, never()).delete(any());
    }

    @Test
    void reativaUsuarioInativoSemChecarAdministradores() {
        Usuario inativo = usuario(5L, "rita@exemplo.com", "RECEPCAO");
        inativo.setAtivo(false);
        when(usuarios.findById(5L)).thenReturn(Optional.of(inativo));

        service.alternarAtivo(5L);

        assertTrue(inativo.isAtivo());
        verify(usuarios, never()).findAdministradoresAtivosComLock();
    }

    @Test
    void desativaUsuarioComumDeOutraConta() {
        Usuario recepcao = usuario(5L, "rita@exemplo.com", "RECEPCAO");
        when(usuarios.findById(5L)).thenReturn(Optional.of(recepcao));
        logadoComo("admin@exemplo.com");

        service.alternarAtivo(5L);

        assertFalse(recepcao.isAtivo());
    }

    @Test
    void listagensDelegamAoRepositorio() {
        when(usuarios.findAllByOrderByNomeAsc()).thenReturn(List.of());
        when(usuarios.findAtivosPorPerfil("PROFISSIONAL_DE_SAUDE")).thenReturn(List.of());

        assertTrue(service.listar().isEmpty());
        assertTrue(service.listarProfissionaisAtivos().isEmpty());
        verify(usuarios).findAtivosPorPerfil("PROFISSIONAL_DE_SAUDE");
    }

    private Usuario novoUsuario(String email, String senha) {
        Usuario usuario = new Usuario();
        usuario.setNome("Ana");
        usuario.setEmail(email);
        usuario.setSenha(senha);
        usuario.setPerfil(new Perfil(2L, null, null));
        return usuario;
    }

    private void logadoComo(String email) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(email, ""));
    }

    private Usuario usuario(Long id, String email, String perfilNome) {
        Usuario usuario = new Usuario();
        usuario.setId(id);
        usuario.setEmail(email);
        usuario.setAtivo(true);
        usuario.setPerfil(new Perfil(1L, perfilNome, ""));
        return usuario;
    }
}
