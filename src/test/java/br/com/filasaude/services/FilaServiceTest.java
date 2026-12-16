package br.com.filasaude.services;

import br.com.filasaude.entities.Fila;
import br.com.filasaude.exceptions.RecursoNaoEncontradoException;
import br.com.filasaude.exceptions.RegraNegocioException;
import br.com.filasaude.repositories.AtendimentoRepository;
import br.com.filasaude.repositories.FilaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FilaServiceTest {

    @Mock
    private FilaRepository filaRepository;

    @Mock
    private AtendimentoRepository atendimentoRepository;

    @InjectMocks
    private FilaService service;

    private static Fila fila(Long id, String nome, String sigla) {
        Fila fila = new Fila();
        fila.setId(id);
        fila.setNome(nome);
        fila.setSigla(sigla);
        return fila;
    }

    @Test
    @DisplayName("Buscar fila inexistente lança RecursoNaoEncontradoException")
    void buscarPorIdInexistenteLancaExcecao() {
        when(filaRepository.findById(99L)).thenReturn(Optional.empty());

        RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                () -> service.buscarPorId(99L));

        assertEquals("Fila não encontrado(a) para o id 99", erro.getMessage());
    }

    @Test
    @DisplayName("Não salva fila com nome já usado por outra fila")
    void naoSalvaFilaComNomeDuplicado() {
        Fila existente = fila(1L, "Triagem", "T");
        when(filaRepository.findByNomeIgnoreCase("Triagem")).thenReturn(Optional.of(existente));

        Fila nova = fila(null, "  Triagem  ", "X");

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.salvar(nova));

        assertEquals("Já existe uma fila com o nome Triagem.", erro.getMessage());
        verify(filaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Não salva fila com sigla já usada por outra fila")
    void naoSalvaFilaComSiglaDuplicada() {
        Fila existente = fila(1L, "Triagem", "T");
        when(filaRepository.findByNomeIgnoreCase("Exames")).thenReturn(Optional.empty());
        when(filaRepository.findBySiglaIgnoreCase("T")).thenReturn(Optional.of(existente));

        Fila nova = fila(null, "Exames", "t");

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.salvar(nova));

        assertEquals("A sigla T já está em uso pela fila Triagem.", erro.getMessage());
        verify(filaRepository, never()).save(any());
    }

    @Test
    @DisplayName("Editar a própria fila mantendo nome e sigla é permitido")
    void permiteEditarAPropriaFila() {
        Fila existente = fila(1L, "Triagem", "T");
        Fila editada = fila(1L, "Triagem", "T");
        when(filaRepository.findByNomeIgnoreCase("Triagem")).thenReturn(Optional.of(existente));
        when(filaRepository.findBySiglaIgnoreCase("T")).thenReturn(Optional.of(existente));
        when(filaRepository.save(editada)).thenReturn(editada);

        assertSame(editada, service.salvar(editada));
        verify(filaRepository).save(editada);
    }

    @Test
    @DisplayName("Não exclui fila que já tem atendimentos registrados")
    void naoExcluiFilaComAtendimentos() {
        Fila triagem = fila(1L, "Triagem", "T");
        when(filaRepository.findById(1L)).thenReturn(Optional.of(triagem));
        when(atendimentoRepository.existsByFilaId(1L)).thenReturn(true);

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.excluir(1L));

        assertEquals("A fila tem atendimentos registrados. Desative a fila em vez de excluir.", erro.getMessage());
        verify(filaRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Exclui fila sem atendimentos")
    void excluiFilaSemAtendimentos() {
        Fila triagem = fila(1L, "Triagem", "T");
        when(filaRepository.findById(1L)).thenReturn(Optional.of(triagem));
        when(atendimentoRepository.existsByFilaId(1L)).thenReturn(false);

        service.excluir(1L);

        verify(filaRepository).delete(triagem);
    }

    @Test
    @DisplayName("Excluir ou alternar fila inexistente lança RecursoNaoEncontradoException")
    void operacoesEmFilaInexistenteLancamExcecao() {
        when(filaRepository.findById(5L)).thenReturn(Optional.empty());

        assertThrows(RecursoNaoEncontradoException.class, () -> service.excluir(5L));
        assertThrows(RecursoNaoEncontradoException.class, () -> service.alternarAtiva(5L));
        verify(atendimentoRepository, never()).existsByFilaId(any());
        verify(filaRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Alternar ativa inverte a situação da fila")
    void alternarAtivaInverteSituacao() {
        Fila triagem = fila(1L, "Triagem", "T");
        when(filaRepository.findById(1L)).thenReturn(Optional.of(triagem));

        service.alternarAtiva(1L);
        assertFalse(triagem.isAtiva());

        service.alternarAtiva(1L);
        assertTrue(triagem.isAtiva());
    }

    @Test
    @DisplayName("Listagens delegam ao repositório")
    void listagensDelegamAoRepositorio() {
        List<Fila> todas = List.of(fila(1L, "A", "A"));
        when(filaRepository.findAllByOrderByNomeAsc()).thenReturn(todas);
        when(filaRepository.findByAtivaTrueOrderByNomeAsc()).thenReturn(List.of());

        assertEquals(todas, service.listar());
        assertTrue(service.listarAtivas().isEmpty());
        verify(filaRepository).findAllByOrderByNomeAsc();
        verify(filaRepository).findByAtivaTrueOrderByNomeAsc();
    }
}
