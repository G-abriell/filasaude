package br.com.filasaude.services;

import br.com.filasaude.entities.Paciente;
import br.com.filasaude.exceptions.RecursoNaoEncontradoException;
import br.com.filasaude.exceptions.RegraNegocioException;
import br.com.filasaude.repositories.AtendimentoRepository;
import br.com.filasaude.repositories.PacienteRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PacienteServiceTest {

    @Mock
    private PacienteRepository pacienteRepository;

    @Mock
    private AtendimentoRepository atendimentoRepository;

    @InjectMocks
    private PacienteService service;

    private static Paciente paciente(Long id, String nome, String cpf, String cartaoSus) {
        Paciente paciente = new Paciente();
        paciente.setId(id);
        paciente.setNome(nome);
        paciente.setCpf(cpf);
        paciente.setCartaoSus(cartaoSus);
        paciente.setDataNascimento(LocalDate.of(1990, 5, 10));
        return paciente;
    }

    @Test
    @DisplayName("Buscar paciente inexistente lança RecursoNaoEncontradoException")
    void buscarPorIdInexistenteLancaExcecao() {
        when(pacienteRepository.findById(7L)).thenReturn(Optional.empty());

        RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                () -> service.buscarPorId(7L));

        assertEquals("Paciente não encontrado(a) para o id 7", erro.getMessage());
    }

    @Test
    @DisplayName("Não cadastra paciente com CPF de outro paciente")
    void naoSalvaPacienteComCpfDuplicado() {
        when(pacienteRepository.findByCpf("11122233344"))
                .thenReturn(Optional.of(paciente(1L, "Ana", "11122233344", null)));

        Paciente novo = paciente(null, "Bruno", "111.222.333-44", null);

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.salvar(novo));

        assertEquals("Já existe um paciente com o CPF informado.", erro.getMessage());
        verify(pacienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("Não cadastra paciente com Cartão SUS de outro paciente")
    void naoSalvaPacienteComCartaoSusDuplicado() {
        String cartao = "123456789012345";
        when(pacienteRepository.findByCpf("99988877766")).thenReturn(Optional.empty());
        when(pacienteRepository.findByCartaoSus(cartao))
                .thenReturn(Optional.of(paciente(1L, "Ana", "11122233344", cartao)));

        Paciente novo = paciente(null, "Bruno", "99988877766", cartao);

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.salvar(novo));

        assertEquals("Já existe um paciente com o Cartão SUS informado.", erro.getMessage());
        verify(pacienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("Sem Cartão SUS não consulta duplicidade de cartão e salva o paciente novo")
    void salvaPacienteNovoSemCartaoSus() {
        Paciente novo = paciente(null, "Bruno", "99988877766", null);
        when(pacienteRepository.findByCpf("99988877766")).thenReturn(Optional.empty());
        when(pacienteRepository.save(novo)).thenReturn(novo);

        assertSame(novo, service.salvar(novo));

        verify(pacienteRepository, never()).findByCartaoSus(anyString());
        verify(pacienteRepository).save(novo);
    }

    @Test
    @DisplayName("Edição atualiza o paciente carregado sem chamar save")
    void edicaoAtualizaPacienteExistente() {
        Paciente atual = paciente(1L, "Ana", "11122233344", null);
        Paciente formulario = paciente(1L, "Ana Maria", "11122233344", "123456789012345");
        formulario.setTelefone("83988887777");
        when(pacienteRepository.findByCpf("11122233344")).thenReturn(Optional.of(atual));
        when(pacienteRepository.findByCartaoSus("123456789012345")).thenReturn(Optional.empty());
        when(pacienteRepository.findById(1L)).thenReturn(Optional.of(atual));

        Paciente salvo = service.salvar(formulario);

        assertSame(atual, salvo);
        assertEquals("Ana Maria", salvo.getNome());
        assertEquals("123456789012345", salvo.getCartaoSus());
        assertEquals("(83) 9 8888-7777", salvo.getTelefone());
        verify(pacienteRepository, never()).save(any());
    }

    @Test
    @DisplayName("Edição de paciente que deixou de existir lança RecursoNaoEncontradoException")
    void edicaoDePacienteInexistenteLancaExcecao() {
        Paciente formulario = paciente(3L, "Ana", "11122233344", null);
        when(pacienteRepository.findByCpf("11122233344")).thenReturn(Optional.empty());
        when(pacienteRepository.findById(3L)).thenReturn(Optional.empty());

        assertThrows(RecursoNaoEncontradoException.class, () -> service.salvar(formulario));
    }

    @Test
    @DisplayName("Não exclui paciente com histórico de atendimentos")
    void naoExcluiPacienteComHistorico() {
        Paciente ana = paciente(1L, "Ana", "11122233344", null);
        when(pacienteRepository.findById(1L)).thenReturn(Optional.of(ana));
        when(atendimentoRepository.existsByPacienteId(1L)).thenReturn(true);

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.excluir(1L));

        assertEquals("O paciente possui histórico de atendimentos e não pode ser excluído.", erro.getMessage());
        verify(pacienteRepository, never()).delete(any());
    }

    @Test
    @DisplayName("Exclui paciente sem histórico")
    void excluiPacienteSemHistorico() {
        Paciente ana = paciente(1L, "Ana", "11122233344", null);
        when(pacienteRepository.findById(1L)).thenReturn(Optional.of(ana));
        when(atendimentoRepository.existsByPacienteId(1L)).thenReturn(false);

        service.excluir(1L);

        verify(pacienteRepository).delete(ana);
    }

    @Test
    @DisplayName("Busca vazia lista todos; texto busca por nome; dígitos buscam por CPF/cartão/telefone")
    void listarEscolheAConsultaConformeABusca() {
        when(pacienteRepository.findAllByOrderByNomeAsc()).thenReturn(List.of());
        when(pacienteRepository.findByNomeContainingIgnoreCaseOrCpfContainingOrderByNomeAsc("ana", "ana"))
                .thenReturn(List.of());
        when(pacienteRepository.buscarPorTermoOuDigitos("111.222", "111222")).thenReturn(List.of());

        service.listar(null);
        service.listar("   ");
        service.listar("  ana ");
        service.listar("111.222");

        verify(pacienteRepository, times(2)).findAllByOrderByNomeAsc();
        verify(pacienteRepository).findByNomeContainingIgnoreCaseOrCpfContainingOrderByNomeAsc("ana", "ana");
        verify(pacienteRepository).buscarPorTermoOuDigitos("111.222", "111222");
    }
}
