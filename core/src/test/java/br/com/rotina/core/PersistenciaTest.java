package br.com.rotina.core;

import br.com.rotina.core.aplicacao.Planejamento;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.persistencia.Sql;
import br.com.rotina.core.portas.Repositorio;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import static br.com.rotina.core.Exemplos.*;
import static org.junit.jupiter.api.Assertions.*;

class PersistenciaTest {
    @Test void gravacoesSaoParametrizadasESemSubstituicaoDestrutiva() {
        for (Sql.Gravacao gravacao : Sql.Gravacao.values()) {
            String sql = gravacao.sql();
            assertTrue(sql.contains("?"));
            assertFalse(sql.contains("REPLACE"));
            assertEquals(sql.length() - 1, sql.indexOf(';'));
        }
    }

    @Test void preservarCadaGatilhoEmUmComando() {
        List<String> comandos = Sql.migracoes(0, 1);
        assertEquals(28, comandos.size());
        assertEquals(6, comandos.stream().filter(c -> c.startsWith("CREATE TRIGGER")).count());
        assertTrue(comandos.stream().filter(c -> c.startsWith("CREATE TRIGGER"))
                .allMatch(c -> c.contains("END;")));
        assertTrue(comandos.stream().noneMatch(c -> c.contains("COMMIT") || c.contains("PRAGMA user_version")));
        assertTrue(Sql.migracoes(1, 1).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> Sql.migracoes(2, 1));
        assertEquals(4, Sql.migracoes(1, 2).size());
        assertEquals(1, Sql.migracoes(2, 3).size());
        assertThrows(IllegalArgumentException.class, () -> Sql.migracoes(3, 4));
        for (Sql.Consulta consulta : Sql.Consulta.values()) assertTrue(consulta.sql.contains("SELECT"));
    }

    private static final class BancoDeTeste implements Repositorio {
        long versao = 7;
        final List<String> operacoes = new ArrayList<>();
        final Gerador.Entrada dados = entrada(new Organograma(HOJE, Map.of(1L, 60)),
                List.of(bloco(1, 60, 30, Bloco.Origem.MANUAL)), Gerador.Modo.DO_ZERO);

        @Override public <T> T transacao(Function<Sessao, T> operacao) {
            Sessao sessao = (Sessao) Proxy.newProxyInstance(Sessao.class.getClassLoader(), new Class<?>[]{Sessao.class},
                    (obj, metodo, argumentos) -> {
                        switch (metodo.getName()) {
                            case "revisao": return versao;
                            case "carregar": return dados;
                            case "excluirBloco":
                            case "substituirFaixas":
                            case "salvarBloco":
                                operacoes.add(metodo.getName());
                                return null;
                            default: throw new AssertionError(metodo);
                        }
                    });
            return operacao.apply(sessao);
        }
    }

    @Test void naoGravarSemConfirmacaoOuComDadosAlterados() {
        BancoDeTeste banco = new BancoDeTeste();
        Planejamento.Proposta proposta = new Planejamento(banco).simular(HOJE, Gerador.Modo.DO_ZERO);
        assertTrue(proposta.requerConfirmacao());
        assertThrows(IllegalStateException.class, () -> proposta.aplicar(false));
        banco.versao++;
        assertThrows(IllegalStateException.class, () -> proposta.aplicar(true));
        assertTrue(banco.operacoes.isEmpty());
    }

    @Test void confirmarGravaSomenteDiferencas() {
        BancoDeTeste banco = new BancoDeTeste();
        Planejamento.Proposta proposta = new Planejamento(banco).simular(HOJE, Gerador.Modo.DO_ZERO);
        assertTrue(banco.operacoes.isEmpty());
        proposta.aplicar(true);
        assertEquals(List.of("excluirBloco", "substituirFaixas", "salvarBloco"), banco.operacoes);
    }
}
