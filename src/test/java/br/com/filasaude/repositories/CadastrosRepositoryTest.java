package br.com.filasaude.repositories;

import br.com.filasaude.entities.Fila;
import br.com.filasaude.entities.Paciente;
import br.com.filasaude.entities.Perfil;
import br.com.filasaude.entities.Usuario;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Consultas dos repositórios de cadastro: filas, pacientes, perfis e usuários. */
@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class CadastrosRepositoryTest {

    @Autowired
    private FilaRepository filaRepository;

    @Autowired
    private PacienteRepository pacienteRepository;

    @Autowired
    private PerfilRepository perfilRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private TestEntityManager em;

    // ---------- Filas ----------

    private Fila fila(String nome, String sigla, boolean ativa) {
        Fila fila = new Fila();
        fila.setNome(nome);
        fila.setSigla(sigla);
        fila.setAtiva(ativa);
        return em.persist(fila);
    }

    @Test
    void filaBuscaPorNomeESiglaIgnorandoMaiusculas() {
        Fila triagem = fila("Triagem", "T", true);

        assertEquals(triagem.getId(), filaRepository.findByNomeIgnoreCase("TRIAGEM").orElseThrow().getId());
        assertEquals(triagem.getId(), filaRepository.findBySiglaIgnoreCase("t").orElseThrow().getId());
        assertTrue(filaRepository.findByNomeIgnoreCase("Exames").isEmpty());
    }

    @Test
    void filasOrdenadasPorNomeEAtivasComTrava() {
        Fila exames = fila("Exames", "E", false);
        Fila clinico = fila("Clínico", "C", true);
        Fila triagem = fila("Triagem", "T", true);
        em.flush();

        assertEquals(List.of("Clínico", "Exames", "Triagem"),
                filaRepository.findAllByOrderByNomeAsc().stream().map(Fila::getNome).toList());
        assertEquals(List.of("Clínico", "Triagem"),
                filaRepository.findByAtivaTrueOrderByNomeAsc().stream().map(Fila::getNome).toList());
        assertEquals(List.of(clinico.getId(), triagem.getId()),
                filaRepository.findAtivasComLock().stream().map(Fila::getId).toList());
        assertEquals(exames.getId(), filaRepository.findByIdComLock(exames.getId()).orElseThrow().getId());
        assertTrue(filaRepository.findByIdComLock(999L).isEmpty());
    }

    @Test
    void naoPermiteDuasFilasComOMesmoNome() {
        fila("Triagem", "T", true);

        assertThrows(DataIntegrityViolationException.class, () -> {
            Fila repetida = new Fila();
            repetida.setNome("Triagem");
            repetida.setSigla("X");
            filaRepository.saveAndFlush(repetida);
        });
    }

    // ---------- Pacientes ----------

    private Paciente paciente(String nome, String cpf, String cartaoSus, String telefone) {
        Paciente paciente = new Paciente();
        paciente.setNome(nome);
        paciente.setCpf(cpf);
        paciente.setCartaoSus(cartaoSus);
        paciente.setTelefone(telefone);
        paciente.setDataNascimento(LocalDate.of(1980, 3, 15));
        return em.persist(paciente);
    }

    @Test
    void pacienteBuscasPorCpfCartaoENome() {
        Paciente ana = paciente("Ana Souza", "11122233344", "123456789012345", "83988887777");
        paciente("Bruno Lima", "55566677788", null, null);
        em.flush();

        assertNotNull(ana.getDataCadastro()); // preenchida no @PrePersist
        assertEquals(ana.getId(), pacienteRepository.findByCpf("11122233344").orElseThrow().getId());
        assertEquals(ana.getId(), pacienteRepository.findByCartaoSus("123456789012345").orElseThrow().getId());
        assertTrue(pacienteRepository.findByCpf("00000000000").isEmpty());
        assertEquals(List.of("Ana Souza", "Bruno Lima"),
                pacienteRepository.findAllByOrderByNomeAsc().stream().map(Paciente::getNome).toList());
        assertEquals(List.of("Bruno Lima"), pacienteRepository
                .findByNomeContainingIgnoreCaseOrCpfContainingOrderByNomeAsc("lima", "lima")
                .stream().map(Paciente::getNome).toList());
    }

    @Test
    void pacienteBuscaPorTermoOuDigitos() {
        paciente("Ana Souza", "11122233344", "123456789012345", "83988887777");
        paciente("Bruno Lima", "55566677788", null, null);
        em.flush();

        assertEquals(List.of("Ana Souza"), nomes(pacienteRepository.buscarPorTermoOuDigitos("111.222", "111222")));
        assertEquals(List.of("Ana Souza"), nomes(pacienteRepository.buscarPorTermoOuDigitos("6789012", "6789012")));
        assertEquals(List.of("Ana Souza"), nomes(pacienteRepository.buscarPorTermoOuDigitos("8888-7777", "88887777")));
        assertTrue(pacienteRepository.buscarPorTermoOuDigitos("999", "999").isEmpty());
    }

    @Test
    void naoPermiteDoisPacientesComOMesmoCpf() {
        paciente("Ana", "11122233344", null, null);

        assertThrows(DataIntegrityViolationException.class, () -> {
            Paciente repetido = new Paciente();
            repetido.setNome("Outra Ana");
            repetido.setCpf("11122233344");
            repetido.setDataNascimento(LocalDate.of(2000, 1, 1));
            pacienteRepository.saveAndFlush(repetido);
        });
    }

    private static List<String> nomes(List<Paciente> pacientes) {
        return pacientes.stream().map(Paciente::getNome).toList();
    }

    // ---------- Perfis e usuários ----------

    private Usuario usuario(String nome, String email, Perfil perfil, boolean ativo) {
        Usuario usuario = new Usuario(null, nome, email, "hash", perfil);
        usuario.setAtivo(ativo);
        return em.persist(usuario);
    }

    @Test
    void perfilBuscaPorNomeIgnorandoMaiusculasEOrdenado() {
        em.persist(new Perfil(null, "RECEPCAO", ""));
        Perfil admin = em.persist(new Perfil(null, "ADMIN", ""));

        assertEquals(admin.getId(), perfilRepository.findByNomeIgnoreCase("admin").orElseThrow().getId());
        assertEquals(List.of("ADMIN", "RECEPCAO"),
                perfilRepository.findAllByOrderByNomeAsc().stream().map(Perfil::getNome).toList());
    }

    @Test
    void usuarioConsultasPorEmailPerfilEAdministradoresAtivos() {
        Perfil admin = em.persist(new Perfil(null, "ADMIN", ""));
        Perfil profissional = em.persist(new Perfil(null, "PROFISSIONAL_DE_SAUDE", ""));
        Perfil semUsuarios = em.persist(new Perfil(null, "GESTOR", ""));
        Usuario adminAtivo = usuario("Admin", "admin@exemplo.com", admin, true);
        usuario("Admin Inativo", "inativo@exemplo.com", admin, false);
        usuario("Dra. Zélia", "zelia@exemplo.com", profissional, true);
        usuario("Dr. Bento", "bento@exemplo.com", profissional, true);
        usuario("Dr. Afastado", "afastado@exemplo.com", profissional, false);
        em.flush();

        assertEquals(adminAtivo.getId(), usuarioRepository.findByEmailIgnoreCase("ADMIN@exemplo.com").orElseThrow().getId());
        assertTrue(usuarioRepository.existsByPerfilId(admin.getId()));
        assertFalse(usuarioRepository.existsByPerfilId(semUsuarios.getId()));
        assertEquals(List.of(adminAtivo.getId()),
                usuarioRepository.findAdministradoresAtivosComLock().stream().map(Usuario::getId).toList());
        assertEquals(List.of("Dr. Bento", "Dra. Zélia"), usuarioRepository.findAtivosPorPerfil("profissional_de_saude")
                .stream().map(Usuario::getNome).toList());
        assertEquals(5, usuarioRepository.findAllByOrderByNomeAsc().size());
    }

    @Test
    void naoPermiteDoisUsuariosComOMesmoEmail() {
        Perfil admin = em.persist(new Perfil(null, "ADMIN", ""));
        usuario("Admin", "admin@exemplo.com", admin, true);

        assertThrows(DataIntegrityViolationException.class,
                () -> usuarioRepository.saveAndFlush(new Usuario(null, "Outro", "admin@exemplo.com", "hash", admin)));
    }
}
