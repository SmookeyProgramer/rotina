package br.com.rotina.desktop.sqlite;

import br.com.rotina.core.aplicacao.*;
import br.com.rotina.core.dominio.*;
import br.com.rotina.core.geracao.Gerador;
import br.com.rotina.core.tempo.*;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class BancoTest {
    @TempDir Path pasta;
    private final LocalDate dia = LocalDate.of(2026, 12, 21);
    private final Periodo periodo = new Periodo(Periodo.Tipo.DIA, dia);
    private Banco db;

    @BeforeEach void abrir() throws Exception { db = new Banco(pasta.resolve("teste.db")); }
    @AfterEach void fechar() throws Exception { db.close(); }

    private List<Bloco> agenda() {
        return Agenda.projetar(db.carregar(periodo, Gerador.Modo.REGENERAR));
    }

    private Bloco bloco(int inicio, int duracao) {
        return new Bloco(-1, 2, new Intervalo(dia, inicio, duracao), "Ação", "Descrição",
                Bloco.Origem.MANUAL, null, true, false, null);
    }

    @Test void reabrirSemPerda() throws Exception {
        assertEquals(5, db.categorias().size());
        db.transacao(s -> {
            s.salvarConfiguracao(new Configuracao(10, DayOfWeek.SUNDAY));
            s.salvarAnotacao(dia, "Atenção");
            s.salvarOrganograma(new Organograma(periodo, Map.of(2L, 120)));
            db.editar(bloco(600, 90));
            return null;
        });
        db.close();
        abrir();
        assertEquals(10, db.config().passo);
        assertEquals("Atenção", db.anotacao(dia));
        assertEquals("Ação", agenda().get(0).titulo);
        assertEquals(120, db.plano(periodo).cotas.get(2L));
    }

    @Test void falhaDesfazTodasAsMudancas() {
        long antes = db.revisao();
        assertThrows(IllegalArgumentException.class, () -> db.transacao(s -> {
            s.salvarAnotacao(dia, "descartar");
            s.salvarBloco(bloco(0, 90));
            s.salvarBloco(bloco(30, 60));
            return null;
        }));
        assertEquals("", db.anotacao(dia));
        assertTrue(agenda().isEmpty());
        assertEquals(antes, db.revisao());
        db.transacao(s -> {
            db.conferir(antes);
            s.salvarAnotacao(dia, "Corrigida");
            return null;
        });
        assertNotEquals(antes, db.revisao());
    }

    @Test void encerraSerieSemPerderOcorrenciaConcluida() {
        db.salvarCompromisso(new Compromisso(Banco.NOVO, 3, "Almoço", 127,
                new Compromisso.Horario(720, 60), dia, null, Collections.singletonMap(dia.plusDays(2), null)));
        Bloco b = agenda().get(0);
        db.salvarBloco(b.concluir(Realizado.informar(b.horario, 45)));
        Compromisso serie = db.series().get(0);
        assertThrows(IllegalStateException.class, () -> db.transacao(s -> {
            db.encerrar(serie, dia);
            return null;
        }));
        db.transacao(s -> { db.encerrar(serie, dia.plusDays(1)); return null; });
        assertEquals(45, agenda().get(0).realizado.parcelas.get(0).minutos);
        assertEquals(dia, db.series().get(0).ate);
        assertTrue(db.series().get(0).excecoes.isEmpty());
    }

    @Test void realComFusoEReatribuicao() {
        ZonedDateTime inicio = dia.atTime(23, 30).atZone(ZoneId.of("America/Sao_Paulo"));
        db.salvarBloco(bloco(1380, 120).concluir(Realizado.entre(inicio, inicio.plusMinutes(70), 70)));
        assertThrows(IllegalStateException.class, () -> db.excluirCategoriaSemVinculos(2));
        db.salvarOrganograma(new Organograma(periodo, Map.of(2L, 80, 3L, 30)));
        db.transacao(s -> { s.reatribuirVinculos(2, 3); s.excluirCategoriaSemVinculos(2); return null; });
        assertEquals(110, db.plano(periodo).cotas.get(3L));
        Bloco b = agenda().get(0);
        assertEquals(3, b.categoria);
        assertEquals(40, b.realizado.parcelas.get(1).minutos);
        assertEquals(30, Comparacao.porCategoria(periodo, agenda(), null).get(3L).realizado);
    }

    @Test void fixoProjetadoMaterializadoUmaVez() {
        db.salvarCompromisso(new Compromisso(Banco.NOVO, 1, "Sono", 127, new Compromisso.Horario(1320, 480),
                dia, null, Collections.singletonMap(dia.plusDays(1), null)));
        assertEquals(1, agenda().size());
        assertTrue(agenda().get(0).id < 0);
        assertThrows(IllegalArgumentException.class, () -> db.editar(bloco(1350, 20)));
        db.salvarOrganograma(new Organograma(periodo, Map.of(1L, 120, 2L, 90)));
        Planejamento planejamento = new Planejamento(db);
        planejamento.simular(periodo, Gerador.Modo.REGENERAR).aplicar(true);
        planejamento.simular(periodo, Gerador.Modo.REGENERAR).aplicar(true);
        assertEquals(2, agenda().size());
        assertTrue(agenda().stream().allMatch(b -> b.id > 0));
        assertNull(db.series().get(0).ocorrencia(dia.plusDays(1)));
    }

    @Test void revisaoEntreConexoes() throws Exception {
        db.salvarOrganograma(new Organograma(periodo, Map.of(1L, 120)));
        Planejamento.Proposta p = new Planejamento(db).simular(periodo, Gerador.Modo.REGENERAR);
        try (Banco outro = new Banco(pasta.resolve("teste.db"))) { outro.salvarAnotacao(dia, "Mudança"); }
        assertThrows(IllegalStateException.class, () -> p.aplicar(true));
        assertTrue(agenda().isEmpty());
    }

    @Test void reservaEAjusteManual() {
        db.editar(bloco(600, 120));
        db.remover(agenda().get(0));
        db.editar(bloco(630, 60));
        assertEquals(2, db.reservas(dia, dia.plusDays(1)).size());
    }
}
