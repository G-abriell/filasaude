package br.com.filasaude.services;

import br.com.filasaude.entities.Atendimento;
import br.com.filasaude.entities.Fila;
import br.com.filasaude.entities.Paciente;
import br.com.filasaude.entities.Perfil;
import br.com.filasaude.entities.Usuario;
import br.com.filasaude.entities.enums.Prioridade;
import br.com.filasaude.entities.enums.StatusAtendimento;
import br.com.filasaude.exceptions.RecursoNaoEncontradoException;
import br.com.filasaude.exceptions.RegraNegocioException;
import br.com.filasaude.repositories.AtendimentoRepository;
import br.com.filasaude.repositories.FilaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Casos de falha e regras de emissão de senha do {@link AtendimentoService}
 * (complementa o AtendimentoServiceTest, focado na ordem da fila e na chamada).
 */
@ExtendWith(MockitoExtension.class)
class AtendimentoServiceRegrasTest {

    @Mock
    private AtendimentoRepository atendimentoRepository;

    @Mock
    private FilaRepository filaRepository;

    @Mock
    private PacienteService pacienteService;

    @Mock
    private UsuarioService usuarioService;

    @InjectMocks
    private AtendimentoService service;

    private static Fila filaAtiva() {
        Fila fila = new Fila();
        fila.setId(1L);
        fila.setNome("Clínico Geral");
        fila.setSigla("C");
        return fila;
    }

    private static Paciente pacienteComIdade(int anos) {
        Paciente paciente = new Paciente();
        paciente.setId(10L);
        paciente.setNome("Paciente " + anos);
        paciente.setDataNascimento(LocalDate.now().minusYears(anos).minusDays(1));
        return paciente;
    }

    private static Usuario usuario(Long id, String perfil, boolean ativo) {
        Usuario usuario = new Usuario(id, "Usuário " + id, "u" + id + "@exemplo.com", "hash", new Perfil(1L, perfil, ""));
        usuario.setAtivo(ativo);
        return usuario;
    }

    private static Atendimento atendimento(Prioridade prioridade) {
        return new Atendimento(pacienteComIdade(30), filaAtiva(), prioridade, 1, LocalDateTime.now().minusMinutes(5));
    }

    // ---------- Emissão de senha ----------

    @Test
    @DisplayName("Emitir senha para paciente inexistente não consulta a fila")
    void emitirSenhaParaPacienteInexistente() {
        when(pacienteService.buscarPorId(10L)).thenThrow(new RecursoNaoEncontradoException("Paciente", 10L));

        assertThrows(RecursoNaoEncontradoException.class, () -> service.emitirSenha(10L, 1L, null));

        verifyNoInteractions(filaRepository);
        verify(atendimentoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Emitir senha em fila inexistente lança RecursoNaoEncontradoException")
    void emitirSenhaEmFilaInexistente() {
        when(pacienteService.buscarPorId(10L)).thenReturn(pacienteComIdade(30));
        when(filaRepository.findByIdComLock(99L)).thenReturn(Optional.empty());

        RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                () -> service.emitirSenha(10L, 99L, null));

        assertEquals("Fila não encontrado(a) para o id 99", erro.getMessage());
        verify(atendimentoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Emitir senha em fila inativa é recusado")
    void emitirSenhaEmFilaInativa() {
        Fila inativa = filaAtiva();
        inativa.setAtiva(false);
        when(pacienteService.buscarPorId(10L)).thenReturn(pacienteComIdade(30));
        when(filaRepository.findByIdComLock(1L)).thenReturn(Optional.of(inativa));

        RegraNegocioException erro = assertThrows(RegraNegocioException.class,
                () -> service.emitirSenha(10L, 1L, null));

        assertEquals("A fila Clínico Geral está inativa.", erro.getMessage());
        verify(atendimentoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Paciente com atendimento em andamento não recebe outra senha")
    void emitirSenhaParaPacienteComAtendimentoAtivo() {
        Paciente paciente = pacienteComIdade(30);
        when(pacienteService.buscarPorId(10L)).thenReturn(paciente);
        when(filaRepository.findByIdComLock(1L)).thenReturn(Optional.of(filaAtiva()));
        when(atendimentoRepository.existsByPacienteIdAndStatusIn(10L, StatusAtendimento.ATIVOS)).thenReturn(true);

        RegraNegocioException erro = assertThrows(RegraNegocioException.class,
                () -> service.emitirSenha(10L, 1L, Prioridade.NORMAL));

        assertEquals("O paciente Paciente 30 já possui um atendimento em andamento.", erro.getMessage());
        verify(atendimentoRepository, never()).findUltimoNumero(anyLong(), any());
        verify(atendimentoRepository, never()).save(any());
    }

    @ParameterizedTest(name = "{0} anos + {1} => {2}")
    @CsvSource(nullValues = "NULO", value = {
            "85, NORMAL,            SUPERPREFERENCIAL",
            "85, NULO,              SUPERPREFERENCIAL",
            "65, NULO,              PREFERENCIAL",
            "65, NORMAL,            PREFERENCIAL",
            "65, SUPERPREFERENCIAL, PREFERENCIAL",
            "65, PCD,               PCD",
            "30, SUPERPREFERENCIAL, PREFERENCIAL",
            "30, GESTANTE,          GESTANTE",
            "30, NULO,              NORMAL",
            "30, NORMAL,            NORMAL"
    })
    @DisplayName("Prioridade final respeita a idade e impede superprioridade indevida")
    void emitirSenhaDefineAPrioridadeLegal(int idade, Prioridade informada, Prioridade esperada) {
        when(pacienteService.buscarPorId(10L)).thenReturn(pacienteComIdade(idade));
        when(filaRepository.findByIdComLock(1L)).thenReturn(Optional.of(filaAtiva()));
        when(atendimentoRepository.findUltimoNumero(eq(1L), any())).thenReturn(0);
        when(atendimentoRepository.save(any(Atendimento.class))).thenAnswer(inv -> inv.getArgument(0));

        Atendimento emitido = service.emitirSenha(10L, 1L, informada);

        assertEquals(esperada, emitido.getPrioridade());
    }

    @Test
    @DisplayName("A senha emitida continua a numeração do dia da fila")
    void emitirSenhaContinuaANumeracaoDoDia() {
        when(pacienteService.buscarPorId(10L)).thenReturn(pacienteComIdade(30));
        when(filaRepository.findByIdComLock(1L)).thenReturn(Optional.of(filaAtiva()));
        when(atendimentoRepository.findUltimoNumero(1L, LocalDate.now())).thenReturn(4);
        when(atendimentoRepository.save(any(Atendimento.class))).thenAnswer(inv -> inv.getArgument(0));

        service.emitirSenha(10L, 1L, null);

        ArgumentCaptor<Atendimento> captor = ArgumentCaptor.forClass(Atendimento.class);
        verify(atendimentoRepository).save(captor.capture());
        Atendimento salvo = captor.getValue();
        assertEquals(5, salvo.getNumero());
        assertEquals("C005", salvo.getSenha());
        assertEquals(StatusAtendimento.AGUARDANDO, salvo.getStatus());
    }

    // ---------- Chamada e condução ----------

    @Test
    @DisplayName("Atendente inativo não pode chamar paciente")
    void atendenteInativoNaoChama() {
        when(usuarioService.buscarPorId(9L)).thenReturn(usuario(9L, "PROFISSIONAL_DE_SAUDE", false));

        RegraNegocioException erro = assertThrows(RegraNegocioException.class,
                () -> service.chamarProximo(1L, 9L, null));

        assertEquals("O usuário Usuário 9 está inativo.", erro.getMessage());
        verifyNoInteractions(filaRepository);
    }

    @Test
    @DisplayName("Chamar próximo de fila inexistente lança RecursoNaoEncontradoException")
    void chamarProximoEmFilaInexistente() {
        when(usuarioService.buscarPorId(9L)).thenReturn(usuario(9L, "PROFISSIONAL_DE_SAUDE", true));
        when(filaRepository.findByIdComLock(77L)).thenReturn(Optional.empty());

        assertThrows(RecursoNaoEncontradoException.class, () -> service.chamarProximo(77L, 9L, null));
        verify(atendimentoRepository, never()).findAguardandoNaFila(anyLong());
    }

    @Test
    @DisplayName("Chamar atendimento que não está aguardando é recusado")
    void chamarPorIdDeAtendimentoJaChamado() {
        Usuario atendente = usuario(9L, "PROFISSIONAL_DE_SAUDE", true);
        Atendimento jaChamado = atendimento(Prioridade.NORMAL);
        jaChamado.chamar(atendente, "Sala 1");
        when(usuarioService.buscarPorId(9L)).thenReturn(atendente);
        when(atendimentoRepository.findFilaIdById(5L)).thenReturn(Optional.of(1L));
        when(atendimentoRepository.findByIdDetalhado(5L)).thenReturn(Optional.of(jaChamado));

        RegraNegocioException erro = assertThrows(RegraNegocioException.class,
                () -> service.chamarPorId(5L, 9L, "Sala 2"));

        assertTrue(erro.getMessage().startsWith("Não é possível chamar o atendimento C001"));
        assertEquals("Sala 1", jaChamado.getGuiche());
    }

    @Test
    @DisplayName("Rechamar atendimento sem responsável exige administrador")
    void rechamarAtendimentoSemResponsavelPorNaoAdmin() {
        Atendimento aguardando = atendimento(Prioridade.NORMAL);
        when(atendimentoRepository.findByIdDetalhado(5L)).thenReturn(Optional.of(aguardando));
        when(usuarioService.buscarPorId(9L)).thenReturn(usuario(9L, "PROFISSIONAL_DE_SAUDE", true));

        RegraNegocioException erro = assertThrows(RegraNegocioException.class,
                () -> service.rechamar(5L, 9L, "Sala 1"));

        assertEquals("Apenas o profissional responsável pelo atendimento (outro profissional) pode realizar esta ação.",
                erro.getMessage());
    }

    @Test
    @DisplayName("Administrador que rechama atendimento sem responsável assume o atendimento")
    void administradorRechamaAtendimentoChamado() {
        Usuario profissional = usuario(9L, "PROFISSIONAL_DE_SAUDE", true);
        Usuario admin = usuario(1L, "ADMIN", true);
        Atendimento chamado = atendimento(Prioridade.NORMAL);
        chamado.chamar(profissional, "Sala 1");
        when(atendimentoRepository.findByIdDetalhado(5L)).thenReturn(Optional.of(chamado));
        when(usuarioService.buscarPorId(1L)).thenReturn(admin);

        Atendimento rechamado = service.rechamar(5L, 1L, "Sala 3");

        assertSame(profissional, rechamado.getAtendente());
        assertEquals("Sala 3", rechamado.getGuiche());
    }

    @Test
    @DisplayName("Iniciar atendimento ainda aguardando é recusado mesmo para o administrador")
    void iniciarAtendimentoAguardando() {
        Atendimento aguardando = atendimento(Prioridade.NORMAL);
        when(atendimentoRepository.findByIdDetalhado(5L)).thenReturn(Optional.of(aguardando));
        when(usuarioService.buscarPorId(1L)).thenReturn(usuario(1L, "ADMIN", true));

        assertThrows(RegraNegocioException.class, () -> service.iniciar(5L, 1L));
        assertEquals(StatusAtendimento.AGUARDANDO, aguardando.getStatus());
    }

    @Test
    @DisplayName("Operar atendimento inexistente lança RecursoNaoEncontradoException")
    void operacoesEmAtendimentoInexistente() {
        when(atendimentoRepository.findByIdDetalhado(404L)).thenReturn(Optional.empty());
        when(atendimentoRepository.findById(404L)).thenReturn(Optional.empty());

        assertThrows(RecursoNaoEncontradoException.class, () -> service.iniciar(404L, 1L));
        assertThrows(RecursoNaoEncontradoException.class, () -> service.finalizar(404L, 1L, null, null, null));
        assertThrows(RecursoNaoEncontradoException.class, () -> service.rechamar(404L, 1L, null));
        assertThrows(RecursoNaoEncontradoException.class, () -> service.registrarNaoComparecimento(404L));
        assertThrows(RecursoNaoEncontradoException.class, () -> service.cancelar(404L));
        verifyNoInteractions(usuarioService);
    }

    @Test
    @DisplayName("Não comparecimento só vale para atendimento chamado")
    void naoComparecimentoDeAtendimentoAguardando() {
        Atendimento aguardando = atendimento(Prioridade.NORMAL);
        when(atendimentoRepository.findById(5L)).thenReturn(Optional.of(aguardando));

        assertThrows(RegraNegocioException.class, () -> service.registrarNaoComparecimento(5L));
        assertEquals(StatusAtendimento.AGUARDANDO, aguardando.getStatus());
    }

    @Test
    @DisplayName("Não comparecimento de atendimento chamado encerra o atendimento")
    void naoComparecimentoDeAtendimentoChamado() {
        Atendimento chamado = atendimento(Prioridade.NORMAL);
        chamado.chamar(usuario(9L, "PROFISSIONAL_DE_SAUDE", true), null);
        when(atendimentoRepository.findById(5L)).thenReturn(Optional.of(chamado));

        service.registrarNaoComparecimento(5L);

        assertEquals(StatusAtendimento.NAO_COMPARECEU, chamado.getStatus());
        assertNotNull(chamado.getDataHoraFim());
    }

    @Test
    @DisplayName("Atendimento em andamento não pode ser cancelado")
    void cancelarAtendimentoEmAndamento() {
        Usuario profissional = usuario(9L, "PROFISSIONAL_DE_SAUDE", true);
        Atendimento emAndamento = atendimento(Prioridade.NORMAL);
        emAndamento.chamar(profissional, null);
        emAndamento.iniciar();
        when(atendimentoRepository.findById(5L)).thenReturn(Optional.of(emAndamento));

        RegraNegocioException erro = assertThrows(RegraNegocioException.class, () -> service.cancelar(5L));

        assertEquals("Não é possível cancelar um atendimento com status Em atendimento.", erro.getMessage());
        assertEquals(StatusAtendimento.EM_ATENDIMENTO, emAndamento.getStatus());
    }

    @Test
    @DisplayName("Atendimento aguardando pode ser cancelado")
    void cancelarAtendimentoAguardando() {
        Atendimento aguardando = atendimento(Prioridade.NORMAL);
        when(atendimentoRepository.findById(5L)).thenReturn(Optional.of(aguardando));

        service.cancelar(5L);

        assertEquals(StatusAtendimento.CANCELADO, aguardando.getStatus());
    }

    // ---------- Consultas ----------

    @Test
    @DisplayName("Depois de 2 preferenciais chamados seguidos, o próximo é o normal")
    void listarAguardandoConsideraPreferenciaisJaChamados() {
        Atendimento preferencial = atendimento(Prioridade.PCD);
        Atendimento normal = atendimento(Prioridade.NORMAL);
        when(atendimentoRepository.findAllAguardando()).thenReturn(List.of(normal, preferencial));
        when(atendimentoRepository.findUltimosChamadosDoDia(LocalDate.now(), null)).thenReturn(List.of(
                atendimento(Prioridade.GESTANTE), atendimento(Prioridade.SUPERPREFERENCIAL), atendimento(Prioridade.PCD)));

        assertEquals(List.of(normal, preferencial), service.listarAguardando(null));
    }

    @Test
    @DisplayName("Se o último chamado foi normal, o preferencial volta a ter a vez")
    void listarAguardandoQuandoUltimoChamadoFoiNormal() {
        Atendimento preferencial = atendimento(Prioridade.PCD);
        Atendimento normal = atendimento(Prioridade.NORMAL);
        when(atendimentoRepository.findAguardandoNaFila(1L)).thenReturn(List.of(normal, preferencial));
        when(atendimentoRepository.findUltimosChamadosDoDia(LocalDate.now(), 1L)).thenReturn(List.of(
                atendimento(Prioridade.NORMAL), atendimento(Prioridade.PCD)));

        assertEquals(List.of(preferencial, normal), service.listarAguardando(1L));
    }

    @Test
    @DisplayName("Intercalação devolve a lista original quando não há o que intercalar")
    void intercalacaoSemMistura() {
        Atendimento normal1 = atendimento(Prioridade.NORMAL);
        Atendimento normal2 = atendimento(Prioridade.NORMAL);

        assertNull(AtendimentoService.intercalarFila2Por1(null, 0));
        assertEquals(List.of(normal1), AtendimentoService.intercalarFila2Por1(List.of(normal1), 0));
        assertEquals(List.of(normal1, normal2), AtendimentoService.intercalarFila2Por1(List.of(normal1, normal2), 0));
    }

    @Test
    @DisplayName("Consultas do dia e do painel delegam ao repositório")
    void consultasDelegamAoRepositorio() {
        when(atendimentoRepository.findDoDia(LocalDate.now(), 1L)).thenReturn(List.of());
        when(atendimentoRepository.findByStatusIn(EnumSet.of(StatusAtendimento.CHAMADO, StatusAtendimento.EM_ATENDIMENTO)))
                .thenReturn(List.of());
        when(atendimentoRepository.findChamadosDoDia(LocalDate.now())).thenReturn(List.of());
        when(atendimentoRepository.findByPacienteIdOrderByDataHoraChegadaDesc(10L)).thenReturn(List.of());

        assertTrue(service.listarDoDia(1L).isEmpty());
        assertTrue(service.listarEmAndamento().isEmpty());
        assertTrue(service.listarChamadosDoDia().isEmpty());
        assertTrue(service.historicoDoPaciente(10L).isEmpty());

        verify(atendimentoRepository).findDoDia(LocalDate.now(), 1L);
        verify(atendimentoRepository).findChamadosDoDia(LocalDate.now());
        verify(atendimentoRepository).findByPacienteIdOrderByDataHoraChegadaDesc(10L);
    }
}
