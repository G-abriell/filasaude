package br.com.filasaude;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Teste de integração: sobe a aplicação completa usando o perfil "test" (banco H2 em memória,
 * configurado em src/test/resources/application-test.properties). Assim o build não depende do
 * PostgreSQL e nunca altera dados reais.
 */
@SpringBootTest
@ActiveProfiles("test")
class FilasaudeApplicationTests {

    @Test
    void contextLoads() {
    }
}
