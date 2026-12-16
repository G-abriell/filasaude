package br.com.filasaude.controllers;

import br.com.filasaude.entities.Atendimento;
import br.com.filasaude.entities.Fila;
import br.com.filasaude.entities.Paciente;
import br.com.filasaude.entities.Perfil;
import br.com.filasaude.entities.Usuario;
import br.com.filasaude.entities.enums.Prioridade;
import br.com.filasaude.repositories.AtendimentoRepository;
import br.com.filasaude.repositories.FilaRepository;
import br.com.filasaude.repositories.PacienteRepository;
import br.com.filasaude.repositories.PerfilRepository;
import br.com.filasaude.repositories.UsuarioRepository;
import br.com.filasaude.security.UsuarioAutenticado;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;

/**
 * Base dos testes de integração dos controllers: sobe a aplicação completa (Spring Security,
 * controllers, services e repositórios reais) sobre o H2 do perfil "test". Cada teste roda em uma
 * transação desfeita ao final, então os dados criados aqui não vazam para outros testes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
abstract class ControllerIntegrationTest {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected PerfilRepository perfilRepository;

    @Autowired
    protected UsuarioRepository usuarioRepository;

    @Autowired
    protected FilaRepository filaRepository;

    @Autowired
    protected PacienteRepository pacienteRepository;

    @Autowired
    protected AtendimentoRepository atendimentoRepository;

    private int sequencia;

    /** Perfil criado pelo DadosIniciais (ADMIN, RECEPCAO, PROFISSIONAL_DE_SAUDE) ou criado aqui. */
    protected Perfil perfil(String nome) {
        return perfilRepository.findByNomeIgnoreCase(nome)
                .orElseGet(() -> perfilRepository.save(new Perfil(null, nome, "")));
    }

    protected Usuario criarUsuario(String nome, String perfil) {
        String email = nome.toLowerCase().replaceAll("[^a-z]", "") + (++sequencia) + "@teste.test";
        return usuarioRepository.save(new Usuario(null, nome, email, "hash-de-teste", perfil(perfil)));
    }

    /** Autentica a requisição com o mesmo tipo de principal usado pela aplicação. */
    protected static RequestPostProcessor logado(Usuario usuario) {
        return user(new UsuarioAutenticado(usuario));
    }

    protected Fila criarFila(String nome, String sigla, boolean ativa) {
        Fila fila = new Fila();
        fila.setNome(nome);
        fila.setSigla(sigla);
        fila.setAtiva(ativa);
        return filaRepository.save(fila);
    }

    protected Paciente criarPaciente(String nome, String cpf, int idade) {
        Paciente paciente = new Paciente();
        paciente.setNome(nome);
        paciente.setCpf(cpf);
        paciente.setDataNascimento(LocalDate.now().minusYears(idade).minusDays(1));
        return pacienteRepository.save(paciente);
    }

    protected Atendimento criarAtendimento(Paciente paciente, Fila fila, Prioridade prioridade, int numero) {
        return atendimentoRepository.save(
                new Atendimento(paciente, fila, prioridade, numero, LocalDateTime.now().minusMinutes(10)));
    }
}
