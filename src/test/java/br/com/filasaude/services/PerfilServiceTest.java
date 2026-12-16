package br.com.filasaude.services;

import br.com.filasaude.entities.Perfil;
import br.com.filasaude.exceptions.RegraNegocioException;
import br.com.filasaude.repositories.PerfilRepository;
import br.com.filasaude.repositories.UsuarioRepository;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import br.com.filasaude.exceptions.RecursoNaoEncontradoException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PerfilServiceTest {
    private final PerfilRepository perfis = mock(PerfilRepository.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final PerfilService service = new PerfilService(perfis, usuarios);

    @Test
    void impedeExcluirPerfilEssencialMesmoSemUsuariosVinculados() {
        when(perfis.findById(1L)).thenReturn(Optional.of(new Perfil(1L, "ADMIN", "")));
        assertThrows(RegraNegocioException.class, () -> service.excluir(1L));
    }

    @Test
    void impedeRenomearPerfilEssencial() {
        when(perfis.findById(1L)).thenReturn(Optional.of(new Perfil(1L, "ADMIN", "")));
        Perfil alterado = new Perfil(1L, "GESTOR", "");
        assertThrows(RegraNegocioException.class, () -> service.salvar(alterado));
    }

    @Test
    void buscarPerfilInexistenteLancaRecursoNaoEncontrado() {
        when(perfis.findById(9L)).thenReturn(Optional.empty());

        RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                () -> service.buscarPorId(9L));

        assertEquals("Perfil não encontrado(a) para o id 9", erro.getMessage());
    }

    @Test
    void impedeCadastrarPerfilComNomeDuplicado() {
        when(perfis.findByNomeIgnoreCase("GESTOR")).thenReturn(Optional.of(new Perfil(4L, "GESTOR", "")));

        RegraNegocioException erro = assertThrows(RegraNegocioException.class,
                () -> service.salvar(new Perfil(null, " gestor ", "")));

        assertEquals("Já existe um perfil com o nome GESTOR.", erro.getMessage());
        verify(perfis, never()).save(any());
    }

    @Test
    void salvaPerfilNovoComNomeNormalizado() {
        Perfil novo = new Perfil(null, " gestor ", "Gestão");
        when(perfis.findByNomeIgnoreCase("GESTOR")).thenReturn(Optional.empty());
        when(perfis.save(novo)).thenReturn(novo);

        assertSame(novo, service.salvar(novo));
        assertEquals("GESTOR", novo.getNome());
        verify(perfis).save(novo);
    }

    @Test
    void permiteEditarPerfilEssencialSemAlterarONome() {
        Perfil existente = new Perfil(1L, "ADMIN", "");
        Perfil editado = new Perfil(1L, "admin", "Nova descrição");
        when(perfis.findById(1L)).thenReturn(Optional.of(existente));
        when(perfis.findByNomeIgnoreCase("ADMIN")).thenReturn(Optional.of(existente));
        when(perfis.save(editado)).thenReturn(editado);

        assertSame(editado, service.salvar(editado));
        verify(perfis).save(editado);
    }

    @Test
    void impedeExcluirPerfilComUsuariosVinculados() {
        when(perfis.findById(4L)).thenReturn(Optional.of(new Perfil(4L, "GESTOR", "")));
        when(usuarios.existsByPerfilId(4L)).thenReturn(true);

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.excluir(4L));

        assertEquals("O perfil GESTOR possui usuários vinculados.", erro.getMessage());
        verify(perfis, never()).delete(any());
    }

    @Test
    void excluiPerfilNaoEssencialSemUsuarios() {
        Perfil gestor = new Perfil(4L, "GESTOR", "");
        when(perfis.findById(4L)).thenReturn(Optional.of(gestor));
        when(usuarios.existsByPerfilId(4L)).thenReturn(false);

        service.excluir(4L);

        verify(perfis).delete(gestor);
    }

    @Test
    void impedeExcluirTodosOsPerfisEssenciais() {
        when(perfis.findById(2L)).thenReturn(Optional.of(new Perfil(2L, "RECEPCAO", "")));
        when(perfis.findById(3L)).thenReturn(Optional.of(new Perfil(3L, "profissional_de_saude", "")));

        assertThrows(RegraNegocioException.class, () -> service.excluir(2L));
        assertThrows(RegraNegocioException.class, () -> service.excluir(3L));
        verify(usuarios, never()).existsByPerfilId(any());
        verify(perfis, never()).delete(any());
    }
}
