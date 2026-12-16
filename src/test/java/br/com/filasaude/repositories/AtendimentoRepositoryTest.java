package br.com.filasaude.repositories;

import br.com.filasaude.entities.Atendimento;
import br.com.filasaude.entities.Fila;
import br.com.filasaude.entities.Paciente;
import br.com.filasaude.entities.Perfil;
import br.com.filasaude.entities.Usuario;
import br.com.filasaude.entities.enums.Prioridade;
import br.com.filasaude.entities.enums.StatusAtendimento;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class AtendimentoRepositoryTest {

    @Autowired
    private AtendimentoRepository repository;

    @Autowired
    private TestEntityManager em;

    private final LocalDateTime hoje = LocalDateTime.now().withHour(8).withMinute(0).withSecond(0).withNano(0);

    private Fila clinico;
    private Fila exames;
    private Paciente ana;
    private Paciente bruno;
    private Usuario medico;

    @BeforeEach
    void prepararDados() {
        clinico = em.persist(fila("Clínico Geral", "C", true));
        exames = em.persist(fila("Exames", "E", false));
        ana = em.persist(paciente("Ana", "11122233344"));
        bruno = em.persist(paciente("Bruno", "55566677788"));
        Perfil perfil = em.persist(new Perfil(null, "PROFISSIONAL_DE_SAUDE", ""));
        medico = em.persist(new Usuario(null, "Dra. Carla", "carla@exemplo.com", "hash", perfil));
    }

    private static Fila fila(String nome, String sigla, boolean ativa) {
        Fila fila = new Fila();
        fila.setNome(nome);
        fila.setSigla(sigla);
        fila.setAtiva(ativa);
        return fila;
    }

    private static Paciente paciente(String nome, String cpf) {
        Paciente paciente = new Paciente();
        paciente.setNome(nome);
        paciente.setCpf(cpf);
        paciente.setDataNascimento(LocalDate.of(1990, 1, 1));
        return paciente;
    }

    private Atendimento novo(Paciente paciente, Fila fila, Prioridade prioridade, int numero, LocalDateTime chegada) {
        return em.persist(new Atendimento(paciente, fila, prioridade, numero, chegada));
    }

    @Test
    void ultimoNumeroEZeroSemAtendimentosEOMaiorNumeroDoDiaDaFila() {
        assertEquals(0, repository.findUltimoNumero(clinico.getId(), hoje.toLocalDate()));

        novo(ana, clinico, Prioridade.NORMAL, 1, hoje);
        novo(bruno, clinico, Prioridade.NORMAL, 2, hoje.plusMinutes(1));
        novo(ana, clinico, Prioridade.NORMAL, 7, hoje.minusDays(1)); // outro dia
        novo(bruno, exames, Prioridade.NORMAL, 9, hoje);             // outra fila
        em.flush();

        assertEquals(2, repository.findUltimoNumero(clinico.getId(), hoje.toLocalDate()));
    }

    @Test
    void naoPermiteNumeroRepetidoNaMesmaFilaEDia() {
        novo(ana, clinico, Prioridade.NORMAL, 1, hoje);

        assertThrows(DataIntegrityViolationException.class, () -> {
            repository.save(new Atendimento(bruno, clinico, Prioridade.NORMAL, 1, hoje.plusMinutes(5)));
            repository.flush();
        });
    }

    @Test
    void aguardandoNaFilaTrazSomenteAguardandoPorOrdemDeChegada() {
        Atendimento segundo = novo(ana, clinico, Prioridade.NORMAL, 2, hoje.plusMinutes(10));
        Atendimento primeiro = novo(bruno, clinico, Prioridade.PCD, 1, hoje);
        Atendimento chamado = novo(ana, clinico, Prioridade.NORMAL, 3, hoje.plusMinutes(20));
        chamado.chamar(medico, "Sala 1");
        em.flush();
        em.clear();

        List<Atendimento> aguardando = repository.findAguardandoNaFila(clinico.getId());

        assertEquals(List.of(primeiro.getId(), segundo.getId()), aguardando.stream().map(Atendimento::getId).toList());
    }

    @Test
    void todosAguardandoIgnoraFilasInativas() {
        Atendimento noClinico = novo(ana, clinico, Prioridade.NORMAL, 1, hoje);
        novo(bruno, exames, Prioridade.NORMAL, 1, hoje);
        em.flush();

        List<Atendimento> aguardando = repository.findAllAguardando();

        assertEquals(1, aguardando.size());
        assertEquals(noClinico.getId(), aguardando.get(0).getId());
    }

    @Test
    void ultimosChamadosDoDiaFiltraPorFilaOpcional() {
        Atendimento a1 = novo(ana, clinico, Prioridade.NORMAL, 1, hoje);
        Atendimento a2 = novo(bruno, exames, Prioridade.NORMAL, 1, hoje);
        novo(ana, clinico, Prioridade.NORMAL, 2, hoje.plusMinutes(1)); // ainda aguardando
        a1.chamar(medico, null);
        a2.chamar(medico, null);
        em.flush();

        LocalDate dia = hoje.toLocalDate();
        assertEquals(2, repository.findUltimosChamadosDoDia(dia, null).size());
        assertEquals(List.of(a1.getId()),
                repository.findUltimosChamadosDoDia(dia, clinico.getId()).stream().map(Atendimento::getId).toList());
        assertTrue(repository.findUltimosChamadosDoDia(dia.minusDays(1), null).isEmpty());
    }

    @Test
    void doDiaEStatusEmAndamento() {
        Atendimento chamado = novo(ana, clinico, Prioridade.NORMAL, 1, hoje);
        Atendimento aguardando = novo(bruno, exames, Prioridade.NORMAL, 1, hoje.plusMinutes(5));
        chamado.chamar(medico, "Sala 2");
        em.flush();
        em.clear();

        LocalDate dia = hoje.toLocalDate();
        assertEquals(2, repository.findDoDia(dia, null).size());
        assertEquals(List.of(aguardando.getId()),
                repository.findDoDia(dia, exames.getId()).stream().map(Atendimento::getId).toList());

        List<Atendimento> emAndamento = repository.findByStatusIn(
                EnumSet.of(StatusAtendimento.CHAMADO, StatusAtendimento.EM_ATENDIMENTO));
        assertEquals(1, emAndamento.size());
        assertEquals("Dra. Carla", emAndamento.get(0).getAtendente().getNome());

        List<Atendimento> chamadosDoDia = repository.findChamadosDoDia(dia);
        assertEquals(List.of(chamado.getId()), chamadosDoDia.stream().map(Atendimento::getId).toList());
    }

    @Test
    void consultasPorIdEPorPaciente() {
        Atendimento atendimento = novo(ana, clinico, Prioridade.GESTANTE, 1, hoje);
        novo(ana, clinico, Prioridade.NORMAL, 2, hoje.minusDays(3));
        em.flush();
        em.clear();

        Atendimento detalhado = repository.findByIdDetalhado(atendimento.getId()).orElseThrow();
        assertEquals("Ana", detalhado.getPaciente().getNome());
        assertEquals("C001", detalhado.getSenha());
        assertEquals(clinico.getId(), repository.findFilaIdById(atendimento.getId()).orElseThrow());
        assertTrue(repository.findByIdDetalhado(999L).isEmpty());
        assertTrue(repository.findFilaIdById(999L).isEmpty());

        List<Atendimento> historico = repository.findByPacienteIdOrderByDataHoraChegadaDesc(ana.getId());
        assertEquals(2, historico.size());
        assertEquals(atendimento.getId(), historico.get(0).getId()); // mais recente primeiro
    }

    @Test
    void verificacoesDeExistencia() {
        Atendimento atendimento = novo(ana, clinico, Prioridade.NORMAL, 1, hoje);
        em.flush();

        assertTrue(repository.existsByPacienteId(ana.getId()));
        assertFalse(repository.existsByPacienteId(bruno.getId()));
        assertTrue(repository.existsByFilaId(clinico.getId()));
        assertFalse(repository.existsByFilaId(exames.getId()));
        assertTrue(repository.existsByPacienteIdAndStatusIn(ana.getId(), StatusAtendimento.ATIVOS));
        assertFalse(repository.existsByAtendenteId(medico.getId()));

        atendimento.chamar(medico, null);
        atendimento.iniciar();
        atendimento.finalizar("ok", null, null);
        em.flush();

        assertTrue(repository.existsByAtendenteId(medico.getId()));
        assertFalse(repository.existsByPacienteIdAndStatusIn(ana.getId(), StatusAtendimento.ATIVOS));
    }
}
