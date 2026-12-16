package br.com.filasaude.repositories;

import br.com.filasaude.entities.RegistroErro;
import br.com.filasaude.entities.enums.TipoErro;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class RegistroErroRepositoryTest {

    @Autowired
    private RegistroErroRepository repository;

    @Autowired
    private TestEntityManager em;

    private RegistroErro registro(TipoErro tipo, String chave) {
        return em.persist(new RegistroErro(tipo, chave, "mensagem", null, null, "GET", "/x"));
    }

    @Test
    void encontraGrupoAbertoSomenteDentroDaJanela() {
        RegistroErro grupo = registro(TipoErro.INESPERADO, "INESPERADO|x");
        em.flush();

        assertEquals(grupo.getId(), repository.findFirstByChaveAndUltimaOcorrenciaAfterOrderByUltimaOcorrenciaDesc(
                "INESPERADO|x", LocalDateTime.now().minusMinutes(30)).orElseThrow().getId());
        assertTrue(repository.findFirstByChaveAndUltimaOcorrenciaAfterOrderByUltimaOcorrenciaDesc(
                "INESPERADO|x", LocalDateTime.now().plusMinutes(1)).isEmpty());
        assertTrue(repository.findFirstByChaveAndUltimaOcorrenciaAfterOrderByUltimaOcorrenciaDesc(
                "outra", LocalDateTime.now().minusMinutes(30)).isEmpty());
    }

    @Test
    void novaOcorrenciaSomaNoGrupoPersistido() {
        RegistroErro grupo = registro(TipoErro.SEGURANCA, "SEGURANCA|y");
        grupo.registrarNovaOcorrencia();
        repository.saveAndFlush(grupo);
        em.clear();

        assertEquals(2, repository.findById(grupo.getId()).orElseThrow().getOcorrencias());
    }

    @Test
    void listaPaginadaFiltraPorTipoEContaUltimas24Horas() {
        registro(TipoErro.INESPERADO, "a");
        registro(TipoErro.SEGURANCA, "b");
        registro(TipoErro.SEGURANCA, "c");
        em.flush();

        Page<RegistroErro> todos = repository.findAllByOrderByUltimaOcorrenciaDescIdDesc(PageRequest.of(0, 2));
        assertEquals(3, todos.getTotalElements());
        assertEquals(2, todos.getContent().size());
        assertEquals("c", todos.getContent().get(0).getChave()); // mais recente (maior id) primeiro

        Page<RegistroErro> seguranca = repository.findByTipoOrderByUltimaOcorrenciaDescIdDesc(
                TipoErro.SEGURANCA, PageRequest.of(0, 10));
        assertEquals(2, seguranca.getTotalElements());
        assertTrue(seguranca.getContent().stream().allMatch(r -> r.getTipo() == TipoErro.SEGURANCA));

        assertEquals(3, repository.countByUltimaOcorrenciaAfter(LocalDateTime.now().minusHours(24)));
        assertEquals(0, repository.countByUltimaOcorrenciaAfter(LocalDateTime.now().plusMinutes(1)));
    }
}
